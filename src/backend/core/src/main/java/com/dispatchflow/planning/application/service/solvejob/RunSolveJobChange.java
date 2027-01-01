package com.dispatchflow.planning.application.service.solvejob;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.proposal.ProposalRepository;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.PlanningError;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The phase changes of {@link RunSolveJob}, each a transaction of its own that saves the job and
 * writes its audit record: the claim, the start of the search, and the job's end, which stores the
 * request's matrix on success (DL §6.1, §9.2, TS §6.2, ADR-063, ADR-129). Once re-optimization is
 * built, its job's success also adds its proposal. Each audit record names the job alone; an empty
 * lane writes none.
 */
@Transactional
public class RunSolveJobChange {

    private static final String JOB_KIND = SolveJob.class.getSimpleName();
    private static final String PLAN_KIND = Plan.class.getSimpleName();

    private final SolveJobRepository jobs;
    private final PlanRepository plans;
    private final ProposalRepository proposals;
    private final StoredMatrices storedMatrices;
    private final Clock clock;
    private final IdGenerator ids;
    private final AuditLog auditLog;

    /**
     * Creates the phase changes.
     *
     * @param jobs where solve jobs are kept, and the lane's queue
     * @param plans where plans are kept, for a claimed job's date and a daily job's locks
     * @param proposals where a re-optimization's proposal is added
     * @param storedMatrices each plan's stored matrix, which the success transaction writes
     *     (ADR-052, ADR-121)
     * @param clock the time of each phase change
     * @param ids the new proposal's ID
     * @param auditLog the audit trail, written in each change's transaction (TS §6.2, ADR-110)
     */
    public RunSolveJobChange(
            SolveJobRepository jobs,
            PlanRepository plans,
            ProposalRepository proposals,
            StoredMatrices storedMatrices,
            Clock clock,
            IdGenerator ids,
            AuditLog auditLog) {
        this.jobs = jobs;
        this.plans = plans;
        this.proposals = proposals;
        this.storedMatrices = storedMatrices;
        this.clock = clock;
        this.ids = ids;
        this.auditLog = auditLog;
    }

    /**
     * Claims the lane's oldest queued job, so it starts building its matrix (BR-75, DL §9.2). It
     * locks that job's row with {@code FOR UPDATE SKIP LOCKED}, so two workers never claim one job,
     * and takes no lane lock: the lane's lock guards its count of queued jobs and which plans hold
     * one, and a claim only moves a job from queued to started on the same plan, so a request that
     * races it reads a lane no emptier than it is (ADR-187 decision 4).
     *
     * <p>It reads the plan's date alone, never the plan whole, so a plan whose stored state its load
     * check refuses fails its job after the claim, as a defect, rather than failing every claim of
     * the lane's oldest job (ADR-187).
     *
     * @param lane the worker's lane
     * @param call the worker's server step, which the audit record names (ADR-110)
     * @return the claimed job, with its plan and the plan's date, or empty when the lane had none
     *     queued
     * @throws NotFound when the claimed job's plan is gone, a broken store
     */
    public Optional<Claimed> claim(Lane lane, CallContext call) {
        Optional<SolveJob> next = jobs.lockOldestQueued(lane);
        if (next.isEmpty()) {
            return Optional.empty();
        }
        SolveJob job = next.get();
        DeliveryDate date = plans.findDate(job.plan())
                .orElseThrow(() -> new NotFound(PLAN_KIND, job.plan().value()));
        Instant now = clock.now();
        job.claim(now);
        jobs.save(job);
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(job.id())));
        return Optional.of(new Claimed(job.id(), job.plan(), date));
    }

    /**
     * Starts the job's search, once its request and matrix are built, so its limit runs from now
     * (FR-19, BR-75).
     *
     * @param job the claimed job
     * @param call the worker's server step, which the audit record names (ADR-110)
     * @throws NotFound when no job has the ID
     * @throws StaleVersion when the job changed between its read and its save; the worker moves on
     *     if the job has ended, and otherwise it is a defect
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code JobAlreadyEnded} when the
     *     watchdog or the midnight job ended it meanwhile, or {@code JobNotBuildingMatrix} when it
     *     is queued or already running
     */
    public void startSearch(JobId job, CallContext call) {
        SolveJob solveJob = load(job);
        Instant now = clock.now();
        solveJob.startSearch(now);
        jobs.save(solveJob);
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(job)));
    }

    /**
     * Ends a daily job with the optimizer's answer (FR-65, FR-238, ADR-052, ADR-112). A validated
     * solution makes the job succeed and stores the request's matrix, unless it breaks a lock,
     * which fails the job as lock not honoured, or is a result no plan could hold, which fails it
     * as rejected. A failed answer fails the job with its reason. A failure keeps the answer's
     * stats whenever the optimizer answered (NFR-11).
     *
     * <p>For a validated solution it reads the plan before it changes the job. It saves the job
     * before it stores the matrix: a store may write at once everything the transaction holds, and
     * the job's change written there would make the job's own save fail (ADR-128).
     *
     * @param job the job
     * @param request the request the optimizer was asked, whose matrix a success stores
     * @param answer the optimizer's answer
     * @param call the worker's server step, which the audit record names (ADR-110)
     * @throws NotFound when no job has the ID, or a validated solution's plan is gone
     * @throws StaleVersion when the job changed between its read and its save; the worker moves on
     *     if the job has ended, and otherwise it is a defect
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code JobAlreadyEnded} when the
     *     watchdog or the midnight job ended it meanwhile, and the worker drops the answer; {@code
     *     JobNotRunning} or {@code ResultForAnotherLane} when a solution that keeps the locks meets
     *     a job that is not a running daily one; or {@code InvalidSolveStats} when the stats of a
     *     solution, or of a failure that lists violations, have no replay count (NFR-13)
     */
    public void endDailyJob(JobId job, SolveRequest request, DailyAnswer answer, CallContext call) {
        SolveJob solveJob = load(job);
        Instant now = clock.now();
        switch (answer) {
            case DailyAnswer.Solved solved -> succeedOrFailJob(solveJob, planOf(solveJob), solved, now);
            case DailyAnswer.Failed failed -> solveJob.fail(failed.failure(), failed.stats(), now);
        }
        jobs.save(solveJob);
        if (solveJob.result().isPresent()) {
            storedMatrices.store(solveJob.plan(), job, request.facts().matrix());
        }
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(job)));
    }

    /**
     * Ends a job that has a validated solution. A lock the solution doesn't keep fails the job. So
     * does a result no plan could hold, as rejected, naming the broken rule as the validator would.
     * Otherwise the job succeeds (FR-238, ADR-112).
     */
    private static void succeedOrFailJob(SolveJob job, Plan plan, DailyAnswer.Solved solved, Instant now) {
        Optional<SolveStats> stats = Optional.of(solved.stats());
        List<Violation> brokenLocks = plan.locksBrokenBy(solved.solution());
        if (!brokenLocks.isEmpty()) {
            job.fail(SolveFailure.lockNotHonoured(brokenLocks), stats, now);
            return;
        }
        try {
            job.succeed(solved.solution(), solved.objective(), solved.stats(), now);
        } catch (RuleViolation refused) {
            Violation broken = toValidatorViolation(refused).orElseThrow(() -> refused);
            job.fail(SolveFailure.rejected(List.of(broken)), stats, now);
        }
    }

    /**
     * The violation the validator would have reported for a result {@code SolveJob.succeed} refused,
     * or empty for any other refusal, such as the job having ended.
     */
    private static Optional<Violation> toValidatorViolation(RuleViolation refused) {
        return switch (refused.error()) {
            case PlanningError.OrderAlreadyInPlan twice ->
                Optional.of(Violation.onOrder(RuleCode.ORDER_ONCE, twice.order()));
            case PlanningError.VehicleRoutedTwice twice ->
                Optional.of(Violation.onVehicle(RuleCode.ONE_ROUTE_EACH, twice.vehicle()));
            case PlanningError.DriverRoutedTwice twice ->
                Optional.of(Violation.onDriver(RuleCode.ONE_ROUTE_EACH, twice.driver()));
            default -> Optional.empty();
        };
    }

    /**
     * Ends a re-optimization job with the optimizer's answer (FR-35, FR-36, ADR-052, ADR-112,
     * ADR-121). A validated solution becomes a {@code ReoptimizationResult}, built from the answer
     * and the request: the job succeeds, adds the proposal and stores the request's new matrix,
     * unless the proposal refuses the result, which fails the job as rejected. A failed answer
     * fails the job with its reason.
     *
     * <p>To Be Implemented.
     *
     * @param job the job
     * @param request the request the optimizer was asked, with its fact time, routes and matrix
     * @param answer the optimizer's answer
     * @param call the worker's server step, which the audit record names (ADR-110)
     * @throws NotFound when no job has the ID
     * @throws StaleVersion when the job changed between its read and its save; the worker moves on
     *     if the job has ended, and otherwise it is a defect
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code JobAlreadyEnded} when the
     *     watchdog or the midnight job ended it meanwhile, and the worker drops the answer
     */
    public void endReoptimization(
            JobId job, ReoptimizationRequest request, ReoptimizationAnswer answer, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Fails a job that has no answer to keep: for a road network with no usable answer, a date with
     * no orders, a request the optimizer refused, or a defect in the step, as <em>interrupted</em>
     * (FR-65, ADR-121, ADR-187).
     *
     * @param job the job
     * @param failure why it failed
     * @param call the worker's server step, which the audit record names (ADR-110)
     * @throws NotFound when no job has the ID
     * @throws StaleVersion when the job changed between its read and its save; the worker moves on
     *     if the job has ended, and otherwise it is a defect
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code JobAlreadyEnded} when the
     *     watchdog or the midnight job ended it meanwhile
     */
    public void fail(JobId job, SolveFailure failure, CallContext call) {
        SolveJob solveJob = load(job);
        Instant now = clock.now();
        solveJob.fail(failure, now);
        jobs.save(solveJob);
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(job)));
    }

    /**
     * Returns whether a job has ended. A worker that lost a version race asks: an ended job means
     * the watchdog or the midnight job won, so the worker moves on (DL §11).
     *
     * @param job the job
     * @return {@code true} when it succeeded or failed
     * @throws NotFound when no job has the ID
     */
    @Transactional(readOnly = true)
    public boolean hasEnded(JobId job) {
        SolveJob.Phase phase = load(job).phase();
        return phase instanceof SolveJob.Phase.Succeeded || phase instanceof SolveJob.Phase.Failed;
    }

    private SolveJob load(JobId job) {
        return jobs.find(job).orElseThrow(() -> new NotFound(JOB_KIND, job.value()));
    }

    private Plan planOf(SolveJob job) {
        return plans.find(job.plan())
                .orElseThrow(() -> new NotFound(PLAN_KIND, job.plan().value()));
    }

    /**
     * A job the worker claimed, with what the worker needs for its request and the screens.
     *
     * @param job the job
     * @param plan the plan it solves
     * @param date the plan's delivery date
     */
    public record Claimed(JobId job, PlanId plan, DeliveryDate date) {

        /** Checks every part is present. */
        public Claimed {
            Objects.requireNonNull(job, "job");
            Objects.requireNonNull(plan, "plan");
            Objects.requireNonNull(date, "date");
        }
    }
}
