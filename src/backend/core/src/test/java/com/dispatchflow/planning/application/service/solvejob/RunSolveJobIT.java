package com.dispatchflow.planning.application.service.solvejob;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenedPlan;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.JobId;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link RunSolveJob#runNext} as the context wires it, end to end on PostgreSQL: the claim's
 * transaction, the assembler's read-only ones at READ COMMITTED and REPEATABLE READ on a pool pinned
 * to READ COMMITTED, the stand-ins and the tests' travel times (ADR-187). The seed stand-ins serve
 * Fleet's and Customers &amp; Orders' facts in every integration test (#113), and the tests' travel
 * times build the matrix, so the step runs the whole solve and reaches the optimizer. Every
 * integration test keeps the optimizer unavailable, at a closed loopback port ({@link
 * IntegrationTest#NO_OPTIMIZER}, #198), so the call fails as <em>optimizer unavailable</em>: the
 * step ends the job with that reason and commits {@code SolveFailed}, without throwing (FR-65,
 * ADR-051). The job succeeds only once a reachable optimizer answers it. This test opens a plan on
 * a far date and stores no orders, which the seed doesn't depend on; when #210 and #211 replace the
 * seed stand-ins with the real reads, this test must store its own depot, roster and orders on
 * {@code DATE}, or {@code uncancelledOn} answers an empty list, the assembler throws {@code
 * NoOrdersToSolve}, and the job ends as {@code NO_ORDERS} instead.
 *
 * <p>It ends every unfinished daily job before and after, as {@code RunSolveJobChangeIT} does, so it
 * claims its own job in the shared database.
 */
@IntegrationTest
class RunSolveJobIT {

    /** Far enough ahead that no other test's plan is on it, and apart from RunSolveJobChangeIT's. */
    private static final LocalDate DATE = LocalDate.of(9_200, 1, 1);

    @Autowired
    private OpenPlan openPlan;

    @Autowired
    private RequestSolve requestSolve;

    @Autowired
    private RunSolveJob runSolveJob;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    private RecordedEvents events;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void emptyTheDailyLaneFirst() {
        endEveryUnfinishedDailyJob();
        events.clear();
    }

    @AfterEach
    void leaveTheDailyLaneEmpty() {
        endEveryUnfinishedDailyJob();
    }

    @Test
    void
            GivenAQueuedJobAndAnUnreachableOptimizer_WhenRunNext_ThenItFailsAsOptimizerUnavailableAndItsEventIsCommitted() {
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        CallContext call = CallContext.serverStep("runSolveJob", "7f1c0de5a11ce5b0b5e55e1f00000009");

        boolean ran = runSolveJob.runNext(Lane.DAILY, call);

        assertThat(ran).isTrue();
        SolveJob.Phase phase =
                transactions.inTransaction(() -> jobs.get(job).orElseThrow().phase());
        assertThat(phase)
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason())
                                .isEqualTo(SolveFailureReason.OPTIMIZER_UNAVAILABLE));
        assertThat(events.committed())
                .filteredOn(SolveFailed.class::isInstance)
                .map(SolveFailed.class::cast)
                .singleElement()
                .satisfies(failed -> {
                    assertThat(failed.job()).isEqualTo(job);
                    assertThat(failed.plan()).isEqualTo(opened.plan());
                    assertThat(failed.lane()).isEqualTo(Lane.DAILY);
                    assertThat(failed.reason()).isEqualTo(SolveFailureReason.OPTIMIZER_UNAVAILABLE);
                });
    }

    private void endEveryUnfinishedDailyJob() {
        owner.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'INTERRUPTED', ended_at = requested_at,
                    claimed_at = NULL, search_started_at = NULL, version = version + 1
                WHERE lane = 'DAILY' AND phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING')
                """).update();
    }
}
