package com.dispatchflow.planning.application.service.plan.reaction;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.plan.EndedJobs;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanDescription;
import com.dispatchflow.planning.domain.plan.PlanDescription.RouteDescription;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Returning a plan whose daily solve failed to draft or ready (BR-57, BR-59, FR-65, FR-225), against
 * in-memory fakes of Planning's ports and the real audit log over an in-memory store. A delivery
 * the plan doesn't wait for changes nothing at all: no version, no audit record and no live update
 * (BR-76, ADR-053, ADR-064).
 */
class RecordSolveFailureTest {

    /** The date of {@code aPlan()}'s plans. */
    private static final LocalDate PLANS_DATE = LocalDate.of(2027, 6, 15);

    private static final Instant JOB_ENDED = Instant.parse("2027-06-15T04:01:00Z");
    private static final Instant NOW = Instant.parse("2027-06-15T04:01:01.123456Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final CallContext CALL = CallContext.serverStep("recordSolveFailure", TRACE_ID);

    /** The validator rejected the solution (BR-57). What the plan does is the same for every reason. */
    private static final SolveFailure REJECTED =
            SolveFailure.rejected(List.of(Violation.onOrder(RuleCode.ORDER_ONCE, O1)));

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final RecordedLiveUpdates liveUpdates = new RecordedLiveUpdates();
    private final RecordSolveFailure recordSolveFailure = new RecordSolveFailure(
            liveUpdates,
            new RecordSolveFailureChange(plans, new FixedClock(NOW, PLANS_DATE), new AuditLogService(appended)));

    @Test
    void GivenANeverSolvedPlan_WhenItsSolveFails_ThenItIsDraftWithNoRoutes() {
        Plan plan = keepInRepository(aPlan().solving());
        Version solving = plan.version();

        recordSolveFailure.on(saveFailedJob(plan), CALL);

        assertThat(plan.status()).isEqualTo(new Plan.Status.Draft());
        assertThat(PlanDescription.of(plan).routes()).isEmpty();
        assertThat(plan.version()).isEqualTo(solving.next());
    }

    @Test
    void GivenASolvedPlan_WhenItsNextSolveFails_ThenItIsReadyWithItsRoutes() {
        Plan plan = keepInRepository(aPlan().solvingAgain());
        List<RouteDescription> routes = PlanDescription.of(plan).routes();

        recordSolveFailure.on(saveFailedJob(plan), CALL);

        assertThat(plan.status()).isEqualTo(new Plan.Status.Ready());
        assertThat(PlanDescription.of(plan).routes()).isNotEmpty().isEqualTo(routes);
    }

    @Test
    void GivenASolvingPlan_WhenItsSolveFails_ThenOneRecordOfTheServerStepNamesThePlanAndTheJob() {
        Plan plan = keepInRepository(aPlan().solving());
        JobId job = EndedJobs.jobOf(plan);

        recordSolveFailure.on(saveFailedJob(plan), CALL);

        AuditRecord record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).containsExactly(NamedRecord.of(plan.id()), NamedRecord.of(job));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.operation().value()).isEqualTo("recordSolveFailure");
        assertThat(record.traceId().value()).isEqualTo(TRACE_ID);
        assertThat(record.user()).isEmpty();
    }

    @Test
    void GivenASolvingPlan_WhenItsSolveFails_ThenTheOpenScreensAreToldOnce() {
        Plan plan = keepInRepository(aPlan().solving());

        recordSolveFailure.on(saveFailedJob(plan), CALL);

        assertThat(liveUpdates.sent()).containsExactly(new PlanChanged(plan.id()));
    }

    /** A late repeat of the first solve's failure, while the plan already solves again. */
    @Test
    void GivenAPlanWaitingForAnotherJob_WhenAFailureArrives_ThenNothingChanges() {
        SolveFailed late = saveFailedJob(aPlan().solving());
        Plan plan = keepInRepository(aPlan().solvingAgain());

        assertNothingChanges(plan, late);
    }

    @Test
    void GivenTheSameFailureTwice_WhenRecorded_ThenTheSecondChangesNothing() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveFailed event = saveFailedJob(plan);
        recordSolveFailure.on(event, CALL);
        Version onceVersion = plan.version();

        recordSolveFailure.on(event, CALL);

        assertThat(plan.status()).isEqualTo(new Plan.Status.Draft());
        assertThat(plan.version()).isEqualTo(onceVersion);
        assertThat(appended.records()).hasSize(1);
        assertThat(liveUpdates.sent()).hasSize(1);
    }

    /** The same event but for its lane, so the lane alone decides (BR-26). */
    @Test
    void GivenAReoptimizationsFailure_WhenRecorded_ThenNoPlanChanges() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveFailed daily = saveFailedJob(plan);

        assertNothingChanges(
                plan,
                new SolveFailed(
                        daily.eventId(),
                        daily.occurredAt(),
                        daily.job(),
                        daily.plan(),
                        Lane.REOPTIMIZATION,
                        daily.reason()));
    }

    /** The midnight job fails a date's jobs just before it abandons the plan (BR-128, ADR-053). */
    @Test
    void GivenAPlanAbandonedWhileItsJobRan_WhenTheFailureArrives_ThenNothingChanges() {
        Plan plan = keepInRepository(aPlan().solving());
        SolveFailed late = saveFailedJob(plan);
        plan.abandon(PLANS_DATE.plusDays(1));
        plans.save(plan);

        assertNothingChanges(plan, late);
    }

    @Test
    void GivenNoPlanWithTheEventsId_WhenAFailureArrives_ThenNotFoundNamesThePlan() {
        SolveFailed event = saveFailedJob(aPlan().solving());

        assertThatThrownBy(() -> recordSolveFailure.on(event, CALL)).isInstanceOfSatisfying(NotFound.class, missing -> {
            assertThat(missing.kind()).isEqualTo("Plan");
            assertThat(missing.id()).isEqualTo(event.plan().value());
        });
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    private Plan keepInRepository(Plan plan) {
        plans.addSaved(plan);
        return plan;
    }

    /** Fails the job the plan waits for as rejected, and stores it, as the worker does. */
    private SolveFailed saveFailedJob(Plan solving) {
        jobs.add(EndedJobs.failedFor(solving, REJECTED, JOB_ENDED));
        return (SolveFailed) jobs.published().getLast();
    }

    private void assertNothingChanges(Plan plan, SolveFailed event) {
        PlanDescription before = PlanDescription.of(plan);
        Version version = plan.version();

        recordSolveFailure.on(event, CALL);

        assertThat(PlanDescription.of(plan)).isEqualTo(before);
        assertThat(plan.version()).isEqualTo(version);
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }
}
