package com.dispatchflow.planning.adapter.out.persistence;

import static com.dispatchflow.planning.adapter.out.persistence.StoredSolutions.everyKindOfReoptimization;
import static com.dispatchflow.planning.adapter.out.persistence.StoredSolutions.everyKindOfSolution;
import static com.dispatchflow.planning.adapter.out.persistence.StoredSolutions.violations;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.anObjective;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.someStats;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.PlanningError.ReoptimizationAlreadyRunning;
import com.dispatchflow.planning.domain.PlanningError.SolveQueueFull;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.planning.domain.plan.QueuedJobs;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolveJobDescription;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveResult;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainAssertions;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.StoredLists;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link SolveJobRepository} against a real PostgreSQL (ADR-126, ADR-127): what a job stores and loads
 * as in every phase, the version, the lane's lock and queue, the claim that skips a locked job, the
 * one unfinished re-optimization (BR-38) and daily job (ADR-187 decision 10) per plan, the
 * unfinished jobs, of all plans and of a date's (BR-128), the stored states the load check refuses,
 * and the writes the database itself refuses.
 *
 * <p>The database is shared, so test {@code n} keys its own jobs and plans. The
 * queue's reads see every job of a lane, so the tests of their contents run in a transaction that
 * first ends every other unfinished job and is rolled back; the claim test, which needs two
 * transactions that commit, uses requests older than any other test's. The tests of a date's jobs
 * store their plans, through the plan's repository, on dates no other test uses.
 */
@IntegrationTest
class SolveJobPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_736f_6c76L;
    private static final Instant REQUESTED = Instant.parse("2027-08-10T05:00:00Z");
    private static final Instant CLAIMED = REQUESTED.plusSeconds(10);
    private static final Instant SEARCH = REQUESTED.plusSeconds(20);
    private static final Instant ENDED = REQUESTED.plusSeconds(60);
    /** Far enough ahead that no other test's plan is on the dates from here. */
    private static final LocalDate STORED_PLANS_FROM = LocalDate.of(9_400, 1, 1);

    private static final Instant LONG_AGO = Instant.parse("2020-01-01T00:00:00Z");
    // These stats count solutions and someStats() counts iterations, so both constants of Counted
    // are stored.
    private static final SolveStats SOLUTIONS_REACHED = new SolveStats(
            "ortools 9.15.6755",
            Optional.of(new SolveStats.Reached(SolveStats.Counted.SOLUTIONS, 3)),
            Duration.ofMillis(2_500));
    // A failed answer's stats have no count to replay the search by (ADR-198).
    private static final SolveStats NOTHING_REACHED =
            new SolveStats("ortools 9.15.6755", Optional.empty(), Duration.ofMillis(4_000));

    @Autowired
    private SolveJobRepository repository;

    @Autowired
    private PlanRepository plans;

    @Autowired
    private Transactions transactions;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private RecordedEvents events;

    @BeforeEach
    void forgetEarlierEvents() {
        events.clear();
    }

    // --- round trips (ADR-127 decision 1)

    /** The states a job stores and loads in, reached through queueing and the job's own commands. */
    enum Scenario {
        DAILY_QUEUED,
        DAILY_BUILDING_MATRIX,
        DAILY_RUNNING,
        DAILY_SUCCEEDED,
        DAILY_REJECTED,
        DAILY_SOLVER_FAILED,
        DAILY_FAILED_IN_THE_QUEUE,
        REOPTIMIZATION_QUEUED,
        REOPTIMIZATION_RUNNING,
        REOPTIMIZATION_SUCCEEDED,
        REOPTIMIZATION_LOCK_NOT_HONOURED;

        SolveJob build(JobId job, PlanId plan) {
            Lane lane = name().startsWith("DAILY") ? Lane.DAILY : Lane.REOPTIMIZATION;
            SolveJob built = QueuedJobs.queue(job, plan, lane, REQUESTED);
            switch (this) {
                case DAILY_QUEUED, REOPTIMIZATION_QUEUED -> {}
                case DAILY_FAILED_IN_THE_QUEUE ->
                    built.fail(SolveFailure.of(SolveFailureReason.QUEUED_TOO_LONG), ENDED);
                case DAILY_BUILDING_MATRIX -> built.claim(CLAIMED);
                default -> {
                    built.claim(CLAIMED);
                    built.startSearch(SEARCH);
                    finish(built);
                }
            }
            return built;
        }

        private void finish(SolveJob running) {
            switch (this) {
                case DAILY_SUCCEEDED -> running.succeed(everyKindOfSolution(), anObjective(), someStats(), ENDED);
                case DAILY_REJECTED ->
                    running.fail(SolveFailure.rejected(violations()), Optional.of(SOLUTIONS_REACHED), ENDED);
                case DAILY_SOLVER_FAILED ->
                    running.fail(
                            SolveFailure.of(SolveFailureReason.SOLVER_FAILED), Optional.of(NOTHING_REACHED), ENDED);
                case REOPTIMIZATION_SUCCEEDED ->
                    running.succeed(
                            ProposalId.of(uuid(9_301)), everyKindOfReoptimization(everyKindOfSolution(), ENDED), ENDED);
                case REOPTIMIZATION_LOCK_NOT_HONOURED ->
                    running.fail(
                            SolveFailure.lockNotHonoured(List.of(violations().get(1))), ENDED);
                default -> {}
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void GivenAJob_WhenAddedAndLoadedInAnotherTransaction_ThenItsWholeStateComesBackAsAdded(Scenario scenario) {
        JobId id = jobId(1 + scenario.ordinal());
        PlanId plan = saveDraftPlan(1 + scenario.ordinal());
        SolveJobDescription added = transactions.inTransaction(() -> {
            SolveJob job = scenario.build(id, plan);
            SolveJobDescription before = SolveJobDescription.of(job);
            repository.add(job);
            return before;
        });

        SolveJob loaded = transactions.inTransaction(() -> repository.find(id).orElseThrow());

        // Read outside the transaction, so a collection the load left unfetched fails here.
        assertThat(SolveJobDescription.of(loaded)).isEqualTo(added.withVersion(Version.of(0)));
        assertThat(loaded.id()).isEqualTo(id);
        assertThat(loaded.plan()).isEqualTo(plan);
        assertThat(loaded.result()).isEqualTo(added.result());
        assertThat(loaded.pendingEvents()).isEmpty();
    }

    @Test
    void GivenNoJobWithAnId_WhenItIsLoaded_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> repository.find(jobId(19)))).isEmpty();
    }

    // --- versions and conflicts

    @Test
    void GivenAnAddedJob_WhenEachPhaseIsSavedInItsOwnTransaction_ThenTheVersionMovesByOneAndTheEventCarriesIt() {
        JobId id = jobId(20);
        PlanId plan = saveDraftPlan(20);
        transactions.inTransaction(() -> repository.add(QueuedJobs.queue(id, plan, Lane.DAILY, REQUESTED)));
        long queued = storedVersion(id);

        changeAndSave(id, job -> job.claim(CLAIMED));
        long claimed = storedVersion(id);
        changeAndSave(id, job -> job.startSearch(SEARCH));
        long searching = storedVersion(id);
        changeAndSave(id, job -> job.succeed(everyKindOfSolution(), anObjective(), someStats(), ENDED));

        assertThat(List.of(queued, claimed, searching, storedVersion(id))).containsExactly(0L, 1L, 2L, 3L);
        assertThat(events.committed())
                .containsExactly(new SolveSucceeded(
                        new EventId("SolveSucceeded", id.value(), Version.of(3), 0), ENDED, id, plan, Lane.DAILY));
        assertThat(transactions.inTransaction(
                        () -> repository.find(id).orElseThrow().result()))
                .contains(resultOf(everyKindOfSolution()));
    }

    @Test
    void GivenTwoTransactionsOnOneJob_WhenTheLaterOneSaves_ThenStaleVersionAndTheFirstChangeStands() {
        JobId id = jobId(21);
        transactions.inTransaction(() -> repository.add(QueuedJobs.queue(id, planId(21), Lane.DAILY, REQUESTED)));

        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    SolveJob mine = repository.find(id).orElseThrow();
                    transactions.inANewTransaction(() -> {
                        SolveJob theirs = repository.find(id).orElseThrow();
                        theirs.claim(CLAIMED);
                        repository.save(theirs);
                    });
                    mine.fail(SolveFailure.of(SolveFailureReason.QUEUED_TOO_LONG), ENDED);
                    repository.save(mine);
                }))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("SolveJob");
                    assertThat(stale.id()).isEqualTo(id.value());
                });

        assertThat(storedVersion(id)).isEqualTo(1L);
        assertThat(transactions.inTransaction(
                        () -> repository.find(id).orElseThrow().phase()))
                .isEqualTo(new SolveJob.Phase.BuildingMatrix(CLAIMED));
    }

    // --- one queued or started re-optimization per plan (BR-38)

    @Test
    void GivenAPlansQueuedReoptimization_WhenAnotherIsAddedPastTheLock_ThenReoptimizationAlreadyRunning() {
        PlanId plan = planId(30);
        transactions.inTransaction(
                () -> repository.add(QueuedJobs.queue(jobId(30), plan, Lane.REOPTIMIZATION, REQUESTED)));
        SolveJob second = QueuedJobs.queue(jobId(31), plan, Lane.REOPTIMIZATION, REQUESTED);

        DomainAssertions.assertRefused(
                () -> transactions.inTransaction(() -> repository.add(second)), new ReoptimizationAlreadyRunning(plan));

        assertThat(transactions.inTransaction(() -> repository.find(jobId(31)))).isEmpty();
    }

    @Test
    void GivenAPlansStartedReoptimization_WhenAnotherIsAddedPastTheLock_ThenReoptimizationAlreadyRunning() {
        PlanId plan = planId(32);
        transactions.inTransaction(() -> repository.add(Scenario.REOPTIMIZATION_RUNNING.build(jobId(32), plan)));
        SolveJob second = QueuedJobs.queue(jobId(33), plan, Lane.REOPTIMIZATION, REQUESTED);

        DomainAssertions.assertRefused(
                () -> transactions.inTransaction(() -> repository.add(second)), new ReoptimizationAlreadyRunning(plan));
    }

    @Test
    void GivenAPlansEndedReoptimizationAndADailyJob_WhenAReoptimizationIsAdded_ThenItIsStored() {
        PlanId plan = planId(34);
        transactions.inTransaction(() -> {
            repository.add(Scenario.REOPTIMIZATION_SUCCEEDED.build(jobId(34), plan));
            repository.add(QueuedJobs.queue(jobId(35), plan, Lane.DAILY, REQUESTED));
        });

        transactions.inTransaction(
                () -> repository.add(QueuedJobs.queue(jobId(36), plan, Lane.REOPTIMIZATION, REQUESTED)));

        assertThat(transactions.inTransaction(() -> repository.find(jobId(36)))).isPresent();
    }

    @Test
    void GivenAStoredJob_WhenAJobWithItsIdIsAdded_ThenTheConstraintViolationPassesThrough() {
        transactions.inTransaction(
                () -> repository.add(QueuedJobs.queue(jobId(37), planId(37), Lane.DAILY, REQUESTED)));

        Throwable refused = catchThrowable(() -> transactions.inTransaction(
                () -> repository.add(QueuedJobs.queue(jobId(37), planId(38), Lane.DAILY, REQUESTED))));

        assertThat(refused).isNotInstanceOf(RuleViolation.class);
        assertThat(Stream.iterate(refused, Objects::nonNull, Throwable::getCause))
                .anyMatch(cause -> cause instanceof ConstraintViolationException violation
                        && "solve_job_pkey".equals(violation.getConstraintName()));
    }

    // --- one queued or started daily job per plan, a backstop for a bug (ADR-187 decision 10)

    @Test
    void GivenAPlansUnfinishedDailyJob_WhenAnotherIsAddedPastItsStatus_ThenTheConstraintViolationPassesThrough() {
        PlanId plan = saveDraftPlan(80);
        transactions.inTransaction(() -> repository.add(QueuedJobs.queue(jobId(80), plan, Lane.DAILY, REQUESTED)));

        try {
            Throwable refused = catchThrowable(() -> transactions.inTransaction(
                    () -> repository.add(QueuedJobs.queue(jobId(81), plan, Lane.DAILY, REQUESTED))));

            assertThat(refused).isNotInstanceOf(RuleViolation.class);
            assertThat(Stream.iterate(refused, Objects::nonNull, Throwable::getCause))
                    .anyMatch(cause -> cause instanceof ConstraintViolationException violation
                            && "solve_job_one_daily_per_plan".equals(violation.getConstraintName()));
            assertThat(transactions.inTransaction(() -> repository.find(jobId(81))))
                    .isEmpty();
        } finally {
            // The shared database's daily lane holds 5 queued jobs at most, so this one leaves it,
            // whether the assertions held or not.
            changeAndSave(jobId(80), job -> job.fail(SolveFailure.of(SolveFailureReason.INTERRUPTED), ENDED));
        }
    }

    @Test
    void GivenAPlansEndedDailyJob_WhenAnotherDailyJobIsAdded_ThenItIsStored() {
        PlanId plan = saveDraftPlan(82);
        transactions.inTransaction(() -> repository.add(Scenario.DAILY_REJECTED.build(jobId(82), plan)));

        transactions.inTransaction(() -> repository.add(QueuedJobs.queue(jobId(83), plan, Lane.DAILY, REQUESTED)));

        try {
            assertThat(transactions.inTransaction(() -> repository.find(jobId(83))))
                    .isPresent();
        } finally {
            changeAndSave(jobId(83), job -> job.fail(SolveFailure.of(SolveFailureReason.INTERRUPTED), ENDED));
        }
    }

    // --- the lane's queue and its lock (BR-112, BR-38, DL §5)

    @Test
    void GivenATransactionHoldingALanesCapacity_WhenAnotherReadsIt_ThenItCannotTakeTheLaneLockButTheOtherLaneIsFree() {
        transactions.inTransaction(() -> {
            assertThat(repository.readCapacityUnderLock(Lane.DAILY).lane()).isEqualTo(Lane.DAILY);
            assertThatThrownBy(() -> transactions.inANewTransaction(() -> {
                        setShortLockTimeout();
                        repository.readCapacityUnderLock(Lane.DAILY);
                    }))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            transactions.inANewTransaction(() -> {
                setShortLockTimeout();
                assertThat(repository.readCapacityUnderLock(Lane.REOPTIMIZATION).lane())
                        .isEqualTo(Lane.REOPTIMIZATION);
            });
        });
    }

    /** A lock taken in a transaction of the call's own would be gone before the caller acts. */
    @Test
    void GivenNoTransaction_WhenALanesCapacityIsReadUnderLock_ThenTheCallIsRefused() {
        assertThatThrownBy(() -> repository.readCapacityUnderLock(Lane.DAILY))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void GivenFourQueuedDailyJobs_WhenTheCapacityIsRead_ThenAFifthQueuesAndASixthIsRefused() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            for (int n = 40; n < 44; n++) {
                repository.add(QueuedJobs.queue(jobId(n), planId(n), Lane.DAILY, REQUESTED));
            }
            repository.add(QueuedJobs.queue(
                    jobId(44), planId(44), Lane.DAILY, repository.readCapacityUnderLock(Lane.DAILY), REQUESTED));
            LaneCapacity full = repository.readCapacityUnderLock(Lane.DAILY);

            DomainAssertions.assertRefused(
                    () -> QueuedJobs.queue(jobId(45), planId(45), Lane.DAILY, full, REQUESTED),
                    new SolveQueueFull(Lane.DAILY, LaneCapacity.QUEUE_LIMIT));
        });
    }

    @Test
    void GivenAJobBuildingItsMatrixOrRunning_WhenTheCapacityIsRead_ThenItCountsAsStartedNotQueued() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            for (int n = 46; n < 50; n++) {
                repository.add(QueuedJobs.queue(jobId(n), planId(n), Lane.DAILY, REQUESTED));
            }
            repository.add(Scenario.DAILY_BUILDING_MATRIX.build(jobId(50), planId(50)));
            repository.add(Scenario.DAILY_RUNNING.build(jobId(51), planId(51)));
            LaneCapacity capacity = repository.readCapacityUnderLock(Lane.DAILY);

            assertThat(QueuedJobs.queue(jobId(52), planId(52), Lane.DAILY, capacity, REQUESTED))
                    .isNotNull();
        });
    }

    @Test
    void GivenAPlansQueuedOrStartedReoptimization_WhenTheCapacityIsRead_ThenItHoldsThatPlanAndNoOther() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            repository.add(QueuedJobs.queue(jobId(53), planId(53), Lane.REOPTIMIZATION, REQUESTED));
            repository.add(Scenario.REOPTIMIZATION_RUNNING.build(jobId(54), planId(54)));
            repository.add(Scenario.REOPTIMIZATION_SUCCEEDED.build(jobId(55), planId(55)));
            repository.add(QueuedJobs.queue(jobId(56), planId(56), Lane.DAILY, REQUESTED));
            LaneCapacity capacity = repository.readCapacityUnderLock(Lane.REOPTIMIZATION);

            DomainAssertions.assertRefused(
                    () -> QueuedJobs.queue(jobId(57), planId(53), Lane.REOPTIMIZATION, capacity, REQUESTED),
                    new ReoptimizationAlreadyRunning(planId(53)));
            DomainAssertions.assertRefused(
                    () -> QueuedJobs.queue(jobId(58), planId(54), Lane.REOPTIMIZATION, capacity, REQUESTED),
                    new ReoptimizationAlreadyRunning(planId(54)));
            assertThat(QueuedJobs.queue(jobId(59), planId(55), Lane.REOPTIMIZATION, capacity, REQUESTED))
                    .isNotNull();
            assertThat(QueuedJobs.queue(jobId(60), planId(56), Lane.REOPTIMIZATION, capacity, REQUESTED))
                    .isNotNull();
        });
    }

    // --- claiming (ADR-051, TS §6)

    @Test
    void GivenTwoQueuedJobs_WhenTwoTransactionsEachClaimTheNext_ThenEachTakesADifferentJobOldestFirstWithoutWaiting() {
        JobId older = jobId(61);
        JobId newer = jobId(62);
        transactions.inTransaction(() -> {
            repository.add(QueuedJobs.queue(newer, planId(62), Lane.DAILY, LONG_AGO.plusSeconds(1)));
            repository.add(QueuedJobs.queue(older, planId(61), Lane.DAILY, LONG_AGO));
        });
        List<JobId> claimed = new ArrayList<>();

        transactions.inTransaction(() -> {
            SolveJob first = repository.lockOldestQueued(Lane.DAILY).orElseThrow();
            transactions.inANewTransaction(() -> {
                setShortLockTimeout();
                SolveJob second = repository.lockOldestQueued(Lane.DAILY).orElseThrow();
                second.claim(CLAIMED);
                repository.save(second);
                claimed.add(second.id());
            });
            assertThat(first.phase()).isEqualTo(new SolveJob.Phase.Queued());
            first.claim(CLAIMED);
            repository.save(first);
            claimed.addFirst(first.id());
        });

        assertThat(claimed).containsExactly(older, newer);
        assertThat(storedPhase(older)).isEqualTo("BUILDING_MATRIX");
        assertThat(storedPhase(newer)).isEqualTo("BUILDING_MATRIX");
    }

    /** A lock taken in a transaction of the call's own would be gone before the caller acts. */
    @Test
    void GivenNoTransaction_WhenTheOldestQueuedJobIsLocked_ThenTheCallIsRefused() {
        assertThatThrownBy(() -> repository.lockOldestQueued(Lane.DAILY))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void GivenALaneWithNoQueuedJob_WhenItsOldestQueuedJobIsLocked_ThenThereIsNone() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            repository.add(Scenario.DAILY_RUNNING.build(jobId(63), planId(63)));
            repository.add(QueuedJobs.queue(jobId(64), planId(64), Lane.REOPTIMIZATION, REQUESTED));

            assertThat(repository.lockOldestQueued(Lane.DAILY)).isEmpty();
            assertThat(repository.lockOldestQueued(Lane.REOPTIMIZATION).map(SolveJob::id))
                    .contains(jobId(64));
        });
    }

    // --- the unfinished jobs (BR-32, BR-74, BR-85, BR-112)

    @Test
    void GivenJobsInEveryPhase_WhenTheUnfinishedAreRead_ThenTheyAreTheQueuedAndStartedOnesOldestFirst() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            repository.add(QueuedJobs.queue(jobId(65), planId(65), Lane.DAILY, REQUESTED.plusSeconds(3)));
            repository.add(Scenario.DAILY_SUCCEEDED.build(jobId(66), planId(66)));
            repository.add(Scenario.DAILY_REJECTED.build(jobId(67), planId(67)));
            repository.add(Scenario.REOPTIMIZATION_RUNNING.build(jobId(68), planId(68)));
            repository.add(QueuedJobs.queue(jobId(69), planId(69), Lane.REOPTIMIZATION, REQUESTED.minusSeconds(1)));
            repository.add(Scenario.DAILY_BUILDING_MATRIX.build(jobId(70), planId(70)));

            assertThat(repository.listUnfinished()).containsExactly(jobId(69), jobId(68), jobId(70), jobId(65));
        });
    }

    @Test
    void GivenNoUnfinishedJob_WhenTheUnfinishedAreRead_ThenThereAreNone() {
        inATransactionRolledBack(() -> {
            endEveryUnfinishedJob();
            repository.add(Scenario.DAILY_FAILED_IN_THE_QUEUE.build(jobId(71), planId(71)));

            assertThat(repository.listUnfinished()).isEmpty();
        });
    }

    // --- the unfinished jobs of a date's plans (BR-128)

    @Test
    void GivenJobsOfPlansOnTwoDates_WhenADatesUnfinishedAreRead_ThenTheyAreThatDatesQueuedAndStartedOnesOldestFirst() {
        DeliveryDate day = DeliveryDate.of(LocalDate.of(2040, 3, 1));
        DeliveryDate nextDay = DeliveryDate.of(day.value().plusDays(1));
        PlanId cancelled = planId(72);
        PlanId open = planId(73);
        PlanId later = planId(74);
        transactions.inTransaction(() -> plans.add(opened(cancelled, day)));
        owner.sql("UPDATE planning.plan SET status = 'CANCELLED', revision = 1, cancelled_at = opened_at WHERE id = ?")
                .param(cancelled.value())
                .update();
        transactions.inTransaction(() -> {
            plans.add(opened(open, day));
            plans.add(opened(later, nextDay));
        });
        transactions.inTransaction(() -> {
            repository.add(QueuedJobs.queue(jobId(72), open, Lane.DAILY, REQUESTED.plusSeconds(2)));
            repository.add(Scenario.REOPTIMIZATION_RUNNING.build(jobId(73), cancelled));
            repository.add(Scenario.DAILY_SUCCEEDED.build(jobId(74), open));
            repository.add(QueuedJobs.queue(jobId(75), later, Lane.DAILY, REQUESTED.minusSeconds(1)));
        });

        assertThat(transactions.inTransaction(() -> repository.listUnfinishedOn(day)))
                .containsExactly(jobId(73), jobId(72));
    }

    @Test
    void GivenADateWhosePlansHaveNoUnfinishedJob_WhenItsUnfinishedAreRead_ThenThereAreNone() {
        DeliveryDate day = DeliveryDate.of(LocalDate.of(2040, 3, 5));
        PlanId ended = planId(76);
        transactions.inTransaction(() -> plans.add(opened(ended, day)));
        transactions.inTransaction(() -> repository.add(Scenario.DAILY_REJECTED.build(jobId(76), ended)));

        assertThat(transactions.inTransaction(() -> repository.listUnfinishedOn(day)))
                .isEmpty();
        assertThat(transactions.inTransaction(() ->
                        repository.listUnfinishedOn(DeliveryDate.of(day.value().plusDays(1)))))
                .isEmpty();
    }

    private static Plan opened(PlanId plan, DeliveryDate date) {
        return Plan.open(plan, date, PlansOnDate.none(), date.value(), REQUESTED);
    }

    // --- the load check (ADR-127 decision 1): stored rows damaged with SQL

    static Stream<Arguments> damagedRows() {
        String basis = "a basis revision belongs to a re-optimization, and only to one";
        String limit = "a re-optimization's limit is 20 seconds";
        String result = "a result belongs to a succeeded daily job, and only to one";
        String times = "the phase's times are out of order";
        String violationsMatch = "violations are listed exactly for a rejection or an unhonoured lock";
        String refused = "a stored value is refused with ";
        // No case takes a succeeded daily job's result away: its lane and phase say it has one, so
        // with its result rows deleted it would load with an empty result.
        return Stream.of(
                Arguments.of(
                        "a re-optimization limit other than 20 s",
                        1001,
                        Scenario.REOPTIMIZATION_QUEUED,
                        (Damage) rows -> rows.update("solve_job", "solve_limit = 45000000000"),
                        "SolveJob",
                        limit),
                Arguments.of(
                        "a queued job with a result",
                        1002,
                        Scenario.DAILY_QUEUED,
                        (Damage) rows -> rows.run("""
                                INSERT INTO planning.solve_job_excluded_vehicle (solve_job_id, position, vehicle_id, cause)
                                VALUES (?, 0, gen_random_uuid(), 'NO_DRIVER')
                                """),
                        "SolveJob",
                        result),
                Arguments.of(
                        "a re-optimization that succeeded with a result",
                        1003,
                        Scenario.REOPTIMIZATION_SUCCEEDED,
                        (Damage) rows -> rows.run("""
                                INSERT INTO planning.solve_job_route (solve_job_id, position, vehicle_id, driver_id)
                                VALUES (?, 0, gen_random_uuid(), gen_random_uuid())
                                """),
                        "SolveJob",
                        result),
                Arguments.of(
                        "a claim before the request",
                        1004,
                        Scenario.DAILY_BUILDING_MATRIX,
                        (Damage) rows -> rows.update("solve_job", "claimed_at = requested_at - interval '1 second'"),
                        "SolveJob",
                        times),
                Arguments.of(
                        "a search before the claim",
                        1005,
                        Scenario.DAILY_RUNNING,
                        (Damage) rows ->
                                rows.update("solve_job", "search_started_at = claimed_at - interval '1 second'"),
                        "SolveJob",
                        times),
                Arguments.of(
                        "an end before the search",
                        1006,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job", "ended_at = search_started_at - interval '1 second'"),
                        "SolveJob",
                        times),
                Arguments.of(
                        "a failure before the request",
                        1007,
                        Scenario.DAILY_FAILED_IN_THE_QUEUE,
                        (Damage) rows -> rows.update("solve_job", "ended_at = requested_at - interval '1 second'"),
                        "SolveJob",
                        times),
                Arguments.of(
                        "a rejection without its violations",
                        1008,
                        Scenario.DAILY_REJECTED,
                        (Damage) rows -> rows.run("DELETE FROM planning.solve_job_violation WHERE solve_job_id = ?"),
                        "SolveFailure",
                        violationsMatch),
                Arguments.of(
                        "violations on a failure that lists none",
                        1009,
                        Scenario.DAILY_FAILED_IN_THE_QUEUE,
                        (Damage) rows -> rows.insertViolation(0),
                        "SolveFailure",
                        violationsMatch),
                Arguments.of(
                        "violations on a job that hasn't failed",
                        1010,
                        Scenario.DAILY_RUNNING,
                        (Damage) rows -> rows.insertViolation(0),
                        "SolveJob",
                        "violations belong to a failed job"),
                Arguments.of(
                        "a stop on no route of the result",
                        1011,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job_stop", "route_position = route_position + 10"),
                        "SolvedRoute",
                        "a solved stop is on one of its solution's routes"),
                Arguments.of(
                        "a route's stops stored out of their order",
                        1012,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update(
                                "solve_job_stop", "stop_position = 1 - stop_position", "route_position = 0"),
                        "SolvedRoute",
                        "a solved route's stops are stored in their order"),
                Arguments.of(
                        "a stop served before it is reached",
                        1013,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job_stop", "start_seconds = arrival_seconds - 1"),
                        "StopPlan",
                        refused + "INVALID_STOP_TIMES"),
                Arguments.of(
                        "a route that returns before it leaves",
                        1014,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update(
                                "solve_job_route",
                                "returns_at_seconds = leaves_at_seconds - 1",
                                "times_date IS NOT NULL"),
                        "RoutePlan",
                        refused + "INVALID_ROUTE_TIMES"),
                Arguments.of(
                        "a drop's earliest time before its day",
                        1015,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job_drop", "earliest_seconds = -1", "reason = 'SHIFT'"),
                        "DroppedOrder",
                        refused + "TIME_BEFORE_THE_DAY"),
                Arguments.of(
                        "a drop's limit before its day",
                        1016,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job_drop", "fact_limit_seconds = -1", "reason = 'SHIFT'"),
                        "DaySeconds",
                        refused + "OUTSIDE_THE_DAY"),
                Arguments.of(
                        "result routes whose positions start past the first",
                        1017,
                        Scenario.DAILY_SUCCEEDED,
                        (Damage) rows -> rows.update("solve_job_route", "position = position + 1"),
                        "SolveJob",
                        StoredLists.GAP),
                shiftedRowsCase("failure violations", 1018, Scenario.DAILY_REJECTED, "solve_job_violation"),
                shiftedRowsCase("result stops", 1019, Scenario.DAILY_SUCCEEDED, "solve_job_stop"),
                shiftedRowsCase("result drops", 1020, Scenario.DAILY_SUCCEEDED, "solve_job_drop"),
                shiftedRowsCase(
                        "result excluded vehicles", 1021, Scenario.DAILY_SUCCEEDED, "solve_job_excluded_vehicle"));
    }

    // Each sets every column of the objective or of the stats, so a phase rule refuses it, never a
    // rule of a whole group.
    private static final String NO_OBJECTIVE = "objective_travel = NULL, objective_drops = NULL,"
            + " objective_door_window = NULL, objective_fixed_vehicles = NULL, objective_lateness = NULL,"
            + " objective_orphaned_stops = NULL, objective_moved_stops = NULL";
    private static final String AN_OBJECTIVE = "objective_travel = 1, objective_drops = 2,"
            + " objective_door_window = 3, objective_fixed_vehicles = 4, objective_lateness = 5,"
            + " objective_orphaned_stops = 6, objective_moved_stops = 7";
    private static final String NO_STATS =
            "solver_version = NULL, reached_counted = NULL, reached_count = NULL, search_time = NULL";
    private static final String SOME_STATS =
            "solver_version = 'v', reached_counted = 'ITERATIONS', reached_count = 1, search_time = 1";

    /** A gap case: every row of one of the job's lists moved one position on, so none holds the first. */
    private static Arguments shiftedRowsCase(String list, int n, Scenario scenario, String table) {
        return Arguments.of(
                list + " whose positions start past the first",
                n,
                scenario,
                (Damage) rows -> rows.update(table, "position = position + 1"),
                "SolveJob",
                StoredLists.GAP);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedRows")
    void GivenAStoredJobBreakingAnInvariantAtRest_WhenLoaded_ThenStoredStateInvalid(
            String broken, int n, Scenario scenario, Damage damage, String subject, String detail) {
        JobId id = jobId(n);
        PlanId plan = saveDraftPlan(n);
        transactions.inTransaction(() -> repository.add(scenario.build(id, plan)));

        damage.apply(new Rows(owner, id));

        assertThatThrownBy(() -> transactions.inTransaction(() -> repository.find(id)))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo(subject);
                    assertThat(invalid.detail()).isEqualTo(detail);
                });
    }

    static Stream<Arguments> damagedColumns() {
        return Stream.of(
                Arguments.of(
                        "a rule code that is no row ID",
                        1101,
                        Scenario.DAILY_REJECTED,
                        (Damage) rows -> rows.update("solve_job_violation", "rule = 'not a rule'"),
                        "RuleCode"),
                Arguments.of(
                        "a basis revision below 1",
                        1102,
                        Scenario.REOPTIMIZATION_QUEUED,
                        (Damage) rows -> rows.update("solve_job", "basis_revision = 0"),
                        "RevisionNo"),
                Arguments.of(
                        "a solver that is no solver's name",
                        1103,
                        Scenario.DAILY_QUEUED,
                        (Damage) rows -> rows.update("solve_job", "solver = 'OR Tools'"),
                        "SolverName"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedColumns")
    void GivenAStoredColumnItsValueRefuses_WhenTheJobIsLoaded_ThenItsConverterRaisesStoredStateInvalid(
            String broken, int n, Scenario scenario, Damage damage, String subject) {
        JobId id = jobId(n);
        PlanId plan = saveDraftPlan(n);
        transactions.inTransaction(() -> repository.add(scenario.build(id, plan)));

        damage.apply(new Rows(owner, id));

        // Hibernate wraps a converter's exception, and Spring wraps Hibernate's.
        Throwable thrown = catchThrowable(() -> transactions.inTransaction(() -> repository.find(id)));
        assertThat(storedStateInvalidIn(thrown).subject()).isEqualTo(subject);
    }

    static Stream<Arguments> damageTheSchemaForbids() {
        return Stream.of(
                Arguments.of("a basis revision on a daily job", 1201, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "basis_revision = 1")),
                Arguments.of(
                        "a re-optimization without a basis revision", 1202, Scenario.REOPTIMIZATION_QUEUED, (Damage)
                                rows -> rows.update("solve_job", "basis_revision = NULL")),
                Arguments.of("a lane no job has", 1203, Scenario.DAILY_QUEUED, (Damage)
                        rows -> rows.update("solve_job", "lane = 'NIGHTLY'")),
                Arguments.of("a phase no job has", 1204, Scenario.DAILY_QUEUED, (Damage)
                        rows -> rows.update("solve_job", "phase = 'PAUSED'")),
                Arguments.of("a queued job with a claim", 1205, Scenario.DAILY_QUEUED, (Damage)
                        rows -> rows.update("solve_job", "claimed_at = requested_at")),
                Arguments.of("a running job without its search start", 1206, Scenario.DAILY_RUNNING, (Damage)
                        rows -> rows.update("solve_job", "search_started_at = NULL")),
                Arguments.of("a succeeded job without its end", 1207, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "ended_at = NULL")),
                Arguments.of("a failed job without its reason", 1208, Scenario.DAILY_REJECTED, (Damage)
                        rows -> rows.update("solve_job", "failure_reason = NULL")),
                Arguments.of("a reason no failure has", 1209, Scenario.DAILY_REJECTED, (Damage)
                        rows -> rows.update("solve_job", "failure_reason = 'TIRED'")),
                Arguments.of("a route plan missing its return", 1210, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job_route", "returns_at_seconds = NULL")),
                Arguments.of("a reason no drop has", 1211, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job_drop", "reason = 'LOST'")),
                Arguments.of(
                        "a pin drop without its target", 1212, Scenario.DAILY_SUCCEEDED, (Damage) rows -> rows.update(
                                "solve_job_drop",
                                "pin_vehicle_id = NULL, pin_driver_id = NULL",
                                "reason = 'PIN_NOT_HONOURED'")),
                Arguments.of("a pin drop naming a vehicle and a driver", 1213, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update(
                                "solve_job_drop",
                                "pin_vehicle_id = gen_random_uuid(), pin_driver_id = gen_random_uuid()",
                                "reason = 'PIN_NOT_HONOURED'")),
                Arguments.of("a capacity drop missing a figure", 1214, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job_drop", "volume = NULL", "reason = 'CAPACITY'")),
                Arguments.of(
                        "a displaced drop with a weight", 1215, Scenario.DAILY_SUCCEEDED, (Damage) rows -> rows.update(
                                "solve_job_drop",
                                "weight = 1, volume = 1, largest_weight_capacity = 1, largest_volume_capacity = 1",
                                "reason = 'DISPLACED'")),
                Arguments.of("a time window drop without its fact", 1216, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update(
                                "solve_job_drop",
                                "fact_limit_date = NULL, fact_limit_seconds = NULL, earliest_date = NULL, earliest_seconds = NULL",
                                "reason = 'TIME_WINDOW'")),
                Arguments.of("a cause no exclusion has", 1217, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job_excluded_vehicle", "cause = 'BORED'")),
                Arguments.of("two stops at one place on a route", 1218, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job_stop", "stop_position = 0")),
                Arguments.of("an objective missing a term", 1219, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "objective_lateness = NULL")),
                Arguments.of("stats missing their count", 1220, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "reached_count = NULL")),
                Arguments.of("a count no budget has", 1221, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "reached_counted = 'SECONDS'")),
                Arguments.of("a negative count", 1222, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "reached_count = -1")),
                Arguments.of("a negative search time", 1223, Scenario.DAILY_REJECTED, (Damage)
                        rows -> rows.update("solve_job", "search_time = -1")),
                Arguments.of("a negative seed", 1224, Scenario.DAILY_QUEUED, (Damage)
                        rows -> rows.update("solve_job", "seed = -1")),
                Arguments.of("a seed past the largest int", 1225, Scenario.DAILY_QUEUED, (Damage)
                        rows -> rows.update("solve_job", "seed = 2147483648")),
                Arguments.of("a succeeded daily job without its reached count", 1226, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", "reached_counted = NULL, reached_count = NULL")),
                Arguments.of("a reached count without the stats", 1227, Scenario.DAILY_FAILED_IN_THE_QUEUE, (Damage)
                        rows -> rows.update("solve_job", "reached_counted = 'SOLUTIONS', reached_count = 1")),
                // Each of these three breaks one of V18's CHECKs and no other.
                Arguments.of("a search time without the solver's version", 1228, Scenario.DAILY_SOLVER_FAILED, (Damage)
                        rows -> rows.update("solve_job", "solver_version = NULL")),
                Arguments.of("what a count counts without the count", 1229, Scenario.DAILY_SOLVER_FAILED, (Damage)
                        rows -> rows.update("solve_job", "reached_counted = 'SOLUTIONS'")),
                Arguments.of("a rejection's stats without their count", 1230, Scenario.DAILY_REJECTED, (Damage)
                        rows -> rows.update("solve_job", "reached_counted = NULL, reached_count = NULL")),
                Arguments.of("a succeeded daily job without its objective", 1022, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", NO_OBJECTIVE)),
                Arguments.of("an objective on a job still running", 1023, Scenario.DAILY_RUNNING, (Damage)
                        rows -> rows.update("solve_job", AN_OBJECTIVE)),
                Arguments.of("an objective on a failed job", 1024, Scenario.DAILY_REJECTED, (Damage)
                        rows -> rows.update("solve_job", AN_OBJECTIVE)),
                Arguments.of("a succeeded daily job without its stats", 1025, Scenario.DAILY_SUCCEEDED, (Damage)
                        rows -> rows.update("solve_job", NO_STATS)),
                Arguments.of("stats on a job still running", 1026, Scenario.DAILY_RUNNING, (Damage)
                        rows -> rows.update("solve_job", SOME_STATS)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damageTheSchemaForbids")
    void GivenAStoredJob_WhenARowIsDamagedAsTheSchemaForbids_ThenTheDatabaseRefusesTheWrite(
            String broken, int n, Scenario scenario, Damage damage) {
        JobId id = jobId(n);
        PlanId plan = saveDraftPlan(n);
        transactions.inTransaction(() -> repository.add(scenario.build(id, plan)));
        Rows rows = new Rows(owner, id);

        assertThatThrownBy(() -> damage.apply(rows)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(transactions.inTransaction(() -> repository.find(id))).isPresent();
    }

    /** One damage done with SQL to a stored job's rows. */
    @FunctionalInterface
    interface Damage {
        void apply(Rows rows);
    }

    /** The SQL the damage cases run on one job's rows; every statement is the test's own constant. */
    record Rows(JdbcClient jdbc, JobId job) {

        /** Sets columns of the job's rows in one of Planning's solve job tables. */
        void update(String table, String assignments) {
            update(table, assignments, "TRUE");
        }

        /** Sets columns of those of the job's rows in one of its tables that meet a condition. */
        void update(String table, String assignments, String condition) {
            String key = table.equals("solve_job") ? "id" : "solve_job_id";
            jdbc.sql("UPDATE planning." + table + " SET " + assignments + " WHERE " + key + " = ? AND (" + condition
                            + ")")
                    .param(job.value())
                    .update();
        }

        /** Stores a violation of BR-05 on a route at a position of the job's violations. */
        void insertViolation(int position) {
            jdbc.sql("""
                            INSERT INTO planning.solve_job_violation (solve_job_id, position, rule, route_id)
                            VALUES (?, ?, 'BR-05', gen_random_uuid())
                            """).params(job.value(), position).update();
        }

        /** Runs a statement whose one parameter is the job's UUID. */
        void run(String statement) {
            jdbc.sql(statement).param(job.value()).update();
        }
    }

    private static SolveResult resultOf(ValidatedSolution solution) {
        return new SolveResult(
                solution.routes(), solution.dropped(), solution.excludedVehicles(), anObjective(), someStats());
    }

    // --- helpers

    private void changeAndSave(JobId id, Consumer<SolveJob> change) {
        transactions.inTransaction(() -> {
            SolveJob job = repository.find(id).orElseThrow();
            change.accept(job);
            repository.save(job);
        });
    }

    /** Runs work in a transaction that is rolled back, so what it stores is seen by no other test. */
    private void inATransactionRolledBack(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            work.run();
            status.setRollbackOnly();
        });
    }

    /**
     * Ends every job another test left queued or started, inside a transaction that is rolled back,
     * so a read of a lane's queue sees only the jobs the test stores next.
     */
    private void endEveryUnfinishedJob() {
        jdbc.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'INTERRUPTED', ended_at = requested_at,
                    claimed_at = NULL, search_started_at = NULL
                WHERE phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING')
                """).update();
    }

    private void setShortLockTimeout() {
        jdbc.sql("SET LOCAL lock_timeout = '200ms'").update();
    }

    private long storedVersion(JobId job) {
        return jdbc.sql("SELECT version FROM planning.solve_job WHERE id = ?")
                .param(job.value())
                .query(Long.class)
                .single();
    }

    private String storedPhase(JobId job) {
        return jdbc.sql("SELECT phase FROM planning.solve_job WHERE id = ?")
                .param(job.value())
                .query(String.class)
                .single();
    }

    private static StoredStateInvalid storedStateInvalidIn(Throwable thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof StoredStateInvalid invalid) {
                return invalid;
            }
        }
        throw new AssertionError("no StoredStateInvalid in the cause chain of " + thrown);
    }

    // --- keys

    private static JobId jobId(int n) {
        return JobId.of(uuid(n));
    }

    private static PlanId planId(int n) {
        return PlanId.of(uuid(100_000 + n));
    }

    /**
     * A plan stored as a draft, on a date of its own, for a job whose end the test commits.
     * Planning's listener hears that end, and fails on a plan that doesn't exist. A draft waits for
     * no job, so the listener leaves it alone and never loads the job, which the test may damage.
     */
    private PlanId saveDraftPlan(int n) {
        PlanId plan = planId(n);
        DeliveryDate date = DeliveryDate.of(STORED_PLANS_FROM.plusDays(n));
        transactions.inTransaction(() -> plans.add(opened(plan, date)));
        return plan;
    }

    private static UUID uuid(long n) {
        return new UUID(KEY_PREFIX, n);
    }
}
