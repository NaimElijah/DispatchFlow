package com.dispatchflow.planning.adapter.in.job;

import static com.dispatchflow.planning.application.service.DayToSolve.TODAY;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.anObjective;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.someStats;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.planning.application.port.out.FixedSolveConfiguration;
import com.dispatchflow.planning.application.port.out.InMemoryStoredMatrices;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates;
import com.dispatchflow.planning.application.port.out.RecordedTravelTimes;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.proposal.ProposalRepository;
import com.dispatchflow.planning.application.port.out.settings.InMemoryPlanningSettingsRepository;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.ScriptedRouteOptimizer;
import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.SolveRequestAssemblerChange;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJob;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJobChange;
import com.dispatchflow.planning.application.spi.ExecutionFacts;
import com.dispatchflow.planning.application.spi.LiveStateFact;
import com.dispatchflow.planning.application.spi.StartedRoutesFact;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.ReoptimizationProposal;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link SolveLaneWorkers}: each step runs the lane's next job over a real {@code RunSolveJob} on
 * fakes, logs a defect with its job and no message, and asks the pause ADR-187 decides; the loop
 * stops when the workers are destroyed; and a property turns them off. No test sleeps: a step is
 * called directly or run by the loop, and the loop's pause is the test's own.
 */
class SolveLaneWorkersTest {

    private static final Instant NOW = Instant.parse("2027-06-15T04:00:00.123456Z");
    private static final JobId FIRST = JobId.of(uuid(7_001));
    private static final JobId SECOND = JobId.of(uuid(7_002));
    /** A message that quotes a customer's address, as a careless exception's might. */
    private static final String PERSONAL = "no orders for Rehov Herzl 12, Beer Sheva";

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(SolveLaneWorkers.class);

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final ScriptedRouteOptimizer optimizer = new ScriptedRouteOptimizer(new DailyAnswer.Solved(
            ValidatedSolution.of(ValidationReport.of(
                    List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)), List.of(), List.of())),
            anObjective(),
            someStats()));
    private final List<Duration> paused = new ArrayList<>();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private OrdersForDate orders = new BrokenOnce();

    private SolveLaneWorkers workers() {
        return new SolveLaneWorkers(runSolveJob(), paused::add);
    }

    private RunSolveJob runSolveJob() {
        InMemoryStoredMatrices storedMatrices = new InMemoryStoredMatrices();
        AuditLogService auditLog = new AuditLogService(appended);
        SolveRequestAssembler assembler = new SolveRequestAssembler(
                new RecordedTravelTimes(),
                new SolveRequestAssemblerChange(
                        plans,
                        jobs,
                        new InMemoryPlanningSettingsRepository(),
                        new FixedSolveConfiguration(FixedSolveConfiguration.DEFAULTS),
                        storedMatrices,
                        new FixedFleetFacts(DayToSolve.register(), DayToSolve.roster()),
                        orders,
                        point -> false,
                        new NoExecutionFacts()));
        RunSolveJobChange change = new RunSolveJobChange(
                jobs,
                plans,
                new NoProposals(),
                storedMatrices,
                new FixedClock(NOW, TODAY),
                new SequentialIds(0x0193a4b27c1d8100L),
                auditLog);
        return new RunSolveJob(assembler, optimizer, new RecordedLiveUpdates(), change);
    }

    /** Queues a daily job on a plan of its own, keyed apart from the other's. */
    private void queue(JobId job, long planKeys, Instant requestedAt) {
        Plan plan = aPlan().keyed(planKeys, DayToSolve.DATE).draft();
        SolveJob queued = plan.requestSolve(
                job,
                SolverName.OR_TOOLS,
                SolveLimit.daily(Duration.ofSeconds(30)),
                Seed.of(1),
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                TODAY,
                requestedAt);
        plans.addSaved(plan);
        jobs.add(queued);
    }

    @Test
    void GivenTheAssemblerThrows_WhenTheWorkerRuns_ThenItLogsAndClaimsTheNextJob() {
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        queue(SECOND, 0x0193a4b27c1d8300L, NOW.minusSeconds(5));
        SolveLaneWorkers workers = workers();

        Duration afterTheDefect = workers.runNextJob(Lane.DAILY);
        Duration afterTheNext = workers.runNextJob(Lane.DAILY);

        assertThat(afterTheDefect).isZero();
        assertThat(afterTheNext).isZero();
        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry(SolveLaneWorkers.JOB, FIRST.value())
                    .containsEntry(SolveLaneWorkers.EXCEPTION, "IllegalStateException");
            assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains("Herzl"));
            assertThat(line.getMDCPropertyMap()).containsKey("traceId");
            assertThat(line.getThrowableProxy()).isNotNull();
        });
        assertThat(jobs.find(FIRST).orElseThrow().phase())
                .isEqualTo(new SolveJob.Phase.Failed(
                        SolveFailure.of(SolveFailureReason.INTERRUPTED), Optional.empty(), NOW));
        assertThat(jobs.find(SECOND).orElseThrow().phase()).isInstanceOf(SolveJob.Phase.Succeeded.class);
    }

    @Test
    void GivenAnEmptyLane_WhenTheWorkerRuns_ThenItPausesForTheIdlePause() {
        assertThat(workers().runNextJob(Lane.DAILY)).isEqualTo(SolveLaneWorkers.IDLE_PAUSE);
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenAClaimThatFails_WhenTheWorkerRuns_ThenItLogsTheLaneValueFreeAndPausesForTheFailurePause() {
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        // The claim's save fails, quoting an address, before any job is claimed.
        jobs.breakTheSaveAfter(0, new IllegalStateException(PERSONAL));

        Duration wait = workers().runNextJob(Lane.DAILY);

        assertThat(wait).isEqualTo(SolveLaneWorkers.FAILURE_PAUSE);
        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry(SolveLaneWorkers.LANE, "DAILY")
                    .containsEntry(SolveLaneWorkers.EXCEPTION, "IllegalStateException")
                    .doesNotContainKey(SolveLaneWorkers.JOB);
            assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains("Herzl"));
            assertThat(line.getThrowableProxy()).isNotNull();
        });
    }

    @Test
    void GivenTwoSteps_WhenTheWorkerRuns_ThenEachHasAFreshTraceIdThatItsAuditRecordsShare() {
        orders = new FixedOrdersForDate(DayToSolve.orders());
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        queue(SECOND, 0x0193a4b27c1d8300L, NOW.minusSeconds(5));
        List<String> seenInTheStep = new ArrayList<>();
        optimizer.runDuringEachCall(() -> seenInTheStep.add(MDC.get(Problems.TRACE_ID)));
        SolveLaneWorkers workers = workers();

        workers.runNextJob(Lane.DAILY);
        workers.runNextJob(Lane.DAILY);

        assertThat(seenInTheStep).hasSize(2).doesNotHaveDuplicates();
        assertThat(appended.records())
                .extracting(record -> record.traceId().value())
                .containsExactly(
                        seenInTheStep.get(0),
                        seenInTheStep.get(0),
                        seenInTheStep.get(0),
                        seenInTheStep.get(1),
                        seenInTheStep.get(1),
                        seenInTheStep.get(1));
        assertThat(MDC.get(Problems.TRACE_ID)).isNull();
    }

    @Test
    void GivenRunningWorkers_WhenTheyAreDestroyed_ThenEachLoopEnds() throws InterruptedException {
        CountDownLatch idle = new CountDownLatch(1);
        List<Thread> pausedOn = new ArrayList<>();
        SolveLaneWorkers workers = new SolveLaneWorkers(runSolveJob(), duration -> {
            pausedOn.add(Thread.currentThread());
            idle.countDown();
            new CountDownLatch(1).await();
        });
        workers.run(new DefaultApplicationArguments());
        assertThat(idle.await(10, TimeUnit.SECONDS)).isTrue();

        workers.destroy();

        assertThat(pausedOn).singleElement().satisfies(thread -> {
            assertThat(thread.isVirtual()).isTrue();
            assertThat(thread.getName()).isEqualTo("solve-worker-daily");
            assertThat(thread.isAlive()).isFalse();
        });
    }

    @Test
    void GivenNoProperty_WhenTheContextStarts_ThenTheWorkersExist() {
        new ApplicationContextRunner()
                .withBean(RunSolveJob.class, this::runSolveJob)
                .withUserConfiguration(SolveLaneWorkers.class)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ApplicationRunner.class));
    }

    @Test
    void GivenThePropertyOff_WhenTheContextStarts_ThenNoWorkerExists() {
        new ApplicationContextRunner()
                .withBean(RunSolveJob.class, this::runSolveJob)
                .withUserConfiguration(SolveLaneWorkers.class)
                .withPropertyValues(SolveLaneWorkers.ENABLED + "=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(SolveLaneWorkers.class));
    }

    @Test
    void GivenTheOptimizerRefuses_WhenTheWorkerRuns_ThenItLogsTheJobAndTheOptimizersCode() {
        orders = new FixedOrdersForDate(DayToSolve.orders());
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        optimizer.refuseEveryRequest();

        Duration wait = workers().runNextJob(Lane.DAILY);

        assertThat(wait).isZero();
        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry(SolveLaneWorkers.JOB, FIRST.value())
                    .containsEntry(SolveLaneWorkers.CODE, "INVALID_REQUEST")
                    .containsEntry(SolveLaneWorkers.EXCEPTION, "OptimizerRefusedRequest");
            assertThat(line.getThrowableProxy()).isNotNull();
        });
        assertThat(jobs.find(FIRST).orElseThrow().phase())
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason()).isEqualTo(SolveFailureReason.REQUEST_REFUSED));
    }

    @Test
    void GivenAnErrorThatLeavesTheStep_WhenTheWorkerRuns_ThenItsStopIsLoggedWithTheLaneAndNoMessage()
            throws InterruptedException {
        orders = new FixedOrdersForDate(DayToSolve.orders());
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        CountDownLatch thrown = new CountDownLatch(1);
        optimizer.runDuringEachCall(() -> {
            thrown.countDown();
            throw new StackOverflowError(PERSONAL);
        });
        SolveLaneWorkers workers = workers();
        workers.run(new DefaultApplicationArguments());
        assertThat(thrown.await(10, TimeUnit.SECONDS)).isTrue();

        // The error ended the worker's thread, which destroy joins.
        workers.destroy();

        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(line.getFormattedMessage()).isEqualTo("A solve lane's worker stopped");
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry(SolveLaneWorkers.LANE, "DAILY")
                    .containsEntry(SolveLaneWorkers.EXCEPTION, "StackOverflowError");
            assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains("Herzl"));
            assertThat(line.getThrowableProxy()).isNotNull();
        });
    }

    @Test
    void GivenAStepTheShutdownCutsShort_WhenTheWorkersAreDestroyed_ThenItsJobFailsAsInterruptedAtWarn()
            throws InterruptedException {
        orders = new FixedOrdersForDate(DayToSolve.orders());
        queue(FIRST, 0x0193a4b27c1d8200L, NOW.minusSeconds(10));
        CountDownLatch solving = new CountDownLatch(1);
        optimizer.runDuringEachCall(() -> {
            solving.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException stopping) {
                // An HTTP client's call that the interrupt cuts short fails as this one does.
                Thread.currentThread().interrupt();
                throw new IllegalStateException("the optimizer's call was interrupted", stopping);
            }
        });
        SolveLaneWorkers workers = workers();
        workers.run(new DefaultApplicationArguments());
        assertThat(solving.await(10, TimeUnit.SECONDS)).isTrue();

        workers.destroy();

        assertThat(logs.at(Level.ERROR)).isEmpty();
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line ->
                        assertThat(CapturedLogs.keyValues(line)).containsEntry(SolveLaneWorkers.JOB, FIRST.value()));
        assertThat(jobs.find(FIRST).orElseThrow().phase())
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason()).isEqualTo(SolveFailureReason.INTERRUPTED));
    }

    /** Live Operations' facts, which a daily solve never asks for. */
    private static final class NoExecutionFacts implements ExecutionFacts {

        @Override
        public StartedRoutesFact getStartedAmong(List<RouteId> routes, List<StopId> stops) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }

        @Override
        public List<StopId> listStopsReportedSince(List<StopId> stops, Instant since) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }

        @Override
        public LiveStateFact getLiveState(List<RouteId> routes, List<StopId> stops, Instant now) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }
    }

    /** The proposals, which only a re-optimization adds. */
    private static final class NoProposals implements ProposalRepository {

        @Override
        public Optional<ReoptimizationProposal> find(ProposalId id) {
            throw new AssertionError("a daily solve reads no proposal");
        }

        @Override
        public void add(ReoptimizationProposal proposal) {
            throw new AssertionError("a daily solve adds no proposal");
        }

        @Override
        public void save(ReoptimizationProposal proposal) {
            throw new AssertionError("a daily solve saves no proposal");
        }
    }

    /** Customers &amp; Orders' facts that fail their first read, quoting an address, then answer. */
    private static final class BrokenOnce implements OrdersForDate {

        private boolean broken = true;

        @Override
        public List<OrderFact> listUncancelledOn(DeliveryDate date) {
            if (broken) {
                broken = false;
                throw new IllegalStateException(PERSONAL);
            }
            return DayToSolve.orders();
        }

        @Override
        public OrderChanges changesSince(DeliveryDate date, Instant since) {
            throw new UnsupportedOperationException("no test reads the orders' changes");
        }
    }
}
