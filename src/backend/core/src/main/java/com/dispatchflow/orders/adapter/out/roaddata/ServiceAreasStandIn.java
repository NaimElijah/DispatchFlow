package com.dispatchflow.orders.adapter.out.roaddata;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.orders.domain.ServiceArea;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link ServiceAreas} until the road-data adapter of #208 or #209, whichever merges
 * first, reads the service area the monthly build produces and replaces it (FR-320, ADR-140 decision
 * 10, ADR-187 decision 8). It is wired only because {@code ServiceAreaCheckService}, which a
 * re-optimization's request asks, takes it; that service's body still throws, and so does this.
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class ServiceAreasStandIn implements ServiceAreas {

    /** Why it throws, naming the tickets that build the service area. */
    static final String NOT_BUILT = "the service area is not built until #208 or #209";

    @Override
    public ServiceArea current() {
        throw new UnsupportedOperationException(NOT_BUILT);
    }
}
