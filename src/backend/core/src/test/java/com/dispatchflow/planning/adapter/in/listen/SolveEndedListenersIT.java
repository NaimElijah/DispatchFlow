package com.dispatchflow.planning.adapter.in.listen;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.anObjective;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.someStats;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.StoredPublications;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanDescription;
import com.dispatchflow.planning.domain.plan.PlanDescription.RouteDescription;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.schedule.EventPublicationRetries;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.modulith.test.Scenario;

/**
 * The two listeners of a solve job's end as the context wires them, on PostgreSQL and the real event
 * registry: a job's end moves its plan in a transaction of its own, a second delivery, rebuilt from
 * the registry's stored row, changes nothing, and a save that loses a race is tried again in a fresh
 * transaction (BR-59, DL §11, ADR-064, ADR-129, ADR-166).
 *
 * <p>It names the listeners' IDs as text, not by their constants: the registry finds a stored event's
 * listener by that text, so changing one needs a migration of the incomplete rows, and fails here.
 *
 * <p>Each test that stores rows keys a plan, a job and a date of its own, and reads only those,
 * because the tests share one database. It queues its job past the daily lane's count, which other
 * tests may have filled, and ends it before the test is over, so it leaves none queued.
 */
@IntegrationTest
class SolveEndedListenersIT {

    /** Far enough ahead that no other test's plan is on these dates. */
    private static final LocalDate FIRST_DATE = LocalDate.of(9_300, 1, 1);

    private static final long KEY_PREFIX = 0x0190a5e2_6c69_7374L;

    /** Added to a plan's number to make its job's, so the two never share an ID. */
    private static final int JOB_NUMBERS_FROM = 100;

    private static final Instant REQUESTED = Instant.parse("2027-08-10T05:00:00Z");
    private static final Instant ENDED = REQUESTED.plusSeconds(60);
    private static final Duration WAIT = Duration.ofSeconds(30);

    private static final String APPLY_SOLVE_RESULT = "planning.apply-solve-result";
    private static final String RECORD_SOLVE_FAILURE = "planning.record-solve-failure";

    private static final ValidatedSolution SOLUTION = ValidatedSolution.of(ValidationReport.of(
            List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)), List.of(), List.of()));

    @Autowired
    private PlanRepository plans;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    private StoredPublications publications;

    @Autowired
    private EventPublicationRetries retries;

    @Autowired
    private EventSerializer serializer;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenASolvingPlan_WhenItsJobsSuccessIsDeliveredTwice_ThenItIsReadyWithTheRoutesAndChangedOnce(
            Scenario scenario) {
        SolvingPlan solving = solvingPlan(1);
        scenario.stimulate((tx, publisher) -> {
                    end(solving.job(), SolveEndedListenersIT::succeed);
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> successesHandled(solving), handled -> handled == 1)
                .andVerify(handled -> {
                    PlanDescription ready = describeStoredPlan(solving.plan());
                    assertThat(ready.status()).isEqualTo(new Plan.Status.Ready());
                    assertThat(ready.routes())
                            .extracting(RouteDescription::vehicle)
                            .containsExactly(V1, V2);
                });
        PlanDescription once = describeStoredPlan(solving.plan());
        Version versionOnce = versionOf(solving.plan());
        assertThat(versionOnce).isEqualTo(solving.version().next());

        scenario.stimulate((tx, publisher) -> {
                    deliverAgain(APPLY_SOLVE_RESULT, solving.job());
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> successesHandled(solving), handled -> handled == 1);

        assertThat(describeStoredPlan(solving.plan())).isEqualTo(once);
        assertThat(versionOf(solving.plan())).isEqualTo(versionOnce);
        assertThat(countAuditRecords(ApplySolveResultListener.STEP, solving.plan()))
                .isEqualTo(1);
    }

    @Test
    void GivenANeverSolvedPlan_WhenItsJobsFailureIsDeliveredTwice_ThenItIsDraftAndChangedOnce(Scenario scenario) {
        SolvingPlan solving = solvingPlan(2);
        scenario.stimulate((tx, publisher) -> {
                    end(solving.job(), job -> job.fail(SolveFailure.of(SolveFailureReason.QUEUED_TOO_LONG), ENDED));
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> failuresHandled(solving), handled -> handled == 1)
                .andVerify(handled ->
                        assertThat(describeStoredPlan(solving.plan()).status()).isEqualTo(new Plan.Status.Draft()));
        Version versionOnce = versionOf(solving.plan());
        assertThat(versionOnce).isEqualTo(solving.version().next());

        scenario.stimulate((tx, publisher) -> {
                    deliverAgain(RECORD_SOLVE_FAILURE, solving.job());
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> failuresHandled(solving), handled -> handled == 1);

        assertThat(describeStoredPlan(solving.plan()).status()).isEqualTo(new Plan.Status.Draft());
        assertThat(versionOf(solving.plan())).isEqualTo(versionOnce);
        assertThat(countAuditRecords(RecordSolveFailureListener.STEP, solving.plan()))
                .isEqualTo(1);
    }

    /**
     * Another transaction holds the plan's row when the job ends. Once the listener's save waits for
     * that row, the other moves the plan's version and commits, so the save loses. The scheduled jobs
     * are off here, so nothing delivers the event again: only the listener's own second try, in a new
     * transaction, can make the plan ready.
     *
     * <p>A wait past the pool's {@code lock_timeout} of 2 seconds is a lost race too, so a slow
     * machine makes the listener use another of its tries, and the test still proves the retry.
     */
    @Test
    void GivenAStaleVersionOnTheFirstTry_WhenTheListenerRuns_ThenTheSecondTryCommits(Scenario scenario) {
        SolvingPlan solving = solvingPlan(3);

        scenario.stimulate((tx, publisher) -> {
                    transactions.inTransaction(() -> {
                        lockPlanRow(solving.plan());
                        transactions.inANewTransaction(() -> end(solving.job(), SolveEndedListenersIT::succeed));
                        awaitASessionBlockedByThisOne();
                        incrementVersionOf(solving.plan());
                    });
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> successesHandled(solving), handled -> handled == 1);

        assertThat(describeStoredPlan(solving.plan()).status()).isEqualTo(new Plan.Status.Ready());
        assertThat(versionOf(solving.plan()))
                .as("one step for the other transaction's save, and one for the listener's")
                .isEqualTo(solving.version().next().next());
        assertThat(countAuditRecords(ApplySolveResultListener.STEP, solving.plan()))
                .isEqualTo(1);
    }

    /**
     * The job ends while its plan isn't stored, so the listener's one try fails at once and the
     * registry keeps the publication. Once the plan is there, the kernel's job delivers the event again.
     */
    @Test
    void GivenADeliveryThatFailed_WhenTheRegistryDeliversTheEventAgain_ThenThePlanIsReady(Scenario scenario) {
        PlanId plan = PlanId.of(new UUID(KEY_PREFIX, 4));
        JobId job = JobId.of(new UUID(KEY_PREFIX, JOB_NUMBERS_FROM + 4));
        LocalDate day = FIRST_DATE.plusDays(4);
        Plan unstored = Plan.open(plan, DeliveryDate.of(day), PlansOnDate.none(), day, REQUESTED);
        SolveJob queued = requestSolve(unstored, job, day);
        transactions.inTransaction(() -> jobs.add(queued));
        scenario.stimulate((tx, publisher) -> {
                    end(job, SolveEndedListenersIT::succeed);
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> deliveryOfSuccess(job), status -> status == Status.FAILED);

        transactions.inTransaction(() -> plans.add(unstored));
        scenario.stimulate((tx, publisher) -> {
                    retries.resubmitFailed();
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> deliveryOfSuccess(job), status -> status == Status.COMPLETED);

        assertThat(describeStoredPlan(plan).status()).isEqualTo(new Plan.Status.Ready());
        assertThat(describeStoredPlan(plan).routes())
                .extracting(RouteDescription::vehicle)
                .containsExactly(V1, V2);
        assertThat(countAuditRecords(ApplySolveResultListener.STEP, plan)).isEqualTo(1);
    }

    /** A delivery after a failure or a restart is rebuilt from the stored text, never from the object. */
    @Test
    void GivenASolvesEnd_WhenTheRegistryStoresItAndReadsItBack_ThenItIsTheSameEvent() {
        JobId job = JobId.of(new UUID(KEY_PREFIX, 200));
        PlanId plan = PlanId.of(new UUID(KEY_PREFIX, 201));
        SolveSucceeded succeeded = new SolveSucceeded(
                new EventId("SolveSucceeded", job.value(), Version.of(3), 0), ENDED, job, plan, Lane.DAILY);
        SolveFailed failed = new SolveFailed(
                new EventId("SolveFailed", job.value(), Version.of(3), 0),
                ENDED,
                job,
                plan,
                Lane.DAILY,
                SolveFailureReason.VALIDATOR_REJECTED);

        assertThat(serializer.deserialize(serializer.serialize(succeeded), SolveSucceeded.class))
                .isEqualTo(succeeded);
        assertThat(serializer.deserialize(serializer.serialize(failed), SolveFailed.class))
                .isEqualTo(failed);
    }

    /** A plan solving for a queued daily job, both stored. */
    private SolvingPlan solvingPlan(int n) {
        PlanId plan = PlanId.of(new UUID(KEY_PREFIX, n));
        JobId job = JobId.of(new UUID(KEY_PREFIX, JOB_NUMBERS_FROM + n));
        LocalDate day = FIRST_DATE.plusDays(n);
        transactions.inTransaction(
                () -> plans.add(Plan.open(plan, DeliveryDate.of(day), PlansOnDate.none(), day, REQUESTED)));
        transactions.inTransaction(() -> {
            Plan opened = plans.find(plan).orElseThrow();
            SolveJob queued = requestSolve(opened, job, day);
            plans.save(opened);
            jobs.add(queued);
        });
        return new SolvingPlan(plan, job, versionOf(plan));
    }

    private static SolveJob requestSolve(Plan plan, JobId job, LocalDate day) {
        return plan.requestSolve(
                job,
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                Seed.of(1),
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                day,
                REQUESTED);
    }

    /** Ends a job in a transaction, whose commit publishes its event. */
    private void end(JobId id, Consumer<SolveJob> how) {
        transactions.inTransaction(() -> {
            SolveJob job = jobs.find(id).orElseThrow();
            how.accept(job);
            jobs.save(job);
        });
    }

    private static void succeed(SolveJob job) {
        job.claim(REQUESTED);
        job.startSearch(REQUESTED);
        job.succeed(SOLUTION, anObjective(), someStats(), ENDED);
    }

    /**
     * Has the registry deliver the job's event again, as after a delivery that failed once its change
     * had committed: the stored row is marked failed, and the test runs the kernel's resubmission,
     * whose schedule is off here.
     */
    private void deliverAgain(String listenerId, JobId job) {
        int failed = jdbc.sql("""
                        UPDATE events.event_publication SET status = 'FAILED', completion_date = NULL
                        WHERE listener_id = ? AND serialized_event LIKE ?
                        """).params(listenerId, "%" + job.value() + "%").update();
        assertThat(failed).as("the event's one publication for the listener").isEqualTo(1);
        retries.resubmitFailed();
    }

    /** The state of the success's delivery to its listener, and not to the tests' own recorder. */
    private Status deliveryOfSuccess(JobId job) {
        return jdbc.sql("""
                        SELECT status FROM events.event_publication
                        WHERE listener_id = ? AND serialized_event LIKE ?
                        """)
                .params(APPLY_SOLVE_RESULT, "%" + job.value() + "%")
                .query(Status.class)
                .single();
    }

    private int successesHandled(SolvingPlan solving) {
        return publications.countCompletedBy(APPLY_SOLVE_RESULT, solving.job().value());
    }

    private int failuresHandled(SolvingPlan solving) {
        return publications.countCompletedBy(RECORD_SOLVE_FAILURE, solving.job().value());
    }

    private PlanDescription describeStoredPlan(PlanId plan) {
        return transactions.inTransaction(
                () -> PlanDescription.of(plans.find(plan).orElseThrow()));
    }

    private Version versionOf(PlanId plan) {
        return transactions.inTransaction(() -> plans.find(plan).orElseThrow().version());
    }

    /** How many audit records of a server step name the plan. */
    private int countAuditRecords(String step, PlanId plan) {
        return jdbc.sql("""
                        SELECT count(*)
                        FROM audit.audit_record r
                        JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE r.operation = ? AND n.kind = 'PLAN' AND n.record_id = ?
                        """).params(step, plan.value()).query(Integer.class).single();
    }

    /**
     * Holds the plan's row against another save until this transaction ends, but not against a new
     * row that refers to the plan, such as a route's, which the listener's save writes first.
     */
    private void lockPlanRow(PlanId plan) {
        jdbc.sql("SELECT version FROM planning.plan WHERE id = ? FOR NO KEY UPDATE")
                .param(plan.value())
                .query(Long.class)
                .single();
    }

    private void incrementVersionOf(PlanId plan) {
        jdbc.sql("UPDATE planning.plan SET version = version + 1 WHERE id = ?")
                .param(plan.value())
                .update();
    }

    /** Waits a bounded time, polling, until another session waits for a lock this one holds. */
    private void awaitASessionBlockedByThisOne() {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (countSessionsBlockedByThisOne() == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no session waited for the plan's row within " + WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /**
     * Read from {@code pg_locks}, which shows the locks as they are at each query, in one
     * transaction too.
     */
    private int countSessionsBlockedByThisOne() {
        return jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid))
                        """).query(Integer.class).single();
    }

    /**
     * A stored plan that solves.
     *
     * @param plan the plan
     * @param job the job it waits for, queued
     * @param version the plan's version while it solves
     */
    private record SolvingPlan(PlanId plan, JobId job, Version version) {}
}
