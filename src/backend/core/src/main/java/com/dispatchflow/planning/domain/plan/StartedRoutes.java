package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.util.List;

/**
 * Which routes of a published plan have started and which of its stops are reported, which
 * cancelling the plan judges (FR-336). Once cancelling is built, Live Operations answers them
 * through {@code ExecutionFacts}. A stop recorded on a driver's behalf starts no route, so both
 * lists count.
 *
 * @param startedRoutes the routes that have started
 * @param reportedStops the stops that have a report
 */
public record StartedRoutes(List<RouteId> startedRoutes, List<StopId> reportedStops) {

    /** Copies the lists. */
    public StartedRoutes {
        startedRoutes = List.copyOf(startedRoutes);
        reportedStops = List.copyOf(reportedStops);
    }

    /**
     * Returns the value for a plan with no started route and no reported stop.
     *
     * @return the value
     */
    public static StartedRoutes none() {
        return new StartedRoutes(List.of(), List.of());
    }
}
