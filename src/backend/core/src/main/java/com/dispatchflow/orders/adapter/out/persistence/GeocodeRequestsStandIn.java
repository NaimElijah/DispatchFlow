package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link GeocodeRequests} until #208 builds the geocoding outbox adapter and replaces
 * it (ADR-085, ADR-140 decision 10). It is wired because {@code RegisterCustomer} takes the port;
 * that use case keeps the request for #208 to add, so {@link #request} does nothing for now, and the
 * geocoding job that would claim requests is not built, so its reads are never called.
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class GeocodeRequestsStandIn implements GeocodeRequests {

    /** Why the geocoding job's reads throw, naming the ticket that builds the adapter. */
    private static final String NOT_BUILT = "the geocoding outbox is not built until #208";

    @Override
    public void request(CustomerId customer, NormalizedAddress address, Instant at) {
        // #208 replaces this stand-in and writes the request; until then a new customer writes none.
    }

    @Override
    public List<GeocodeRequest> due(Instant now, int max) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public void done(GeocodeRequest request) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public int triedOn(LocalDate day) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }
}
