package com.dispatchflow.planning.application.service;

/**
 * The date a daily solve was asked for has no uncancelled order, so there is nothing to solve and
 * the job fails as <em>no orders</em> (FR-65).
 *
 * <p>{@link SolveRequestAssembler} finds an empty date before it asks the road network for a
 * matrix, so such a date spends none and fails with its own reason, not the road network's
 * (ADR-187). Only when the date loses its last order while the matrix is being built does it find
 * it after. It is an outcome of the step, not a defect, and its message names nothing of the date.
 */
public final class NoOrdersToSolve extends RuntimeException {

    /** Creates the outcome. */
    public NoOrdersToSolve() {
        super("the date has no uncancelled order to solve");
    }
}
