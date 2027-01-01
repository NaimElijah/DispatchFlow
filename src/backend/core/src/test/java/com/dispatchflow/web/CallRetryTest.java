package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.ErrorCode;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.StaleVersion;
import jakarta.persistence.PessimisticLockException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.SimpleTransactionStatus;

class CallRetryTest {

    private static final UUID ID = UUID.fromString("0190a5e2-7c3b-7def-8a12-3456789abcde");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String OPERATION = "publishPlan";
    private static final String DONE = "done";
    private static final Instant NOW = Instant.parse("2026-03-15T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 15);
    private static final Pattern LOCK_TIMEOUT = Pattern.compile("lock_timeout=(\\d+)s");
    /** What a refused record of a race over the plan {@link #ID} names (NFR-93, ADR-162). */
    private static final List<AuditedRecord> THE_PLAN = List.of(AuditedRecord.of(PlanId.of(ID)));
    /** An aggregate whose key is the audit trail's no record, so its race's record names nothing. */
    private static final String AN_AGGREGATE_OF_NO_KIND = "PlanningSettings";
    /** A name the table lists neither way, as a misspelt hand-written check would give. */
    private static final String UNLISTED = "NoSuchAggregate";

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(CallRetry.class);

    private final RecordingAuditLog auditLog = new RecordingAuditLog();
    private final CallRetry retry = new CallRetry(auditLog, fixedClock());
    private final MockHttpServletRequest withoutAVersion = new MockHttpServletRequest();
    private final MockHttpServletRequest withIfMatch = new MockHttpServletRequest();
    private final AtomicInteger tries = new AtomicInteger();

    /** The clock this package's web tests run at, which every record they check carries. */
    static Clock fixedClock() {
        return new FixedClock(NOW, TODAY);
    }

    @BeforeEach
    void setTheTraceId() {
        MDC.put(Problems.TRACE_ID, TRACE_ID);
        withIfMatch.addHeader(HttpHeaders.IF_MATCH, "\"3\"");
    }

    @AfterEach
    void clearTheMdc() {
        MDC.clear();
    }

    /** A call that throws on each of its first tries the exception that try's supplier makes. */
    private CallRetry.Call failingFirst(int failures, IntFunction<Exception> failure) {
        return () -> {
            int attempt = tries.incrementAndGet();
            if (attempt <= failures) {
                throw failure.apply(attempt);
            }
            return DONE;
        };
    }

    private static StaleVersion conflictFromSave() {
        return new StaleVersion("Plan", ID, new IllegalStateException("optimistic lock"));
    }

    private static StaleVersion refusalFromRequireCurrent() {
        try {
            StaleVersion.requireCurrent("Plan", ID, Version.of(4), Version.of(3));
        } catch (StaleVersion refused) {
            return refused;
        }
        throw new AssertionError("requireCurrent refused nothing");
    }

    @Test
    void GivenTwoConflicts_WhenACallWithoutAVersionRuns_ThenTheThirdTrySucceeds() throws Exception {
        Object answer = retry.run(withoutAVersion, OPERATION, failingFirst(2, attempt -> conflictFromSave()));

        assertThat(answer).isEqualTo(DONE);
        assertThat(tries).hasValue(3);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenThreeConflicts_WhenACallWithoutAVersionRuns_ThenTheFourthTrySucceeds() throws Exception {
        Object answer = retry.run(withoutAVersion, OPERATION, failingFirst(3, attempt -> conflictFromSave()));

        assertThat(answer).isEqualTo(DONE);
        assertThat(tries).hasValue(1 + CallRetry.MORE_TRIES);
    }

    @Test
    void GivenFourConflicts_WhenACallWithoutAVersionRuns_ThenTheLastConflictIsRethrownAsARaceThatAnswers503() {
        assertThatThrownBy(() -> retry.run(withoutAVersion, OPERATION, failingFirst(4, attempt -> conflictFromSave())))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(Race.of(stale, false)).isEqualTo(Race.RETRY);
                    assertThat(Race.of(stale, false).status().value()).isEqualTo(503);
                });
        assertThat(tries).hasValue(1 + CallRetry.MORE_TRIES);
    }

    @Test
    void GivenALockWaitThatFailed_WhenACallWithAVersionRuns_ThenItIsRetried() throws Exception {
        Object answer = retry.run(
                withIfMatch, OPERATION, failingFirst(1, attempt -> new PessimisticLockException("lock wait")));

        assertThat(answer).isEqualTo(DONE);
        assertThat(tries).hasValue(2);
    }

    @Test
    void GivenAStaleVersionThatComparedTheRequestsVersion_WhenACallRuns_ThenItIsNotRetried() {
        assertThatThrownBy(() ->
                        retry.run(withoutAVersion, OPERATION, failingFirst(1, attempt -> refusalFromRequireCurrent())))
                .isInstanceOf(StaleVersion.class);
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, StaleVersion.CODE, THE_PLAN));
    }

    @Test
    void GivenASavesStaleVersionOnACallThatSentIfMatch_WhenACallRuns_ThenItIsNotRetriedAndAnswers412() {
        assertThatThrownBy(() -> retry.run(withIfMatch, OPERATION, failingFirst(1, attempt -> conflictFromSave())))
                .isInstanceOfSatisfying(
                        StaleVersion.class,
                        stale -> assertThat(Race.of(stale, true)).isEqualTo(Race.PRECONDITION_FAILED));
        assertThat(tries).hasValue(1);
    }

    @Test
    void GivenASavesStaleVersionOnACallThatSentIfNoneMatch_WhenACallRuns_ThenItIsNotRetried() {
        MockHttpServletRequest withIfNoneMatch = new MockHttpServletRequest();
        withIfNoneMatch.addHeader(HttpHeaders.IF_NONE_MATCH, "*");

        assertThatThrownBy(() -> retry.run(withIfNoneMatch, OPERATION, failingFirst(1, attempt -> conflictFromSave())))
                .isInstanceOfSatisfying(
                        StaleVersion.class,
                        stale -> assertThat(Race.of(stale, true)).isEqualTo(Race.PRECONDITION_FAILED));
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, StaleVersion.CODE, THE_PLAN));
    }

    @Test
    void GivenARaceAfterAReadWriteCommit_WhenACallRuns_ThenItIsNeitherRetriedNorAuditedAndNoLongerARace() {
        CallRetry.Call commitThenLockWait = () -> {
            tries.incrementAndGet();
            new CommitWatch().afterCommit(new SimpleTransactionStatus(), null);
            throw new PessimisticLockException("lock wait");
        };

        assertThatThrownBy(() -> retry.run(withoutAVersion, OPERATION, commitThenLockWait))
                .isInstanceOfSatisfying(IllegalStateException.class, thrown -> {
                    assertThat(thrown).hasCauseInstanceOf(PessimisticLockException.class);
                    assertThat(Race.of(thrown, false)).isEqualTo(Race.NONE);
                });
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenAStaleBodyVersionAfterAReadWriteCommit_WhenACallRuns_ThenItIsAnsweredAsARaceAfterACommitNotA409() {
        CallRetry.Call commitThenStaleVersion = () -> {
            tries.incrementAndGet();
            new CommitWatch().afterCommit(new SimpleTransactionStatus(), null);
            throw refusalFromRequireCurrent();
        };

        assertThatThrownBy(() -> retry.run(withoutAVersion, OPERATION, commitThenStaleVersion))
                .isInstanceOfSatisfying(IllegalStateException.class, thrown -> {
                    assertThat(thrown).hasCauseInstanceOf(StaleVersion.class);
                    assertThat(Race.of(thrown, false)).isEqualTo(Race.NONE);
                });
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenAStaleVersionOnACallThatSentIfMatchAfterAReadWriteCommit_WhenACallRuns_ThenItIsARaceAfterACommitNot412() {
        CallRetry.Call commitThenSavesConflict = () -> {
            tries.incrementAndGet();
            new CommitWatch().afterCommit(new SimpleTransactionStatus(), null);
            throw conflictFromSave();
        };

        assertThatThrownBy(() -> retry.run(withIfMatch, OPERATION, commitThenSavesConflict))
                .isInstanceOfSatisfying(IllegalStateException.class, thrown -> {
                    assertThat(thrown).hasCauseInstanceOf(StaleVersion.class);
                    assertThat(Race.of(thrown, true)).isEqualTo(Race.NONE);
                });
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenAStaleVersionFromASaveOnACallWithItsVersionInTheBody_WhenItIsRetried_Then409() {
        assertThatThrownBy(() -> retry.run(
                        withoutAVersion,
                        OPERATION,
                        failingFirst(2, attempt -> attempt == 1 ? conflictFromSave() : refusalFromRequireCurrent())))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(Race.of(stale, false)).isEqualTo(Race.STALE_BODY_VERSION);
                    assertThat(Race.of(stale, false).status().value()).isEqualTo(409);
                });
        assertThat(tries).hasValue(2);
    }

    @Test
    void GivenAConflictThatEndsAs503_WhenTheCallIsAnswered_ThenOneRefusedAuditRecordNamesTheOperation() {
        assertThatThrownBy(() -> retry.run(withoutAVersion, OPERATION, failingFirst(4, attempt -> conflictFromSave())))
                .isInstanceOf(StaleVersion.class);

        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, WebCodes.TRY_AGAIN_LATER, THE_PLAN));
    }

    /** A 412's one refused record names the record whose version moved (NFR-93, ADR-162). */
    @Test
    void GivenASavesStaleVersionOnACallThatSentIfMatch_WhenItIsAnswered412_ThenItsRefusedRecordNamesThePlan() {
        assertThatThrownBy(() -> retry.run(withIfMatch, OPERATION, failingFirst(1, attempt -> conflictFromSave())))
                .isInstanceOf(StaleVersion.class);

        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, StaleVersion.CODE, THE_PLAN));
    }

    /** A singleton's key is no record the audit trail names, so the record names nothing. */
    @Test
    void GivenAStaleVersionOfAnAggregateWithNoAuditedKind_WhenItIsAnswered412_ThenItsRefusedRecordNamesNothing() {
        StaleVersion settingsRace =
                new StaleVersion(AN_AGGREGATE_OF_NO_KIND, ID, new IllegalStateException("optimistic lock"));

        assertThatThrownBy(() -> retry.run(withIfMatch, OPERATION, failingFirst(1, attempt -> settingsRace)))
                .isSameAs(settingsRace);

        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, StaleVersion.CODE, List.of()));
        // Listed as naming nothing, it is no bug: only an unlisted aggregate logs an ERROR.
        assertThat(logs.at(Level.ERROR)).isEmpty();
    }

    /** A failed lock wait carries no record, so its 503's record names none. */
    @Test
    void GivenFourFailedLockWaits_WhenTheCallIsAnswered503_ThenItsRefusedRecordNamesNothing() {
        assertThatThrownBy(() -> retry.run(
                        withoutAVersion,
                        OPERATION,
                        failingFirst(1 + CallRetry.MORE_TRIES, attempt -> new PessimisticLockException("lock wait"))))
                .isInstanceOf(PessimisticLockException.class);

        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, WebCodes.TRY_AGAIN_LATER, List.of()));
    }

    /** Reads are not audited, so a read that loses every try leaves no record (NFR-23, ADR-223). */
    @Test
    void GivenAReadThatLosesEveryTry_WhenItIsAnswered503_ThenNoRecordIsWritten() {
        MockHttpServletRequest read = new MockHttpServletRequest("GET", "/api/v1/plans");

        assertThatThrownBy(() -> retry.run(
                        read,
                        OPERATION,
                        failingFirst(1 + CallRetry.MORE_TRIES, attempt -> new PessimisticLockException("lock wait"))))
                .isInstanceOf(PessimisticLockException.class);

        assertThat(tries).hasValue(1 + CallRetry.MORE_TRIES);
        assertThat(auditLog.refusals).isEmpty();
    }

    /**
     * An aggregate the table lists neither way is a bug, which the table's completeness test
     * catches for every entity root; a hand-written check's name is free text, so the race keeps its
     * answer and its record, which names nothing, and one ERROR line names the aggregate (NFR-93).
     */
    @Test
    void GivenAStaleVersionOfAnUnlistedAggregate_WhenItsRaceIsAnswered412_ThenItsRecordNamesNothingAndAnErrorNamesIt() {
        StaleVersion unlisted = new StaleVersion(UNLISTED, ID, new IllegalStateException("optimistic lock"));

        assertThatThrownBy(() -> retry.run(withIfMatch, OPERATION, failingFirst(1, attempt -> unlisted)))
                .isSameAs(unlisted);

        assertThat(auditLog.refusals)
                .containsExactly(new Refusal(OPERATION, TRACE_ID, NOW, StaleVersion.CODE, List.of()));
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(event -> assertThat(CapturedLogs.keyValues(event)).containsEntry("aggregate", UNLISTED));
    }

    @Test
    void GivenEachRaceItAudits_WhenTheRealAuditLogRecordsIt_ThenAuditAcceptsItsCodeAndOperation() {
        AppendedAuditRecords records = new AppendedAuditRecords();
        CallRetry audited = new CallRetry(new AuditLogService(records), fixedClock());

        assertThatThrownBy(
                        () -> audited.run(withoutAVersion, OPERATION, failingFirst(4, attempt -> conflictFromSave())))
                .isInstanceOf(StaleVersion.class);
        tries.set(0);
        assertThatThrownBy(() -> audited.run(withIfMatch, OPERATION, failingFirst(1, attempt -> conflictFromSave())))
                .isInstanceOf(StaleVersion.class);

        assertThat(records.records())
                .extracting(AuditRecord::outcome, AuditRecord::operation, AuditRecord::at)
                .containsExactly(
                        tuple(
                                AuditOutcome.refused(ErrorCode.of(WebCodes.TRY_AGAIN_LATER)),
                                OperationName.of(OPERATION),
                                NOW),
                        tuple(AuditOutcome.refused(ErrorCode.of(StaleVersion.CODE)), OperationName.of(OPERATION), NOW));
    }

    @Test
    void GivenAnExceptionThatIsNoRace_WhenACallRuns_ThenItIsNeitherRetriedNorAudited() {
        assertThatThrownBy(() -> retry.run(
                        withoutAVersion, OPERATION, failingFirst(1, attempt -> new IllegalStateException("broken"))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(tries).hasValue(1);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenAnError_WhenACallRuns_ThenItPassesThroughUntouched() {
        assertThatThrownBy(() -> retry.run(withoutAVersion, OPERATION, () -> {
                    tries.incrementAndGet();
                    throw new AssertionError("an error, not an exception");
                }))
                .isInstanceOf(AssertionError.class);
        assertThat(tries).hasValue(1);
    }

    @Test
    void GivenAnAuditLogThatFails_WhenARaceIsAudited_ThenItsFailureIsThrownWithTheRaceSuppressed() {
        IllegalStateException auditDown = new IllegalStateException("the audit store is down");
        StaleVersion race = refusalFromRequireCurrent();
        CallRetry failingAudit = new CallRetry(new FailingAuditLog(auditDown), fixedClock());

        assertThatThrownBy(() -> failingAudit.run(withoutAVersion, OPERATION, failingFirst(1, attempt -> race)))
                .isSameAs(auditDown)
                .hasMessage("the audit store is down")
                .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(race));
        assertThat(tries).hasValue(1);
    }

    @Test
    void GivenNoTraceIdInTheMdc_WhenARaceIsAudited_ThenIllegalStateException() {
        MDC.clear();

        assertThatThrownBy(() ->
                        retry.run(withoutAVersion, OPERATION, failingFirst(1, attempt -> refusalFromRequireCurrent())))
                .isInstanceOf(IllegalStateException.class);
        assertThat(auditLog.refusals).isEmpty();
    }

    @Test
    void GivenTheLockTimeoutTheDatabaseIsGiven_WhenComparedWithRetryAfter_ThenTheyAgree() throws IOException {
        Properties properties = new Properties();
        try (InputStream file = getClass().getResourceAsStream("/application.properties")) {
            assertThat(file).as("application.properties").isNotNull();
            properties.load(file);
        }
        Matcher timeout =
                LOCK_TIMEOUT.matcher(properties.getProperty("spring.datasource.hikari.data-source-properties.options"));

        assertThat(timeout.find()).isTrue();
        assertThat(Integer.parseInt(timeout.group(1))).isEqualTo(Race.RETRY_AFTER_SECONDS);
    }

    record Refusal(String operation, String traceId, Instant at, String errorCode, List<AuditedRecord> records) {}

    static final class RecordingAuditLog implements AuditLog {

        final List<Refusal> refusals = new ArrayList<>();

        @Override
        public void recordSuccess(CallContext call, Instant at, List<AuditedRecord> records) {
            throw new AssertionError("the call wrapper records no success");
        }

        @Override
        public void recordRefusal(CallContext call, Instant at, List<AuditedRecord> records, String errorCode) {
            assertThat(call.user()).isEmpty();
            refusals.add(new Refusal(call.operation(), call.traceId(), at, errorCode, List.copyOf(records)));
        }
    }

    /** An audit log whose store is down: each refused record fails with the given failure. */
    private static final class FailingAuditLog implements AuditLog {

        private final RuntimeException failure;

        FailingAuditLog(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void recordSuccess(CallContext call, Instant at, List<AuditedRecord> records) {
            throw new AssertionError("the call wrapper records no success");
        }

        @Override
        public void recordRefusal(CallContext call, Instant at, List<AuditedRecord> records, String errorCode) {
            throw failure;
        }
    }
}
