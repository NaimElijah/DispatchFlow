package com.dispatchflow.planning.application.service.solvejob;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.LiveUpdates;
import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.RouteOptimizer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.application.service.NoOrdersToSolve;
import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJobChange.Claimed;
import com.dispatchflow.planning.domain.PlanningError.JobAlreadyEnded;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * A lane's worker step: it claims the lane's oldest queued job, builds its request and matrix,
 * starts the search, calls the optimizer, and ends the job (FR-16, FR-65, FR-142, FR-238, BR-32,
 * BR-75, NFR-11, DL §6.2, §9.2, ADR-051). The daily lane has a worker, which runs it one job at a
 * time on a virtual thread; each phase change is a transaction of its own, and the optimizer call
 * runs outside any.
 *
 * <p>Only the daily lane is built. What this says of a re-optimization, the watchdog or the
 * midnight job holds once each is built.
 *
 * <ul>
 *   <li>A daily job's validated solution is checked against the plan's locks first ({@code
 *       Plan.locksBrokenBy}), because the request doesn't send the locks until the optimizer has a
 *       lock rule (ADR-112, ADR-121): a broken lock fails the job with {@code
 *       SolveFailure.lockNotHonoured} (FR-238). Otherwise {@code SolveJob.succeed} keeps it, with
 *       its objective and stats (NFR-11), and a result no plan could hold ({@code
 *       OrderAlreadyInPlan}, {@code VehicleRoutedTwice}, {@code DriverRoutedTwice}) fails the job
 *       with {@code SolveFailure.rejected} instead (ADR-112).
 *   <li>A job's success transaction also stores the travel matrix its request was built with,
 *       through {@link StoredMatrices#store}, so a failed job stores none and the assembler only
 *       reads (ADR-052, BR-37). For a daily job that is its matrix; for a re-optimization, the new
 *       matrix the assembler fetched when the stored one lacked a location, which replaces the
 *       stored one (ADR-121). A matrix over the same list of locations as the stored one leaves the
 *       stored one as it is.
 *   <li>A re-optimization's answer becomes a {@code ReoptimizationResult}, which this step builds
 *       from the answer and the request: the request's fact time, each withdrawn vehicle's cause
 *       from its {@code VehicleState}, and the per-driver changes and goods hand-overs against the
 *       request's routes (see {@code ReoptimizationAnswer}). {@code SolveJob.succeed} then creates
 *       the proposal in the job's transaction (DL §6.1). A result the proposal refuses, from {@code
 *       ReoptimizationProposal.create} ({@code OrderAlreadyInPlan}, {@code VehicleRoutedTwice} or
 *       {@code DriverRoutedTwice}), fails the job with {@code SolveFailure.rejected} instead,
 *       naming the broken rule as for a daily result (ADR-112). The step saves the job before it
 *       adds the proposal: adding it writes at once everything the transaction holds, so the job's
 *       change written there would make the job's own save fail.
 *   <li>An optimizer answer of failure, a road network with no usable answer ({@code
 *       RoadNetworkUnavailable}) or a date with no orders ({@link NoOrdersToSolve}) fails the job
 *       with its reason (FR-65); the answer's stats stay with the failure when the optimizer
 *       answered. A request the optimizer refused ({@code OptimizerRefusedRequest}) fails the job
 *       with {@code REQUEST_REFUSED} (ADR-121), and the step throws {@link SolveJobDefect}, so the
 *       worker logs it as a defect.
 *   <li>A job the watchdog or the midnight job ended meanwhile refuses each further change with
 *       {@code JobAlreadyEnded}: the worker drops what it has, and a job ended before its search
 *       started is never sent to the optimizer (DL §11).
 *   <li>A lost version race on {@code SolveJobRepository.save} is no error of this step when the
 *       writer that won ended the job: the step reads the job again, finds it ended, and drops its
 *       change, never retrying it (DL §11). When the job has not ended, the lost race is a defect.
 *   <li>Any other {@code RuntimeException} or {@code AssertionError} after the claim is a defect, a
 *       failed update of the screens included: the step fails the job as <em>interrupted</em>, in a
 *       transaction of its own, so its plan leaves <em>solving</em> (BR-32), and throws {@link
 *       SolveJobDefect}, which names the job. A job that had already ended stays as it ended. If
 *       that write fails too, its exception is suppressed in the defect, and the job stays claimed
 *       until the watchdog fails it (ADR-187 decision 5). The assembler's {@code StaleVersion},
 *       thrown when the facts still changed under its last try, is a defect by decision: the
 *       dispatcher asks again. Any other {@link Error} is no defect of a job: it leaves this step,
 *       and the job stays claimed.
 * </ul>
 *
 * <p>After the job ends, listeners hear {@code SolveSucceeded} or {@code SolveFailed} and end a
 * daily plan's solve: the plan takes the result (BR-15), or leaves <em>solving</em> without one
 * (BR-59). A re-optimization's end changes no plan (BR-26, FR-255).
 *
 * <p>{@link RunSolveJobChange} holds each phase change's transaction: the claim, the start of the
 * search, and the job's end. Between them the assembler reads the date's facts in transactions of
 * its own, and the road network and the optimizer are called outside any transaction. After each
 * phase change commits, the step tells the dispatchers' open screens through {@link LiveUpdates}
 * (ADR-129); nothing reaches a screen until the event stream is built. A dropped answer sends
 * nothing, since whoever ended the job sends its own.
 *
 * <p><b>Domain gap.</b> {@code SolveJob.succeed} for a re-optimization keeps no stats, which its
 * answer carries for NFR-11: the re-optimization's lane adds them when it is built.
 */
public final class RunSolveJob {

    private final SolveRequestAssembler assembler;
    private final RouteOptimizer optimizer;
    private final LiveUpdates liveUpdates;
    private final RunSolveJobChange change;

    /**
     * Creates the worker step.
     *
     * @param assembler builds the job's request and matrix
     * @param optimizer the optimization service
     * @param liveUpdates the dispatchers' open screens (FR-142, FR-222)
     * @param change each phase change's transaction
     */
    public RunSolveJob(
            SolveRequestAssembler assembler,
            RouteOptimizer optimizer,
            LiveUpdates liveUpdates,
            RunSolveJobChange change) {
        this.assembler = assembler;
        this.optimizer = optimizer;
        this.liveUpdates = liveUpdates;
        this.change = change;
    }

    /**
     * Runs the lane's next queued job to its end. Only the daily lane is built: the
     * re-optimization's throws before it claims anything, so no job is left claimed.
     *
     * @param lane the worker's lane
     * @param call the worker's server step, which the audit records name (ADR-110)
     * @return {@code true} when it ran a job, ended by it or by another meanwhile; {@code false} when
     *     the lane had none queued
     * @throws SolveJobDefect when a claimed job stopped on a defect, after the step failed the job as
     *     <em>interrupted</em>, or when the optimizer refused its request
     * @throws UnsupportedOperationException for the re-optimization lane, which is not built yet
     */
    public boolean runNext(Lane lane, CallContext call) {
        if (lane == Lane.REOPTIMIZATION) {
            throw new UnsupportedOperationException("To Be Implemented.");
        }
        Optional<Claimed> next = change.claim(lane, call);
        if (next.isEmpty()) {
            return false;
        }
        Claimed claimed = next.get();
        try {
            liveUpdates.sendJobChanged(claimed.job(), claimed.plan());
            runDailySolve(claimed, call);
        } catch (SolveJobDefect defect) {
            throw defect;
        } catch (RuntimeException | AssertionError unexpected) {
            throw failJobOnDefect(claimed, SolveFailureReason.INTERRUPTED, unexpected, call);
        }
        return true;
    }

    /** Builds the claimed job's request, runs its search, and ends it with the answer. */
    private void runDailySolve(Claimed claimed, CallContext call) {
        SolveRequest request;
        try {
            request = assembler.assembleDailySolveRequest(claimed.date(), claimed.job());
        } catch (RoadNetworkUnavailable unreachable) {
            failWith(claimed, SolveFailureReason.ROAD_NETWORK_UNAVAILABLE, call);
            return;
        } catch (NoOrdersToSolve nothing) {
            failWith(claimed, SolveFailureReason.NO_ORDERS, call);
            return;
        }
        if (!tryChangeAndTellScreens(claimed, () -> change.startSearch(claimed.job(), call))) {
            return;
        }
        DailyAnswer answer;
        try {
            answer = optimizer.solve(request);
        } catch (OptimizerRefusedRequest refused) {
            throw failJobOnDefect(claimed, SolveFailureReason.REQUEST_REFUSED, refused, call);
        }
        tryChangeAndTellScreens(claimed, () -> change.endDailyJob(claimed.job(), request, answer, call));
    }

    private void failWith(Claimed claimed, SolveFailureReason reason, CallContext call) {
        tryChangeAndTellScreens(claimed, () -> change.fail(claimed.job(), SolveFailure.of(reason), call));
    }

    /**
     * Runs one phase change, and tells the open screens once it commits.
     *
     * @return {@code true} when it committed; {@code false} when the watchdog or the midnight job
     *     ended the job first, so this change is dropped and never retried (DL §11)
     */
    private boolean tryChangeAndTellScreens(Claimed claimed, Runnable phaseChange) {
        try {
            phaseChange.run();
        } catch (RuleViolation refused) {
            if (refused.error() instanceof JobAlreadyEnded) {
                return false;
            }
            throw refused;
        } catch (StaleVersion lost) {
            if (change.hasEnded(claimed.job())) {
                return false;
            }
            throw lost;
        }
        liveUpdates.sendJobChanged(claimed.job(), claimed.plan());
        return true;
    }

    /**
     * Fails a job a defect stopped, with the reason, so its plan leaves <em>solving</em>, and gives
     * the defect to throw, whose cause stays what stopped the job. A failure of the failing write
     * joins it as a suppressed exception.
     */
    private SolveJobDefect failJobOnDefect(
            Claimed claimed, SolveFailureReason reason, Throwable cause, CallContext call) {
        SolveJobDefect defect = new SolveJobDefect(claimed.job(), cause);
        try {
            failWith(claimed, reason, call);
        } catch (RuntimeException | AssertionError failingToo) {
            defect.addSuppressed(failingToo);
        }
        return defect;
    }
}
