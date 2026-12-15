package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.TravelRows;
import com.dispatchflow.planning.application.port.out.TravelTimes;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link TravelTimes} until #178's OSRM adapter answers from the road network and
 * replaces it (ADR-140 decision 10, ADR-187 decision 8). Every call fails as the road network being
 * unreachable, so a solve on {@code just dev} fails as <em>road network unavailable</em> (FR-65)
 * instead of solving on made-up times: no straight-line adapter is built in main code (#197's
 * decision of 23 November). The tests and {@code just core-run} register their own fake, marked
 * primary, which takes its place there.
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class TravelTimesStandIn implements TravelTimes {

    /** Why every call fails, naming the ticket that wires the road network. */
    static final String NO_ROAD_NETWORK = "no road network is wired until #178's OSRM adapter";

    @Override
    public TravelMatrix between(List<GeoPoint> points) {
        throw new RoadNetworkUnavailable(NO_ROAD_NETWORK);
    }

    @Override
    public TravelRows from(List<GeoPoint> sources, List<GeoPoint> targets) {
        throw new RoadNetworkUnavailable(NO_ROAD_NETWORK);
    }
}
