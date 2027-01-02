package com.dispatchflow.liveops.application.api;

import com.dispatchflow.liveops.application.api.StopArrivalFact.RouteProgress;
import com.dispatchflow.liveops.application.api.StopArrivalFact.StopProgress;
import java.util.Objects;

/**
 * How far a route and one of its stops have come, read from Live Operations' own records whatever
 * the plan holds now (FR-354, FR-373). Once messages are built, Messaging translates both into the
 * {@code RouteProgress} and {@code StopProgress} its {@code StopMessages.onDeliveryChanged} takes,
 * for a stop the plan may no longer hold.
 *
 * <p>To Be Implemented.
 *
 * @param routeProgress how far the route has come
 * @param stopProgress how far the stop has come
 */
public record ProgressFact(RouteProgress routeProgress, StopProgress stopProgress) {

    /** Checks both parts are present. */
    public ProgressFact {
        Objects.requireNonNull(routeProgress, "routeProgress");
        Objects.requireNonNull(stopProgress, "stopProgress");
    }
}
