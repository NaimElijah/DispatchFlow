package com.dispatchflow.planning.adapter.in.listen;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.planning.application.port.out.RecordedLiveUpdates;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.application.service.plan.reaction.RecordSolveFailure;
import com.dispatchflow.planning.application.service.plan.reaction.RecordSolveFailureChange;
import com.dispatchflow.planning.domain.plan.EndedJobs;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/**
 * {@link RecordSolveFailureListener} over the real use case on fakes: it runs as its own server
 * step, and tries a lost race again (DL §11, ADR-057). {@code ApplySolveResultListenerTest} and {@link
 * ListenerRetryTest} hold the rest of {@link ListenerRetry}'s cases, which both listeners share.
 */
class RecordSolveFailureListenerTest {

    /** The date of {@code aPlan()}'s plans. */
    private static final LocalDate PLANS_DATE = LocalDate.of(2027, 6, 15);

    private static final Instant NOW = Instant.parse("2027-06-15T04:01:00Z");

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final RecordSolveFailureListener listener = new RecordSolveFailureListener(new RecordSolveFailure(
            new RecordedLiveUpdates(),
            new RecordSolveFailureChange(plans, new FixedClock(NOW, PLANS_DATE), new AuditLogService(appended))));

    @AfterEach
    void forgetWhatTheListenerLeftInTheMdc() {
        MDC.remove(Problems.TRACE_ID);
        MDC.remove(ListenerRetry.EVENT_ID_FIELD);
    }

    @Test
    void GivenAStaleVersion_WhenTheListenerRuns_ThenTheSecondTryReturnsThePlanToDraft() {
        Plan plan = aPlan().solving();
        plans.addSaved(plan);
        jobs.add(EndedJobs.failedFor(plan, SolveFailure.of(SolveFailureReason.SOLVER_FAILED), NOW));
        plans.loseTheNextSavesTo(List.of(saveInMemory(aPlan().solving())));

        listener.on((SolveFailed) jobs.published().getLast());

        assertThat(plans.find(plan.id()).orElseThrow().status()).isEqualTo(new Plan.Status.Draft());
        assertThat(appended.onlyRecord().operation().value()).isEqualTo("recordSolveFailure");
    }
}
