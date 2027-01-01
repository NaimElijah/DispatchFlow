package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import java.util.List;
import java.util.Objects;

/**
 * A daily solve's validated result, as its job keeps it (DL §9.7, ADR-101). Only {@link
 * com.dispatchflow.planning.domain.plan.SolveJob#succeed(ValidatedSolution, ObjectiveTerms,
 * SolveStats, java.time.Instant)} takes one from a {@link ValidatedSolution}, and only Hibernate
 * rebuilds one, as a stored job's, so a plan applying it applies what the validator accepted
 * (BR-15). Its objective and stats record the solve (NFR-11); a plan applies only the routes, the
 * drops and the excluded vehicles.
 *
 * @param routes the routes, with the validator's times
 * @param dropped the drops, each with its reason
 * @param excludedVehicles the vehicles the solve left out, each with its cause (FR-197, ADR-112)
 * @param objective the solution's objective, term by term, as the optimizer scored it
 * @param stats how the search ran
 */
public record SolveResult(
        List<SolvedRoute> routes,
        List<DroppedOrder> dropped,
        List<ExcludedVehicle> excludedVehicles,
        ObjectiveTerms objective,
        SolveStats stats) {

    /** Copies the lists, and checks the objective and the stats are present. */
    public SolveResult {
        routes = List.copyOf(routes);
        dropped = List.copyOf(dropped);
        excludedVehicles = List.copyOf(excludedVehicles);
        Objects.requireNonNull(objective, "objective");
        Objects.requireNonNull(stats, "stats");
    }
}
