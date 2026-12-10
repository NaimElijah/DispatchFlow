package com.dispatchflow.planning.adapter.out.persistence;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link StoredMatrices} until #191's adapter keeps each plan's matrix and replaces it
 * (ADR-140 decision 10, ADR-187 decision 8). It keeps nothing and finds nothing, so every daily
 * solve asks the road network for its matrix, which costs a call and loses no result (ADR-052).
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class StoredMatricesStandIn implements StoredMatrices {

    @Override
    public void store(PlanId plan, JobId job, TravelMatrix matrix) {
        // No table keeps a matrix until #191 builds it, so a later solve builds its matrix again.
    }

    @Override
    public Optional<TravelMatrix> of(PlanId plan) {
        return Optional.empty();
    }

    @Override
    public Optional<TravelMatrix> matching(PlanId plan, List<GeoPoint> locations) {
        return Optional.empty();
    }

    @Override
    public int dropLocationsDatedBefore(DeliveryDate cutoff) {
        return 0;
    }
}
