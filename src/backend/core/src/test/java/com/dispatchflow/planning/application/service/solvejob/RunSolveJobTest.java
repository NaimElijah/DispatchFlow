package com.dispatchflow.planning.application.service.solvejob;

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
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routeId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.someStats;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.planning.application.port.out.FixedSolveConfiguration;
import com.dispatchflow.planning.application.port.out.InMemoryStoredMatrices;
import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates.JobChanged;
import com.dispatchflow.planning.application.port.out.RecordedTravelTimes;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.proposal.ProposalRepository;
import com.dispatchflow.planning.application.port.out.settings.InMemoryPlanningSettingsRepository;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.ScriptedRouteOptimizer;
import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.SolveRequestAssemblerChange;
import com.dispatchflow.planning.application.spi.ExecutionFacts;
import com.dispatchflow.planning.application.spi.LiveStateFact;
import com.dispatchflow.planning.application.spi.StartedRoutesFact;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.ReoptimizationProposal;
import com.dispatchflow.planning.domain.plan.RouteLock;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveResult;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link RunSolveJob#runNext} on the daily lane, against fakes of every port: it claims the lane's
 * oldest queued job, builds its request, starts the search, asks the optimizer outside any
 * transaction and ends the job, each phase change its own transaction with its audit record and the
 * open screens told after it (FR-16, FR-65, FR-142, FR-238, BR-75, NFR-11, DL §9.2, DL §11,
 * ADR-129, ADR-187). One test asks for the re-optimization lane, which claims nothing yet.
 */
class RunSolveJobTest {

    private static final Instant NOW = Instant.parse("2027-06-15T04:00:00.123456Z");
    private static final JobId JOB = JobId.of(uuid(6_001));
    private static final long ID_PREFIX = 0x0193a4b27c1d8000L;
    private static final CallContext CALL = CallContext.serverStep("runSolveJob", TestActors.TRACE_ID);
    private static final ValidatedSolution SOLUTION = ValidatedSolution.of(ValidationReport.of(
            List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)), List.of(), List.of()));

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final InMemoryStoredMatrices storedMatrices = new InMemoryStoredMatrices();
    private final RecordedTravelTimes travelTimes = new RecordedTravelTimes();
    private final RecordedLiveUpdates liveUpdates = new RecordedLiveUpdates();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final ScriptedRouteOptimizer optimizer =
            new ScriptedRouteOptimizer(new DailyAnswer.Solved(SOLUTION, anObjective(), someStats()));
    private OrdersForDate orders = new FixedOrdersForDate(DayToSolve.orders());
    private final MovableClock clock = new MovableClock(NOW);
    private Runnable beforeEachStore = () -> {};

    private RunSolveJob runSolveJob() {
        AuditLogService auditLog = new AuditLogService(appended);
        SolveRequestAssembler assembler = new SolveRequestAssembler(
                travelTimes,
                new SolveRequestAssemblerChange(
                        plans,
                        jobs,
                        new InMemoryPlanningSettingsRepository(),
                        new FixedSolveConfiguration(FixedSolveConfiguration.DEFAULTS),
                        storedMatrices,
                        new FixedFleetFacts(DayToSolve.register(), DayToSolve.roster()),
                        orders,
                        point -> {
                            throw new AssertionError("a daily solve asks no service-area check");
                        },
                        new NoExecutionFacts()));
        RunSolveJobChange change = new RunSolveJobChange(
                jobs,
                plans,
                new NoProposals(),
                new WatchedStoredMatrices(storedMatrices, () -> beforeEachStore.run()),
                clock,
                new SequentialIds(ID_PREFIX),
                auditLog);
        return new RunSolveJob(assembler, optimizer, liveUpdates, change);
    }

    /** A draft plan of the date with its solve requested, so its job waits in the daily lane. */
    private Plan queueJobOfNewPlan() {
        return queueJobOf(aPlan().draft());
    }

    private Plan queueJobOf(Plan plan) {
        SolveJob job = plan.requestSolve(
                JOB,
                SolverName.OR_TOOLS,
                SolveLimit.daily(Duration.ofSeconds(30)),
                Seed.of(4_242),
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                TODAY,
                NOW.minusSeconds(5));
        plans.addSaved(plan);
        jobs.add(job);
        return plan;
    }

    private SolveJob job() {
        return jobs.find(JOB).orElseThrow();
    }

    private SolveJob.Phase.Failed failedPhase() {
        assertThat(job().phase()).isInstanceOf(SolveJob.Phase.Failed.class);
        return (SolveJob.Phase.Failed) job().phase();
    }

    private List<JobChanged> jobChangesSentFor(Plan plan) {
        return liveUpdates.sent().stream()
                .map(JobChanged.class::cast)
                .peek(sent -> assertThat(sent).isEqualTo(new JobChanged(JOB, plan.id())))
                .toList();
    }

    // ---- the lane's queue

    @Test
    void GivenAQueuedJob_WhenRunNext_ThenItSucceedsWithTheValidatedRoutes() {
        Plan plan = queueJobOfNewPlan();

        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isTrue();
        assertThat(job().phase()).isEqualTo(new SolveJob.Phase.Succeeded(NOW, NOW, NOW));
        SolveResult result = job().result().orElseThrow();
        assertThat(result.routes()).isEqualTo(SOLUTION.routes());
        assertThat(result.objective()).isEqualTo(anObjective());
        assertThat(result.stats()).isEqualTo(someStats());
        assertThat(jobs.published())
                .filteredOn(SolveSucceeded.class::isInstance)
                .hasSize(1);
        assertThat(optimizer.asked()).singleElement().satisfies(request -> {
            assertThat(request.job()).isEqualTo(JOB);
            assertThat(request.facts().date()).isEqualTo(plan.date());
        });
        assertThat(storedMatrices.stored())
                .containsExactly(new InMemoryStoredMatrices.Stored(
                        plan.id(), JOB, optimizer.asked().getFirst().facts().matrix()));
        assertThat(jobChangesSentFor(plan)).hasSize(3);
        assertThat(appended.records())
                .hasSize(3)
                .allSatisfy(record -> assertThat(record.operation().value()).isEqualTo("runSolveJob"));
    }

    @Test
    void GivenNoQueuedJob_WhenRunNext_ThenItReturnsFalse() {
        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isFalse();
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    /**
     * Which job runs first is the repository's to choose, which {@code SolveJobPersistenceIT} pins;
     * this pins that each call runs one job alone.
     */
    @Test
    void GivenTwoQueuedJobs_WhenRunNextTwice_ThenEachCallRunsOneJob() {
        Plan older = aPlan().draft();
        queueJobOf(older);
        Plan newer = aPlan().keyed(0x0193a4b27c1d9000L, DayToSolve.DATE).draft();
        JobId second = JobId.of(uuid(6_002));
        SolveJob later = newer.requestSolve(
                second,
                SolverName.OR_TOOLS,
                SolveLimit.daily(Duration.ofSeconds(30)),
                Seed.of(1),
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                TODAY,
                NOW);
        plans.addSaved(newer);
        jobs.add(later);
        RunSolveJob runSolveJob = runSolveJob();

        runSolveJob.runNext(Lane.DAILY, CALL);

        assertThat(job().phase()).isInstanceOf(SolveJob.Phase.Succeeded.class);
        assertThat(jobs.find(second).orElseThrow().phase()).isInstanceOf(SolveJob.Phase.Queued.class);
        runSolveJob.runNext(Lane.DAILY, CALL);
        assertThat(jobs.find(second).orElseThrow().phase()).isInstanceOf(SolveJob.Phase.Succeeded.class);
    }

    @Test
    void GivenTheReoptimizationLane_WhenRunNext_ThenNoJobIsClaimedBecauseItIsNotBuiltYet() {
        queueJobOfNewPlan();

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.REOPTIMIZATION, CALL))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("To Be Implemented.");

        assertThat(job().phase()).isInstanceOf(SolveJob.Phase.Queued.class);
    }

    // ---- failures with their reasons (FR-65)

    @Test
    void GivenADateWithNoOrders_WhenRunNext_ThenTheJobFailsAsNoOrders() {
        Plan plan = queueJobOfNewPlan();
        orders = new FixedOrdersForDate(List.of());

        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isTrue();
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.NO_ORDERS));
        assertThat(failedPhase().stats()).isEmpty();
        assertThat(travelTimes.asked()).isEmpty();
        assertThat(optimizer.asked()).isEmpty();
        assertThat(jobs.published()).filteredOn(SolveFailed.class::isInstance).hasSize(1);
        assertThat(jobChangesSentFor(plan)).hasSize(2);
    }

    @Test
    void GivenTheRoadNetworkIsDown_WhenRunNext_ThenRoadNetworkUnavailable() {
        queueJobOfNewPlan();
        travelTimes.goDown();

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.ROAD_NETWORK_UNAVAILABLE));
        assertThat(optimizer.asked()).isEmpty();
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenTheOptimizerRefuses_WhenRunNext_ThenRequestRefused() {
        queueJobOfNewPlan();
        optimizer.refuseEveryRequest();

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isInstanceOf(OptimizerRefusedRequest.class);
                });

        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.REQUEST_REFUSED));
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenAFailedAnswerWithStats_WhenRunNext_ThenTheJobKeepsItsStats() {
        queueJobOfNewPlan();
        SolveFailure noSolution = SolveFailure.of(SolveFailureReason.NO_SOLUTION_WITHIN_BUDGET);
        optimizer.changeAnswerTo(new DailyAnswer.Failed(noSolution, Optional.of(someStats())));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure()).isEqualTo(noSolution);
        assertThat(failedPhase().stats()).contains(someStats());
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenAnOptimizerThatCouldNotBeReached_WhenRunNext_ThenOptimizerUnavailableWithNoStats() {
        queueJobOfNewPlan();
        SolveFailure unreachable = SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE);
        optimizer.changeAnswerTo(new DailyAnswer.Failed(unreachable, Optional.empty()));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure()).isEqualTo(unreachable);
        assertThat(failedPhase().stats()).isEmpty();
    }

    // ---- a result no plan could hold (ADR-112, FR-238)

    @Test
    void GivenAnOrderTwice_WhenRunNext_ThenValidatorRejected() {
        queueJobOfNewPlan();
        ValidatedSolution twice = ValidatedSolution.of(ValidationReport.of(
                List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O1)), List.of(), List.of()));
        optimizer.changeAnswerTo(new DailyAnswer.Solved(twice, anObjective(), someStats()));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure())
                .isEqualTo(SolveFailure.rejected(List.of(Violation.onOrder(RuleCode.ORDER_ONCE, O1))));
        assertThat(failedPhase().stats()).contains(someStats());
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenADriverTwice_WhenRunNext_ThenValidatorRejected() {
        queueJobOfNewPlan();
        ValidatedSolution twice = ValidatedSolution.of(ValidationReport.of(
                List.of(), List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D1, O2)), List.of(), List.of()));
        optimizer.changeAnswerTo(new DailyAnswer.Solved(twice, anObjective(), someStats()));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure())
                .isEqualTo(SolveFailure.rejected(List.of(Violation.onDriver(RuleCode.ONE_ROUTE_EACH, D1))));
    }

    @Test
    void GivenAVehicleTwice_WhenRunNext_ThenValidatorRejected() {
        queueJobOfNewPlan();
        ValidatedSolution twice = ValidatedSolution.of(ValidationReport.of(
                List.of(), List.of(solvedRoute(V1, D1, O1), solvedRoute(V1, D2, O2)), List.of(), List.of()));
        optimizer.changeAnswerTo(new DailyAnswer.Solved(twice, anObjective(), someStats()));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure())
                .isEqualTo(SolveFailure.rejected(List.of(Violation.onVehicle(RuleCode.ONE_ROUTE_EACH, V1))));
    }

    @Test
    void GivenABrokenLock_WhenRunNext_ThenLockNotHonoured() {
        Plan ready = aPlan().ready();
        RouteId v1 = routeId(ready, V1);
        ready.lockRoute(v1, RouteLock.WHOLE_ROUTE, TODAY);
        queueJobOf(ready);
        ValidatedSolution moved = ValidatedSolution.of(ValidationReport.of(
                List.of(), List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2, O2, O3)), List.of(), List.of()));
        optimizer.changeAnswerTo(new DailyAnswer.Solved(moved, anObjective(), someStats()));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(failedPhase().failure().reason()).isEqualTo(SolveFailureReason.LOCK_NOT_HONOURED);
        assertThat(failedPhase().failure().violations()).containsExactly(Violation.onRoute(RuleCode.LOCKS, v1));
        assertThat(failedPhase().stats()).contains(someStats());
    }

    // ---- the order of the writes and the times they keep (ADR-128, BR-75)

    @Test
    void GivenASolvedAnswer_WhenTheJobEnds_ThenTheJobIsSavedBeforeItsMatrixIsStored() {
        queueJobOfNewPlan();
        List<Boolean> savedFirst = new ArrayList<>();
        // The fake keeps the instance it was given, so its phase moved already: its save's event
        // shows whether it was saved.
        beforeEachStore = () -> savedFirst.add(jobs.published().stream().anyMatch(SolveSucceeded.class::isInstance));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(savedFirst).containsExactly(true);
    }

    @Test
    void GivenAMatrixAndASearchThatTakeTime_WhenRunNext_ThenTheSearchStartsOnceTheMatrixIsBuilt() {
        queueJobOfNewPlan();
        travelTimes.runDuringEachCall(() -> clock.moveOn(Duration.ofSeconds(5)));
        optimizer.runDuringEachCall(() -> clock.moveOn(Duration.ofSeconds(30)));

        runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(job().phase()).isEqualTo(new SolveJob.Phase.Succeeded(NOW, NOW.plusSeconds(5), NOW.plusSeconds(35)));
    }

    // ---- a job ended meanwhile (DL §11)

    @Test
    void GivenTheWatchdogEndedTheJobWhileItsMatrixWasBuilt_WhenRunNext_ThenTheOptimizerIsNotAsked() {
        Plan plan = queueJobOfNewPlan();
        travelTimes.runDuringEachCall(() -> {
            SolveJob job = job();
            job.fail(SolveFailure.of(SolveFailureReason.MATRIX_TOO_LONG), NOW);
            jobs.save(job);
        });

        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isTrue();
        assertThat(optimizer.asked()).isEmpty();
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.MATRIX_TOO_LONG));
        assertThat(jobChangesSentFor(plan)).hasSize(1);
    }

    @Test
    void GivenAVersionRaceLostToAWriterThatLeftTheJobRunning_WhenRunNext_ThenItIsNotRetriedAndADefectFailsIt() {
        queueJobOfNewPlan();
        SolveJob theirs = aPlan().draft()
                .requestSolve(
                        JOB,
                        SolverName.OR_TOOLS,
                        SolveLimit.daily(Duration.ofSeconds(30)),
                        Seed.of(4_242),
                        LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                        TODAY,
                        NOW.minusSeconds(5));
        theirs.claim(NOW);
        theirs.startSearch(NOW);
        optimizer.runDuringEachCall(() -> jobs.loseTheNextSaveTo(theirs));

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isInstanceOf(StaleVersion.class);
                    assertThat(defect.getSuppressed()).isEmpty();
                });
        assertThat(optimizer.asked()).hasSize(1);
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.INTERRUPTED));
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenTheWatchdogEndedTheJob_WhenTheAnswerArrives_ThenItIsDropped() {
        Plan plan = queueJobOfNewPlan();
        optimizer.runDuringEachCall(() -> {
            SolveJob job = job();
            job.fail(SolveFailure.of(SolveFailureReason.OVERRAN), NOW);
            jobs.save(job);
        });

        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isTrue();
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.OVERRAN));
        assertThat(storedMatrices.stored()).isEmpty();
        assertThat(jobChangesSentFor(plan)).hasSize(2);
        assertThat(appended.records()).hasSize(2);
    }

    @Test
    void GivenTheWatchdogSavedTheJobFirst_WhenTheWorkerSaves_ThenItMovesOn() {
        Plan plan = queueJobOfNewPlan();
        SolveJob theirs = aPlan().draft()
                .requestSolve(
                        JOB,
                        SolverName.OR_TOOLS,
                        SolveLimit.daily(Duration.ofSeconds(30)),
                        Seed.of(4_242),
                        LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                        TODAY,
                        NOW.minusSeconds(5));
        theirs.fail(SolveFailure.of(SolveFailureReason.MATRIX_TOO_LONG), NOW);
        optimizer.runDuringEachCall(() -> jobs.loseTheNextSaveTo(theirs));

        boolean ran = runSolveJob().runNext(Lane.DAILY, CALL);

        assertThat(ran).isTrue();
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.MATRIX_TOO_LONG));
        assertThat(storedMatrices.stored()).isEmpty();
        assertThat(jobChangesSentFor(plan)).hasSize(2);
    }

    // ---- a defect (ADR-187 decision 5)

    @Test
    void GivenAnUnexpectedErrorAfterTheClaim_WhenRunNext_ThenTheJobFailsAsInterruptedAndADefectNamesIt() {
        Plan plan = queueJobOfNewPlan();
        orders = new UnbuiltOrders();

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isInstanceOf(UnsupportedOperationException.class);
                });

        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.INTERRUPTED));
        assertThat(jobChangesSentFor(plan)).hasSize(2);
        assertThat(optimizer.asked()).isEmpty();
    }

    @Test
    void GivenTheFailingWriteAlsoFails_WhenRunNext_ThenTheDefectCarriesBoth() {
        queueJobOfNewPlan();
        orders = new UnbuiltOrders();
        IllegalStateException databaseDown = new IllegalStateException("the test's database is down");
        jobs.breakTheSaveAfter(1, databaseDown);

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isInstanceOf(UnsupportedOperationException.class);
                    assertThat(defect.getSuppressed()).containsExactly(databaseDown);
                });
    }

    @Test
    void GivenTheScreensFailToHearOfTheClaim_WhenRunNext_ThenTheJobFailsAsInterruptedAndADefectNamesIt() {
        queueJobOfNewPlan();
        IllegalStateException streamBroken = new IllegalStateException("the test's event stream is broken");
        liveUpdates.failTheNextJobChange(streamBroken);

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isSameAs(streamBroken);
                });
        assertThat(failedPhase().failure()).isEqualTo(SolveFailure.of(SolveFailureReason.INTERRUPTED));
        assertThat(optimizer.asked()).isEmpty();
    }

    @Test
    void GivenTheOptimizerRefusesAndTheFailingWriteFails_WhenRunNext_ThenTheDefectKeepsTheRefusalAsItsCause() {
        queueJobOfNewPlan();
        optimizer.refuseEveryRequest();
        IllegalStateException databaseDown = new IllegalStateException("the test's database is down");
        // The claim and the search's start are saved; the write that fails the job breaks.
        jobs.breakTheSaveAfter(2, databaseDown);

        assertThatThrownBy(() -> runSolveJob().runNext(Lane.DAILY, CALL))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(JOB);
                    assertThat(defect.getCause()).isInstanceOf(OptimizerRefusedRequest.class);
                    assertThat(defect.getSuppressed()).containsExactly(databaseDown);
                });
    }

    /** A clock a test moves on, so each phase's time shows when it was reached. */
    private static final class MovableClock implements Clock {

        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void moveOn(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant now() {
            return now;
        }

        @Override
        public LocalDate today() {
            return TODAY;
        }
    }

    /** The matrices, with an action run before each store, for a test of what was written first. */
    private record WatchedStoredMatrices(StoredMatrices kept, Runnable beforeStore) implements StoredMatrices {

        @Override
        public void store(PlanId plan, JobId job, TravelMatrix matrix) {
            beforeStore.run();
            kept.store(plan, job, matrix);
        }

        @Override
        public Optional<TravelMatrix> of(PlanId plan) {
            return kept.of(plan);
        }

        @Override
        public Optional<TravelMatrix> findMatching(PlanId plan, List<GeoPoint> locations) {
            return kept.findMatching(plan, locations);
        }

        @Override
        public int eraseLocationsDatedBefore(DeliveryDate cutoff) {
            return kept.eraseLocationsDatedBefore(cutoff);
        }
    }

    /** Customers &amp; Orders' facts whose every read throws, for a defect after the claim. */
    private static final class UnbuiltOrders implements OrdersForDate {

        @Override
        public List<OrderFact> listUncancelledOn(DeliveryDate date) {
            throw new UnsupportedOperationException("To Be Implemented.");
        }

        @Override
        public OrderChanges changesSince(DeliveryDate date, Instant since) {
            throw new UnsupportedOperationException("To Be Implemented.");
        }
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
}
