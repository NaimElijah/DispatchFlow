package com.dispatchflow.planning.application.service;

import com.dispatchflow.planning.application.port.out.solvejob.RouteOptimizer;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.shared.application.ApplicationRefusal;
import java.util.Objects;

/**
 * A dispatcher chose a solver that the optimizer doesn't offer, so the solve or the re-optimization
 * is refused before any job is queued (FR-20, FR-224, ADR-004).
 *
 * <p>Until the solver choice is built, {@code RequestSolve} offers OR-Tools alone and refuses any
 * other name. Once it is built, {@code RequestSolve} checks the name against {@link
 * RouteOptimizer#listSolvers()} instead, and once re-optimizations are built, {@code
 * RequestReoptimization} does the same. That list holds only FR-20's solvers, so the baseline's is
 * refused too.
 *
 * <p>It is not a domain refusal, because only the optimizer knows its solvers, so it is no {@code
 * DomainError}. ADR-140's error table answers it with 422 and {@link #code()}, but no handler maps
 * it yet, and none needs to: {@code PlanController} passes no solver, so no call over the API meets
 * it. The operation that first passes a solver must add the 422 answer to Planning's module
 * handler, {@code PlanningErrorHandler}; without it the call would answer 500. The message names
 * the solver only.
 */
public final class SolverNotOffered extends RuntimeException implements ApplicationRefusal {

    /** The refusal's stable code, which the API answers beside the 422 status once mapped. */
    public static final String CODE = "SOLVER_NOT_OFFERED";

    private final SolverName solver;

    /**
     * Creates the error.
     *
     * @param solver the solver the dispatcher chose
     */
    public SolverNotOffered(SolverName solver) {
        super("the optimizer offers no solver "
                + Objects.requireNonNull(solver, "solver").value());
        this.solver = solver;
    }

    /**
     * Returns the refusal's stable code.
     *
     * @return {@value #CODE}
     */
    @Override
    public String code() {
        return CODE;
    }

    /**
     * Returns the solver the dispatcher chose, for the problem's {@code params}.
     *
     * @return the solver's name
     */
    public SolverName solver() {
        return solver;
    }
}
