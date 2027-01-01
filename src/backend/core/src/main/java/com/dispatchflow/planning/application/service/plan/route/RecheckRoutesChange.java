package com.dispatchflow.planning.application.service.plan.route;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.service.plan.LayoutToJudge;
import com.dispatchflow.planning.domain.solution.Evaluation;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads and the transactions of {@link RecheckRoutes}. {@link #listPlansToRecheck} lists the
 * ready or published plans with an unchecked route and {@link #getCurrentLayout} reads one plan as
 * it is, each in a read-only transaction. {@link #apply} then loads the plan again, checks the
 * version that read returned, records the check with {@code Plan.recordRouteCheck}, saves the plan
 * and writes the audit record, in a transaction of its own for each plan (DL §6.3, §12, TS §6.2,
 * ADR-063, ADR-129).
 *
 * <p>To Be Implemented.
 */
@Transactional
public class RecheckRoutesChange {

    private final PlanRepository plans;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the reads and the transactions.
     *
     * @param plans where plans are kept, and which have unchecked routes
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in each change's transaction (TS §6.2)
     */
    public RecheckRoutesChange(PlanRepository plans, Clock clock, AuditLog auditLog) {
        this.plans = plans;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Lists the ready or published plans that have a route <em>not yet checked</em>.
     *
     * <p>To Be Implemented.
     *
     * @return the plans, possibly none
     */
    @Transactional(readOnly = true)
    public List<PlanId> listPlansToRecheck() {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Reads one plan as it is, for its evaluation before the transaction.
     *
     * <p>To Be Implemented.
     *
     * @param plan the plan
     * @return the plan's date, the version read and its layout
     * @throws NotFound when no plan has the ID
     */
    @Transactional(readOnly = true)
    public LayoutToJudge getCurrentLayout(PlanId plan) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Records one plan's check.
     *
     * <p>To Be Implemented.
     *
     * @param plan the plan
     * @param planVersion the version {@link #getCurrentLayout} read
     * @param evaluation the validator's judgement of the plan as it was read. It is unavailable
     *     when the validator gave no usable answer. When the road network gave none,
     *     {@code FeasibilityChecker.createUnavailableEvaluation} gave it
     * @param call the job's server step
     * @return the plan, for the dispatchers' open screens
     * @throws NotFound when no plan has the ID
     * @throws StaleVersion when the plan changed since {@code planVersion}; the job leaves it for the
     *     next run
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code StaleEvaluation} when the
     *     evaluation describes another layout; the job leaves the plan for the next run
     */
    public PlanId apply(PlanId plan, Version planVersion, Evaluation evaluation, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
