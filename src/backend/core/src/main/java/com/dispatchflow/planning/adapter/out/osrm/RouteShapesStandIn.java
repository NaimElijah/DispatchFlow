package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShape;
import com.dispatchflow.planning.application.port.out.plan.RouteShapes;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link RouteShapes} until #221's OSRM adapter draws the lines and replaces it
 * (ADR-140 decision 10, ADR-187 decision 8). Every call fails as the road network being unreachable,
 * so {@code getRouteShape} answers the 503 its contract declares, never a made-up line. It is asked
 * only for a route with stops, which no plan has until the fleet's facts are served: in production
 * #210, but already in the tests and under {@code just core-run}, where the seed stand-in serves them
 * (#113), beside the orders stored on the date (#211).
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class RouteShapesStandIn implements RouteShapes {

    /** Why every call fails, naming the ticket that draws the lines. */
    static final String NO_ROAD_NETWORK = "no road network is wired until #221's OSRM adapter";

    @Override
    public RouteShape along(List<GeoPoint> waypoints) {
        throw new RoadNetworkUnavailable(NO_ROAD_NETWORK);
    }
}
