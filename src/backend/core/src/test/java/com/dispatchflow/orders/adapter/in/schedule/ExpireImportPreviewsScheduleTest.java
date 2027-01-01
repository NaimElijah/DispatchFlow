package com.dispatchflow.orders.adapter.in.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.orders.application.port.out.InMemoryImportBatchRepository;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviews;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviewsChange;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.application.SettableClock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;

/**
 * One run of the import previews' sweep schedule, against the sweep on a change whose previews the
 * test names: what it logs, that the step it runs under carries the run's trace, and that a preview
 * the sweep couldn't expire is logged by its ID with no value and stops nothing (NFR-19).
 */
class ExpireImportPreviewsScheduleTest {

    private static final ImportBatchId EXPIRING = ImportBatchId.of(new UUID(0x0190a5e2_0000_7000L, 1));
    private static final ImportBatchId DAMAGED = ImportBatchId.of(new UUID(0x0190a5e2_0000_7000L, 2));
    private static final ImportBatchId BROKEN = ImportBatchId.of(new UUID(0x0190a5e2_0000_7000L, 3));

    /** A row's value, which a failure's message quotes and no log line may hold. */
    private static final String ADDRESS = "הרצל 5, באר שבע";

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(ExpireImportPreviewsSchedule.class);

    private final List<CallContext> calls = new ArrayList<>();

    /** A schedule whose sweep lists the given previews and expires each but the two that fail. */
    private ExpireImportPreviewsSchedule scheduleWithDuePreviews(List<ImportBatchId> due) {
        return scheduleWithDuePreviews(() -> due);
    }

    private ExpireImportPreviewsSchedule scheduleWithDuePreviews(Supplier<List<ImportBatchId>> due) {
        ExpireImportPreviewsChange change =
                new ExpireImportPreviewsChange(
                        new InMemoryImportBatchRepository(),
                        new SettableClock(),
                        new AuditLogService(new AppendedAuditRecords())) {
                    @Override
                    public List<ImportBatchId> listDuePreviews() {
                        return due.get();
                    }

                    @Override
                    public void apply(ImportBatchId batch, CallContext call) {
                        calls.add(call);
                        if (batch.equals(DAMAGED)) {
                            throw new StoredStateInvalid(ImportBatch.class, "broken on " + ADDRESS);
                        }
                        if (batch.equals(BROKEN)) {
                            throw new IllegalStateException("broken on " + ADDRESS);
                        }
                    }
                };
        return new ExpireImportPreviewsSchedule(new ExpireImportPreviews(change));
    }

    @Test
    void GivenNothingDue_WhenTheScheduleRuns_ThenItLogsNothing() {
        scheduleWithDuePreviews(List.of()).expireDue();

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenAPreviewDue_WhenTheScheduleRuns_ThenItLogsHowManyItExpiredUnderTheStepsTrace() {
        scheduleWithDuePreviews(List.of(EXPIRING)).expireDue();

        CallContext call = calls.getFirst();
        assertThat(call.operation()).isEqualTo("expireImportPreviews");
        assertThat(call.user()).isEmpty();
        assertThat(logs.at(Level.INFO)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsEntry("expired", 1);
            assertThat(line.getMDCPropertyMap()).containsEntry("traceId", call.traceId());
        });
        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void
            GivenPreviewsThatFailForDifferentReasons_WhenTheScheduleRuns_ThenEachHasAnErrorLineWithItsOwnCauseAndNoValue() {
        scheduleWithDuePreviews(List.of(DAMAGED, EXPIRING, BROKEN)).expireDue();

        assertThat(calls).hasSize(3);
        assertThat(logs.at(Level.INFO))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("expired", 1));
        assertThat(logs.at(Level.ERROR))
                .satisfiesExactly(
                        line -> assertNames(line, DAMAGED, StoredStateInvalid.class),
                        line -> assertNames(line, BROKEN, IllegalStateException.class));
    }

    @Test
    void GivenASweepThatCannotListItsPreviews_WhenTheScheduleRuns_ThenItLogsAnErrorWithNoValueAndStopsNothing() {
        scheduleWithDuePreviews(() -> {
                    throw new IllegalStateException("broken on " + ADDRESS);
                })
                .expireDue();

        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsEntry("exception", "IllegalStateException");
            assertThat(String.join(" ", CapturedLogs.textsOf(line))).doesNotContain(ADDRESS);
        });
    }

    /** The line names the preview and its own failure, with no other failure's and no value. */
    private static void assertNames(ILoggingEvent line, ImportBatchId batch, Class<? extends Throwable> cause) {
        assertThat(CapturedLogs.keyValues(line))
                .containsEntry("importId", batch.value().toString())
                .containsEntry("exception", cause.getSimpleName());
        assertThat(line.getThrowableProxy().getMessage()).isEqualTo(cause.getName());
        assertThat(line.getThrowableProxy().getSuppressed()).isEmpty();
        assertThat(String.join(" ", CapturedLogs.textsOf(line))).doesNotContain(ADDRESS);
    }
}
