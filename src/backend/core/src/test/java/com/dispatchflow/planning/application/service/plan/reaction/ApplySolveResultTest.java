package com.dispatchflow.planning.application.service.plan.reaction;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routeId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates.PlanChanged;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.domain.PlanningError.RouteLocked;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.drop.ExclusionCause;
import com.dispatchflow.planning.domain.plan.EndedJobs;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanDescription;
import com.dispatchflow.planning.domain.plan.PlanDescription.RouteDescription;
import com.dispatchflow.planning.domain.plan.PlanDescription.StopDescription;
import com.dispatchflow.planning.domain.plan.RouteLock;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Applying a succeeded daily solve to its plan (BR-15, BR-59, FR-18, FR-197, DL §6.2), against
 * in-memory fakes of Planning's ports and the real audit log over an in-memory store. A delivery
 * the plan doesn't wait for changes nothing at all: no version, no audit record and no live update,
 * so a repeat never makes a dispatcher's version stale (BR-76, ADR-064, ADR-101).
 */
class ApplySolveResultTest {

    /** The date of {@code aPlan()}'s plans. */
    private static final LocalDate PLANS_DATE = LocalDate.of(2027, 6, 15);

    private static final Instant JOB_ENDED = Instant.parse("2027-06-15T04:01:00Z");
    private static final Instant NOW = Instant.parse("2027-06-15T04:01:01.123456Z");
    private static final long ID_PREFIX = 0x0193a4b27c1d7e00L;
    private static final long ANOTHER_PLANS_PREFIX = 0x0193a4b27c1d7f00L;
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final CallContext CALL = CallContext.serverStep("applySolveResult", TRACE_ID);

    private static final DroppedOrder DROPPED =
            new DroppedOrder(OrderId.of(uuid(304)), Attempt.FIRST, new DropReason.Displaced());
    private static final ExcludedVehicle EXCLUDED = new ExcludedVehicle(V3, ExclusionCause.NO_DRIVER);
    private static final ValidatedSolution SOLUTION = ValidatedSolution.of(ValidationReport.of(
            List.of(),
            List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)),
            List.of(DROPPED),
            List.of(EXCLUDED)));

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final RecordedLiveUpdates liveUpdates = new RecordedLiveUpdates();
    private final ApplySolveResult applySolveResult = new ApplySolveResult(
            liveUpdates,
            new ApplySolveResultChange(
                    plans,
                    jobs,
                    new SequentialIds(ID_PREFIX),
                    new FixedClock(NOW, PLANS_DATE),
                    new AuditLogService(appended)));

    @Test
    void GivenASolvingPlanAndItsSucceededJob_WhenApplied_ThenThePlanIsReadyWithTheJobsRoutes() {
        Plan plan = keepInRepository(aPlan().solving());
        Version solving = plan.version();

        applySolveResult.on(saveSucceededJob(plan, SOLUTION), CALL);

        assertThat(plan.status()).isEqualTo(new Plan.Status.Ready());
        assertThat(plan.version()).isEqualTo(solving.next());
        PlanDescription applied = PlanDescription.of(plan);
        assertThat(applied.applied().orElseThrow().appliedAt()).isEqualTo(NOW);
        assertThat(applied.routes())
                .extracting(RouteDescription::vehicle, RouteDescription::driver, ApplySolveResultTest::ordersOn)
                .containsExactly(tuple(V1, D1, List.of(O1, O2)), tuple(V2, D2, List.of(O3)));
        assertThat(applied.dropped()).containsExactly(DROPPED);
        assertThat(applied.excluded()).containsExactly(EXCLUDED);
    }

    @Test
    void GivenASolvingPlanAndItsSucceededJob_WhenApplied_ThenOneRecordOfTheServerStepNamesThePlanAndTheJob() {
        Plan plan = keepInRepository(aPlan().solving());
        JobId job = EndedJobs.jobOf(plan);

        applySolveResult.on(saveSucceededJob(plan, SOLUTION), CALL);

        AuditRecord record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).containsExactly(NamedRecord.of(plan.id()), NamedRecord.of(job));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.operation().value()).isEqualTo("applySolveResult");
        assertThat(record.traceId().value()).isEqualTo(TRACE_ID);
        assertThat(record.user()).isEmpty();
    }

    @Test
    void GivenASolvingPlanAndItsSucceededJob_WhenApplied_ThenTheOpenScreensAreToldOnce() {
        Plan plan = keepInRepository(aPlan().solving());

        applySolveResult.on(saveSucceededJob(plan, SOLUTION), CALL);

        assertThat(liveUpdates.sent()).containsExactly(new PlanChanged(plan.id()));
    }

    /** A late repeat of the first solve's success, while the plan already solves again. */
    @Test
    void GivenAPlanWaitingForAnotherJob_WhenApplied_ThenNothingChanges() {
        Plan firstSolve = aPlan().solving();
        SolveSucceeded late = saveSucceededJob(firstSolve, SOLUTION);
        Plan plan = keepInRepository(aPlan().solvingAgain());

        assertNothingChanges(plan, late);
    }

    @Test
    void GivenTheSameEventTwice_WhenApplied_ThenTheSecondChangesNothing() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveSucceeded event = saveSucceededJob(plan, SOLUTION);
        applySolveResult.on(event, CALL);
        PlanDescription once = PlanDescription.of(plan);
        Version onceVersion = plan.version();

        applySolveResult.on(event, CALL);

        assertThat(PlanDescription.of(plan)).isEqualTo(once);
        assertThat(plan.version()).isEqualTo(onceVersion);
        assertThat(appended.records()).hasSize(1);
        assertThat(liveUpdates.sent()).hasSize(1);
    }

    /** The same event but for its lane, so the lane alone decides. */
    @Test
    void GivenAReoptimizationEvent_WhenApplied_ThenNoPlanChanges() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveSucceeded daily = saveSucceededJob(plan, SOLUTION);

        assertNothingChanges(
                plan,
                new SolveSucceeded(
                        daily.eventId(), daily.occurredAt(), daily.job(), daily.plan(), Lane.REOPTIMIZATION));
    }

    @Test
    void GivenAPlanAbandonedWhileItsJobRan_WhenApplied_ThenNothingChanges() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveSucceeded late = saveSucceededJob(plan, SOLUTION);
        plan.abandon(PLANS_DATE.plusDays(1));
        plans.save(plan);

        assertNothingChanges(plan, late);
    }

    /** A check upstream was skipped, so it fails for the event registry to retry and alert (DL §12). */
    @Test
    void GivenAResultThatBreaksALock_WhenApplied_ThenRouteLocked() {
        Plan plan = aPlan().ready();
        RouteId locked = routeId(plan, V1);
        plan.lockRoute(locked, RouteLock.WHOLE_ROUTE, PLANS_DATE);
        saveInMemory(plan);
        plan.requestSolve(
                JobId.of(uuid(12)),
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                Seed.of(9),
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                PLANS_DATE,
                JOB_ENDED);
        keepInRepository(saveInMemory(plan));
        SolveSucceeded event = saveSucceededJob(
                plan,
                ValidatedSolution.of(ValidationReport.of(
                        List.of(),
                        List.of(solvedRoute(V1, D1, O2, O1), solvedRoute(V2, D2, O3)),
                        List.of(),
                        List.of())));

        assertRefused(() -> applySolveResult.on(event, CALL), new RouteLocked(locked));

        assertThat(plan.isWaitingFor(event.job())).isTrue();
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    @Test
    void GivenNoPlanWithTheEventsId_WhenApplied_ThenNotFoundNamesThePlan() {
        SolveSucceeded event = saveSucceededJob(aPlan().solving(), SOLUTION);

        assertNotFound(event, "Plan", event.plan().value());
    }

    @Test
    void GivenNoJobWithTheEventsId_WhenApplied_ThenNotFoundNamesTheJob() {
        Plan plan = keepInRepository(aPlan().solving());

        assertNotFound(successOf(plan), "SolveJob", EndedJobs.jobOf(plan).value());
    }

    /** A broken store: the plan would ignore the job, so saving would record a change nobody made. */
    @Test
    void GivenAJobStoredForAnotherPlan_WhenApplied_ThenItFailsAndNothingIsRecorded() {
        Plan plan = keepInRepository(aPlan().solving());
        Plan another = aPlan().keyed(ANOTHER_PLANS_PREFIX, plan.date()).solving();
        assertThat(EndedJobs.jobOf(another))
                .as("every fixture's plan waits for one job")
                .isEqualTo(EndedJobs.jobOf(plan));
        jobs.add(EndedJobs.succeededFor(another, SOLUTION, JOB_ENDED));

        assertBrokenStore(plan, "isn't of the plan that waits for it");
    }

    @Test
    void GivenASuccessWhoseJobKeepsNoResult_WhenApplied_ThenItFailsAndNothingIsRecorded() {
        Plan plan = keepInRepository(aPlan().solving());
        jobs.add(EndedJobs.failedFor(plan, SolveFailure.of(SolveFailureReason.SOLVER_FAILED), JOB_ENDED));

        assertBrokenStore(plan, "keeps no result");
    }

    private void assertBrokenStore(Plan plan, String broken) {
        Version version = plan.version();

        assertThatThrownBy(() -> applySolveResult.on(successOf(plan), CALL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContainingAll(EndedJobs.jobOf(plan).value().toString(), broken);

        assertThat(plan.version()).isEqualTo(version);
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    /** The success of the job a plan waits for, whatever the store holds for that job. */
    private static SolveSucceeded successOf(Plan solving) {
        JobId job = EndedJobs.jobOf(solving);
        return new SolveSucceeded(
                new EventId("SolveSucceeded", job.value(), Version.of(3), 0), JOB_ENDED, job, solving.id(), Lane.DAILY);
    }

    private Plan keepInRepository(Plan plan) {
        plans.addSaved(plan);
        return plan;
    }

    /** Ends the job the plan waits for with a solution, and stores it, as the worker does. */
    private SolveSucceeded saveSucceededJob(Plan solving, ValidatedSolution solution) {
        jobs.add(EndedJobs.succeededFor(solving, solution, JOB_ENDED));
        return (SolveSucceeded) jobs.published().getLast();
    }

    private void assertNothingChanges(Plan plan, SolveSucceeded event) {
        PlanDescription before = PlanDescription.of(plan);
        Version version = plan.version();

        applySolveResult.on(event, CALL);

        assertThat(PlanDescription.of(plan)).isEqualTo(before);
        assertThat(plan.version()).isEqualTo(version);
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    private void assertNotFound(SolveSucceeded event, String kind, UUID id) {
        assertThatThrownBy(() -> applySolveResult.on(event, CALL)).isInstanceOfSatisfying(NotFound.class, missing -> {
            assertThat(missing.kind()).isEqualTo(kind);
            assertThat(missing.id()).isEqualTo(id);
        });
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    private static List<OrderId> ordersOn(RouteDescription route) {
        return route.stops().stream().map(StopDescription::order).toList();
    }
}
