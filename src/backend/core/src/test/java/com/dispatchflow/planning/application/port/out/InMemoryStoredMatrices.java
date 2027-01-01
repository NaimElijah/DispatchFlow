package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link StoredMatrices} in memory: one matrix per plan, which a store replaces, matched by its exact
 * list of locations as the adapter matches it by the list's hash (ADR-052). It keeps each store, in
 * order, for a test to read.
 */
public final class InMemoryStoredMatrices implements StoredMatrices {

    private final Map<PlanId, TravelMatrix> byPlan = new HashMap<>();
    private final List<Stored> stored = new ArrayList<>();

    /**
     * One call of {@link #store}.
     *
     * @param plan the plan
     * @param job the job whose success stored it
     * @param matrix the matrix
     */
    public record Stored(PlanId plan, JobId job, TravelMatrix matrix) {}

    /**
     * Gives a plan a stored matrix, as an earlier solve would have.
     *
     * @param plan the plan
     * @param matrix its matrix
     * @return this store
     */
    public InMemoryStoredMatrices addSaved(PlanId plan, TravelMatrix matrix) {
        byPlan.put(plan, matrix);
        return this;
    }

    /**
     * Each call of {@link #store}.
     *
     * @return the stores, in the order made
     */
    public List<Stored> stored() {
        return List.copyOf(stored);
    }

    @Override
    public void store(PlanId plan, JobId job, TravelMatrix matrix) {
        stored.add(new Stored(plan, job, matrix));
        byPlan.put(plan, matrix);
    }

    @Override
    public Optional<TravelMatrix> of(PlanId plan) {
        return Optional.ofNullable(byPlan.get(plan));
    }

    @Override
    public Optional<TravelMatrix> findMatching(PlanId plan, List<GeoPoint> locations) {
        return of(plan).filter(matrix -> matrix.locations().equals(locations));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public int eraseLocationsDatedBefore(DeliveryDate cutoff) {
        throw new UnsupportedOperationException("no test runs retention on the stored matrices yet");
    }
}
