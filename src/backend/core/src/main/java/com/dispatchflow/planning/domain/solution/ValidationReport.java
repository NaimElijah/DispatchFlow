package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import java.util.List;

/**
 * The validator's verdict on a solution, with its routes, times, drops and the vehicles the solve
 * left out (BR-15, BR-57, FR-197). It mirrors the Python {@code feasibility.ValidationReport}: every
 * violation, never only the first.
 *
 * <p>Only the optimizer adapter builds one, from the optimizer's answer (DL §13): its constructor is
 * private, and an ArchUnit rule allows no other caller of {@link #of}. It is never stored. {@link
 * ValidatedSolution#of} turns an accepted one into the solution a {@link
 * com.dispatchflow.planning.domain.plan.SolveJob} keeps, or a {@link
 * com.dispatchflow.planning.domain.plan.ReoptimizationProposal} holds. {@link
 * com.dispatchflow.planning.domain.plan.Plan} takes a solution's routes only from a job's result or
 * a proposal, which only a job's success or persistence fills, so no code path hands it an
 * unvalidated solution (BR-15).
 */
public final class ValidationReport {

    private final List<Violation> violations;
    private final List<SolvedRoute> routes;
    private final List<DroppedOrder> dropped;
    private final List<ExcludedVehicle> excluded;

    private ValidationReport(
            List<Violation> violations,
            List<SolvedRoute> routes,
            List<DroppedOrder> dropped,
            List<ExcludedVehicle> excluded) {
        this.violations = List.copyOf(violations);
        this.routes = List.copyOf(routes);
        this.dropped = List.copyOf(dropped);
        this.excluded = List.copyOf(excluded);
    }

    /**
     * Builds the report; only the optimizer adapter may call it (DL §13).
     *
     * @param violations every violation found, in the order found
     * @param routes the solution's routes, with the validator's times
     * @param dropped the solution's drops, each with its reason (FR-18)
     * @param excluded the vehicles the solve left out, each with its cause (FR-197, ADR-112)
     * @return the report
     */
    public static ValidationReport of(
            List<Violation> violations,
            List<SolvedRoute> routes,
            List<DroppedOrder> dropped,
            List<ExcludedVehicle> excluded) {
        return new ValidationReport(violations, routes, dropped, excluded);
    }

    /**
     * Whether the solution breaks no rule (BR-15).
     *
     * @return {@code true} when there is no violation
     */
    public boolean isAccepted() {
        return violations.isEmpty();
    }

    /**
     * Every violation.
     *
     * @return an unmodifiable list, in the order found
     */
    public List<Violation> violations() {
        return violations;
    }

    /**
     * The solution's routes.
     *
     * @return an unmodifiable list
     */
    public List<SolvedRoute> routes() {
        return routes;
    }

    /**
     * The solution's drops.
     *
     * @return an unmodifiable list
     */
    public List<DroppedOrder> dropped() {
        return dropped;
    }

    /**
     * The vehicles the solve left out (FR-197).
     *
     * @return an unmodifiable list, in the optimizer's order
     */
    public List<ExcludedVehicle> excludedVehicles() {
        return excluded;
    }
}
