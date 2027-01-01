package com.dispatchflow.planning.adapter.in.listen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.StaleVersion;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.dao.CannotAcquireLockException;

/**
 * What {@link ListenerRetry} counts as a lost race: a save's conflict, and a lock a use case waited
 * for and didn't get, in each type Spring Data and JPA report it by (ADR-136 decisions 4 and 5).
 * The two listeners' tests raise only a save's conflict, so this test throws each type itself.
 */
class ListenerRetryTest {

    private static final UUID JOB = new UUID(0x0193a4b27c1d7e00L, 1);
    private static final SolveSucceeded EVENT = new SolveSucceeded(
            new EventId("SolveSucceeded", JOB, Version.of(3), 0),
            Instant.parse("2027-06-15T04:01:00Z"),
            JobId.of(JOB),
            PlanId.of(new UUID(0x0193a4b27c1d7e00L, 2)),
            Lane.DAILY);

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(ListenerRetry.class);

    private final AtomicInteger tries = new AtomicInteger();

    @AfterEach
    void forgetWhatTheRetryLeftInTheMdc() {
        MDC.remove(Problems.TRACE_ID);
        MDC.remove(ListenerRetry.EVENT_ID_FIELD);
    }

    static Stream<RuntimeException> lostRaces() {
        return Stream.of(
                new StaleVersion("Plan", JOB),
                new CannotAcquireLockException("a Spring Data query's wait for a lock ended"),
                new PessimisticLockException("the entity manager's wait for a lock ended"),
                new LockTimeoutException("the entity manager's wait ended, and only the statement failed"));
    }

    @ParameterizedTest
    @MethodSource("lostRaces")
    void GivenAUseCaseThatLosesOneRace_WhenRun_ThenItsSecondTryIsTheLast(RuntimeException lost) {
        ListenerRetry.run("aStep", EVENT, call -> {
            if (tries.incrementAndGet() == 1) {
                throw lost;
            }
        });

        assertThat(tries).hasValue(2);
        assertThat(logs.events())
                .singleElement()
                .satisfies(line -> assertThat(line.getMDCPropertyMap())
                        .containsEntry(
                                ListenerRetry.EVENT_ID_FIELD, EVENT.eventId().toText()));
    }

    @ParameterizedTest
    @MethodSource("lostRaces")
    void GivenAUseCaseThatAlwaysLoses_WhenRun_ThenItsFourthRaceLeaves(RuntimeException lost) {
        assertThatThrownBy(() -> ListenerRetry.run("aStep", EVENT, call -> {
                    tries.incrementAndGet();
                    throw lost;
                }))
                .isSameAs(lost);

        assertThat(tries).hasValue(4);
    }

    @Test
    void GivenAUseCaseThatFailsOtherwise_WhenRun_ThenItIsNotTriedAgain() {
        IllegalStateException defect = new IllegalStateException("a defect");

        assertThatThrownBy(() -> ListenerRetry.run("aStep", EVENT, call -> {
                    tries.incrementAndGet();
                    throw defect;
                }))
                .isSameAs(defect);

        assertThat(tries).hasValue(1);
        assertThat(logs.events()).isEmpty();
    }
}
