package com.dispatchflow.planning.application.api;

import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.util.Objects;

/**
 * An accepted outcome that Live Operations asks Planning to reconcile when the current plan
 * disagrees with it: its stop moved to another route, was dropped or left the plan (DL §8, BR-89,
 * BR-130). Planning translates it into its {@code LateFact}.
 *
 * <p>To Be Implemented.
 *
 * @param stop the stop
 * @param order its order
 * @param attempt its attempt
 * @param servedOn the route that served it: the one that held the stop at the report's corrected
 *     time
 */
public record LateOutcomeFact(StopId stop, OrderId order, Attempt attempt, RouteId servedOn) {

    /** Checks every part is present. */
    public LateOutcomeFact {
        Objects.requireNonNull(stop, "stop");
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(attempt, "attempt");
        Objects.requireNonNull(servedOn, "servedOn");
    }
}
