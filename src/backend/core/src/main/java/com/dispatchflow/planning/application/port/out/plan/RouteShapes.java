package com.dispatchflow.planning.application.port.out.plan;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;

/**
 * The road network's line through a route's points, from OSRM's {@code route} service, so the map
 * draws each route along the roads rather than as straight lines (FR-24, TS §6.4).
 */
public interface RouteShapes {

    /**
     * The road line through the points, in order.
     *
     * @param waypoints the route's start depot, its stops in order and its end depot: at least two
     * @return the line along the roads, of at least two points
     * @throws IllegalArgumentException when there are fewer than two waypoints
     * @throws RoadNetworkUnavailable when the road network gives no line: it can't be reached, has no
     *     road between the points, or answers what can't be read
     */
    RouteShape along(List<GeoPoint> waypoints);
}
