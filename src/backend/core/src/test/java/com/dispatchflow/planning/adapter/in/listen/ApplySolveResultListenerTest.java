package com.dispatchflow.planning.adapter.in.listen;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.application.service.plan.reaction.ApplySolveResult;
import com.dispatchflow.planning.application.service.plan.reaction.ApplySolveResultChange;
import com.dispatchflow.planning.domain.plan.EndedJobs;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;

/**
 * {@link ApplySolveResultListener} over the real use case on fakes: it tries a lost race again at
 * once, four times in all, and lets every other failure fail the publication (DL §11, ADR-057), and
 * it gives the use case a server step under a trace ID (ADR-110, ADR-140).
 */
class ApplySolveResultListenerTest {

    /** The date of {@code aPlan()}'s plans. */
    private static final LocalDate PLANS_DATE = LocalDate.of(2027, 6, 15);

    private static final Instant NOW = Instant.parse("2027-06-15T04:01:00Z");
    private static final long ID_PREFIX = 0x0193a4b27c1d7e00L;
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final ValidatedSolution SOLUTION = ValidatedSolution.of(
            ValidationReport.of(List.of(), List.of(solvedRoute(V1, D1, O1)), List.of(), List.of()));

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(ListenerRetry.class);

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final RecordedLiveUpdates liveUpdates = new RecordedLiveUpdates();
    private final ApplySolveResultListener listener = new ApplySolveResultListener(new ApplySolveResult(
            liveUpdates,
            new ApplySolveResultChange(
                    plans,
                    jobs,
                    new SequentialIds(ID_PREFIX),
                    new FixedClock(NOW, PLANS_DATE),
                    new AuditLogService(appended))));

    @AfterEach
    void forgetWhatTheListenerLeftInTheMdc() {
        MDC.remove(Problems.TRACE_ID);
        MDC.remove(ListenerRetry.EVENT_ID_FIELD);
    }

    @Test
    void GivenTwoStaleVersions_WhenTheListenerRuns_ThenTheThirdTrySucceeds() {
        SolveSucceeded event = aSucceededSolve();
        plans.loseTheNextSavesTo(solvingCopies(2));

        listener.on(event);

        assertThat(statusOf(event.plan())).isEqualTo(new Plan.Status.Ready());
        assertThat(appended.records()).hasSize(1);
        assertThat(liveUpdates.sent()).hasSize(1);
        assertRetriedAs(2, 3);
    }

    @Test
    void GivenThreeStaleVersions_WhenTheListenerRuns_ThenTheFourthAndLastTrySucceeds() {
        SolveSucceeded event = aSucceededSolve();
        plans.loseTheNextSavesTo(solvingCopies(3));

        listener.on(event);

        assertThat(statusOf(event.plan())).isEqualTo(new Plan.Status.Ready());
        assertRetriedAs(2, 3, 4);
    }

    @Test
    void GivenFourStaleVersions_WhenTheListenerRuns_ThenThePublicationFails() {
        SolveSucceeded event = aSucceededSolve();
        plans.loseTheNextSavesTo(solvingCopies(4));

        assertThatThrownBy(() -> listener.on(event)).isInstanceOf(StaleVersion.class);

        assertThat(statusOf(event.plan())).isInstanceOf(Plan.Status.Solving.class);
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
        assertRetriedAs(2, 3, 4);
    }

    /** The midnight job abandoned the plan first, so the second try finds nothing to do (ADR-053). */
    @Test
    void GivenARaceLostToThePlansAbandonment_WhenTheListenerRuns_ThenThePlanStaysAbandoned() {
        SolveSucceeded event = aSucceededSolve();
        Plan abandoned = aPlan().solving();
        abandoned.abandon(PLANS_DATE.plusDays(1));
        plans.loseTheNextSavesTo(List.of(saveInMemory(abandoned)));

        listener.on(event);

        assertThat(statusOf(event.plan())).isEqualTo(new Plan.Status.Abandoned());
        assertThat(appended.records()).isEmpty();
        assertThat(liveUpdates.sent()).isEmpty();
    }

    @Test
    void GivenAFailureThatIsNoRace_WhenTheListenerRuns_ThenThePublicationFailsAtOnce() {
        Plan neverStored = aPlan().solving();
        jobs.add(EndedJobs.succeededFor(neverStored, SOLUTION, NOW));
        SolveSucceeded event = (SolveSucceeded) jobs.published().getLast();

        assertThatThrownBy(() -> listener.on(event)).isInstanceOf(NotFound.class);

        assertThat(logs.events()).isEmpty();
        assertThat(MDC.get(ListenerRetry.EVENT_ID_FIELD))
                .as("left for the line Spring logs for the failure, whose own text names neither plan nor job")
                .isEqualTo(event.eventId().toText());
    }

    @Test
    void GivenATraceIdFromTheStepThatEndedTheJob_WhenTheListenerRuns_ThenItsRecordCarriesIt() {
        SolveSucceeded event = aSucceededSolve();
        MDC.put(Problems.TRACE_ID, TRACE_ID);

        listener.on(event);

        assertThat(appended.onlyRecord().operation().value()).isEqualTo("applySolveResult");
        assertThat(appended.onlyRecord().traceId().value()).isEqualTo(TRACE_ID);
    }

    /** As the registry delivers an event again, from its own job or at a restart. */
    @Test
    void GivenNoTraceId_WhenTheListenerRuns_ThenItsRecordAndItsLogLinesShareAFreshOne() {
        SolveSucceeded event = aSucceededSolve();
        plans.loseTheNextSavesTo(solvingCopies(1));

        listener.on(event);

        String fresh = appended.onlyRecord().traceId().value();
        assertThat(fresh).matches("[0-9a-f]{32}");
        assertThat(logs.events())
                .singleElement()
                .satisfies(line -> assertThat(line.getMDCPropertyMap()).containsEntry(Problems.TRACE_ID, fresh));
    }

    /** A stored plan that solves, and the success of the job it waits for. */
    private SolveSucceeded aSucceededSolve() {
        Plan plan = aPlan().solving();
        plans.addSaved(plan);
        jobs.add(EndedJobs.succeededFor(plan, SOLUTION, NOW));
        return (SolveSucceeded) jobs.published().getLast();
    }

    /** The plan as other transactions saved it meanwhile, each a later version that still solves. */
    private static List<Plan> solvingCopies(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(saves -> {
                    Plan copy = aPlan().solving();
                    IntStream.range(0, saves).forEach(save -> saveInMemory(copy));
                    return copy;
                })
                .toList();
    }

    private Plan.Status statusOf(PlanId plan) {
        return plans.find(plan).orElseThrow().status();
    }

    private void assertRetriedAs(Integer... tries) {
        assertThat(logs.events())
                .extracting(line -> CapturedLogs.keyValues(line).get(ListenerRetry.NEXT_TRY_FIELD))
                .containsExactly((Object[]) tries);
        assertThat(logs.events())
                .allSatisfy(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry(ListenerRetry.STEP_FIELD, "applySolveResult"));
    }
}
