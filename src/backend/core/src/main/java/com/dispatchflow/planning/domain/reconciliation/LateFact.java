package com.dispatchflow.planning.domain.reconciliation;

import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.util.Objects;

/**
 * An accepted outcome that arrived late: the stop that was served and the route that served it. The
 * plan may by then hold the stop on another route, have dropped its order or no longer hold it.
 * Once reconciliation is built, Live Operations asks Planning to correct the plan (DL §8, BR-89,
 * BR-130).
 *
 * @param stop the stop
 * @param order its order
 * @param attempt its attempt
 * @param servedOn the route that served it: the one that held the stop at the report's corrected
 *     time, even if it has since been handed to another driver
 */
public record LateFact(StopId stop, OrderId order, Attempt attempt, RouteId servedOn) {

    /** Checks every part is present. */
    public LateFact {
        Objects.requireNonNull(stop, "stop");
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(attempt, "attempt");
        Objects.requireNonNull(servedOn, "servedOn");
    }
}
