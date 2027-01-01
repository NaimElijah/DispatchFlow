package com.dispatchflow.planning.application.port.out.solvejob;

import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.OptimizerUnavailable;
import com.dispatchflow.planning.domain.plan.SolverName;
import java.util.List;

/**
 * The optimization service, asked to solve a day or re-optimize a published plan (DL §2.1, TS §6.4,
 * TS §6.5, ADR-002). The optimizer adapter implements it over {@code optimization-api} v1 as an
 * anti-corruption layer, with plain synchronous HTTP and a client timeout of the limit plus 30
 * seconds (BR-32, BR-84, ADR-051). A job's worker calls {@link #solve} and {@link #reoptimize}
 * outside any transaction (DL §6.3).
 *
 * <p>What the optimizer answers becomes, on the core's side:
 *
 * <ul>
 *   <li>a validated solution: the answer's {@code Solved};
 *   <li>the validator's rejection: {@code Failed} with {@code SolveFailure.rejected} and every
 *       violation (BR-57);
 *   <li>the optimizer's own failure, which it sends as a closed kind, {@code SOLVER_FAILED} (its
 *       solver failed) or {@code NO_SOLUTION_WITHIN_BUDGET} (ADR-004): {@code Failed} with the
 *       {@code SolveFailureReason} of the same name (FR-65, ADR-121), and never {@code
 *       VALIDATOR_REJECTED}, which means the validator rejected a solution;
 *   <li>no usable answer: {@code Failed} as <em>overran</em>, when the client timeout passes or the
 *       optimizer answers that the solve timed out, and otherwise as <em>optimizer
 *       unavailable</em>: unreachable, any other error status that isn't a refusal, or an answer
 *       that can't be read (FR-65, BR-32);
 *   <li>a refused request (a solver the optimizer doesn't hold, a budget it can't honour or a
 *       problem it finds invalid): no answer at all, but {@link OptimizerRefusedRequest}. {@code
 *       RunSolveJob} fails the job with {@code REQUEST_REFUSED}, so the plan leaves
 *       <em>solving</em>, and the worker logs it as a defect.
 * </ul>
 *
 * <p>A refused request is a defect of the core's request, or a race with a redeploy that dropped a
 * solver, because the use cases refuse an unknown solver first: {@code RequestSolve} offers
 * OR-Tools alone until the solver choice is built, and once re-optimizations are built, {@code
 * RequestReoptimization} checks the name against {@link #listSolvers()}.
 *
 * <p>A call that the thread's interrupt cuts short, because the core is shutting down, is no
 * answer: the exception leaves the adapter, and the worker fails the job as <em>interrupted</em>
 * (FR-65, BR-74).
 *
 * <p>Only {@link #solve} is built.
 */
public interface RouteOptimizer {

    /**
     * Solves a day (FR-15, FR-17, FR-18).
     *
     * @param request the daily solve
     * @return the validated solution with its objective and stats, or the failure: no usable answer
     *     from the optimizer, the validator's rejection (FR-65), or the optimizer's own failure,
     *     with the reason of the same name
     * @throws OptimizerRefusedRequest when the optimizer refuses the request
     */
    DailyAnswer solve(SolveRequest request);

    /**
     * Re-optimizes a published plan's remaining stops (FR-35, ADR-050).
     *
     * <p>To Be Implemented.
     *
     * @param request the re-optimization
     * @return the validated solution with what the optimizer computed for the preview, or the
     *     failure, as for {@link #solve}
     * @throws OptimizerRefusedRequest when the optimizer refuses the request
     */
    ReoptimizationAnswer reoptimize(ReoptimizationRequest request);

    /**
     * Lists the solvers the optimizer offers, by name, so the dispatcher chooses one (FR-20,
     * FR-224). The Python {@code ListSolvers} answers it, from a registry that holds only FR-20's
     * solvers, so the baseline's is never offered.
     *
     * <p>To Be Implemented.
     *
     * @return the names, in the optimizer's order
     * @throws OptimizerUnavailable when the optimizer gives no usable answer
     */
    List<SolverName> listSolvers();
}
