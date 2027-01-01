package com.dispatchflow.planning.application.service.plan.reaction;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.solution.SolveResult;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link ApplySolveResult}: it loads the plan and the job, applies the job's result
 * with {@code Plan.applySolveResult}, saves the plan and writes the audit record (TS §6.2, ADR-063,
 * ADR-129). The record names the plan and the job its routes came from, as the solve's request
 * does. The job is named because the trace ID can't always tie the two records: an event the
 * registry delivers again runs outside any trace, and gets a new trace ID.
 *
 * <p>When the plan isn't waiting for the job, it stops before it loads the job and saves nothing. A
 * save moves the plan's version even when nothing changed, so saving for a repeated delivery would
 * refuse a dispatcher's next change as stale (BR-76).
 */
@Transactional
public class ApplySolveResultChange {

    private static final String PLAN_KIND = Plan.class.getSimpleName();
    private static final String JOB_KIND = SolveJob.class.getSimpleName();

    private final PlanRepository plans;
    private final SolveJobRepository jobs;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param plans where plans are kept
     * @param jobs where solve jobs are kept, for the job's result
     * @param ids new IDs for the result's new routes and stops: one per route and one per stop
     *     (ADR-112)
     * @param clock the time, for {@code now}
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public ApplySolveResultChange(
            PlanRepository plans, SolveJobRepository jobs, IdGenerator ids, Clock clock, AuditLog auditLog) {
        this.plans = plans;
        this.jobs = jobs;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Applies the job's result, if the plan still waits for it.
     *
     * @param event a daily job's success
     * @param call the listener's server step, which the audit record names (ADR-110)
     * @return whether the plan changed: {@code false} for a job it doesn't wait for
     * @throws NotFound when the event's plan, or the job the plan waits for, is gone, a broken store
     * @throws IllegalStateException when that job is another plan's or keeps no result, a broken
     *     store: the plan would ignore the job, and the record would claim a change
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code RouteLocked}, {@code
     *     OrderAlreadyInPlan} (BR-07), {@code VehicleAlreadyHasRoute} or {@code DriverAlreadyHasRoute}
     *     (BR-39); each means a check upstream was skipped
     * @throws StaleVersion when the plan changed between its read and its save; the listener's
     *     adapter retries at once, up to three times (DL §11)
     */
    public boolean apply(SolveSucceeded event, CallContext call) {
        Plan plan = plans.find(event.plan())
                .orElseThrow(() -> new NotFound(PLAN_KIND, event.plan().value()));
        if (!plan.isWaitingFor(event.job())) {
            return false;
        }
        SolveJob job = jobs.find(event.job())
                .orElseThrow(() -> new NotFound(JOB_KIND, event.job().value()));
        if (!job.plan().equals(plan.id())) {
            throw new IllegalStateException("job " + job.id().value() + " isn't of the plan that waits for it");
        }
        SolveResult result = job.result()
                .orElseThrow(
                        () -> new IllegalStateException("job " + job.id().value() + " succeeded but keeps no result"));
        Instant now = clock.now();
        plan.applySolveResult(job, ids.nextIds(routesAndStopsOf(result)), now);
        plans.save(plan);
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(plan.id()), AuditedRecord.of(job.id())));
        return true;
    }

    /** The most new IDs the plan draws: one per route and one per stop (ADR-112). */
    private static int routesAndStopsOf(SolveResult result) {
        return result.routes().size()
                + result.routes().stream()
                        .mapToInt(route -> route.stops().size())
                        .sum();
    }
}
