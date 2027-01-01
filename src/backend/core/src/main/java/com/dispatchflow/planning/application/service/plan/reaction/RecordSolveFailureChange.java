package com.dispatchflow.planning.application.service.plan.reaction;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link RecordSolveFailure}: it loads the plan, records the failure with {@code
 * Plan.endFailedSolve}, saves the plan and writes the audit record (TS §6.2, ADR-063, ADR-129). The
 * record names the plan and the job that failed, as the solve's request does.
 *
 * <p>When the plan isn't waiting for the job, it saves nothing. A save moves the plan's version even
 * when nothing changed, so saving for a repeated delivery would refuse a dispatcher's next change as
 * stale (BR-76).
 */
@Transactional
public class RecordSolveFailureChange {

    private static final String PLAN_KIND = Plan.class.getSimpleName();

    private final PlanRepository plans;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param plans where plans are kept
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public RecordSolveFailureChange(PlanRepository plans, Clock clock, AuditLog auditLog) {
        this.plans = plans;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Records the failure on the plan, if it still waits for the job.
     *
     * @param event a daily job's failure
     * @param call the listener's server step, which the audit record names (ADR-110)
     * @return whether the plan changed: {@code false} for a job it doesn't wait for
     * @throws NotFound when the event's plan is gone, a broken store
     * @throws StaleVersion when the plan changed between its read and its save; the listener's
     *     adapter retries at once, up to three times (DL §11)
     */
    public boolean apply(SolveFailed event, CallContext call) {
        Plan plan = plans.find(event.plan())
                .orElseThrow(() -> new NotFound(PLAN_KIND, event.plan().value()));
        if (!plan.isWaitingFor(event.job())) {
            return false;
        }
        plan.endFailedSolve(event.job());
        plans.save(plan);
        auditLog.recordSuccess(call, clock.now(), List.of(AuditedRecord.of(plan.id()), AuditedRecord.of(event.job())));
        return true;
    }
}
