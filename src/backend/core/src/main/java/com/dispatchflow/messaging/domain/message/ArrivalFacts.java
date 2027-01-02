package com.dispatchflow.messaging.domain.message;

import com.dispatchflow.messaging.domain.ProjectedArrival;
import java.util.Objects;

/**
 * What Messaging's minute job, once messages are built, knows about a stop when it judges the
 * stop's projected arrival (FR-352, FR-353, DL §10.3).
 *
 * @param routeProgress how far the stop's route has come
 * @param previousStop the stop before it in plan order
 * @param stopProgress how far the stop itself has come
 * @param arrival the stop's projected arrival; "arriving soon" and "time changed" need one carried
 *     forward (ADR-114)
 */
public record ArrivalFacts(
        RouteProgress routeProgress, PreviousStop previousStop, StopProgress stopProgress, ProjectedArrival arrival) {

    /** The stop before this one in plan order (FR-352). */
    public enum PreviousStop {
        /** This stop is the route's first. */
        NONE,
        /** The stop before has an outcome. */
        HAS_OUTCOME,
        /** The stop before has no outcome yet. */
        NO_OUTCOME
    }

    /** Checks every part is present. */
    public ArrivalFacts {
        Objects.requireNonNull(routeProgress, "routeProgress");
        Objects.requireNonNull(previousStop, "previousStop");
        Objects.requireNonNull(stopProgress, "stopProgress");
        Objects.requireNonNull(arrival, "arrival");
    }
}
