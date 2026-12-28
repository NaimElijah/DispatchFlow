package com.dispatchflow.planning.adapter.out.persistence.matrix;

import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Keeps each plan's travel matrix in {@code planning.plan_matrix}, one row per plan (BR-37, ADR-052,
 * ADR-231). A store is one native upsert in the caller's transaction, which leaves a row over the
 * same list as it is; a read loads the row and decodes it. {@link #matching} compares the hash of
 * the caller's list with the stored one, so it answers after retention drops the stored list
 * (ADR-121 decision 8), and gives the rows the caller's locations.
 */
@Component
class JpaStoredMatrices implements StoredMatrices {

    private final StoredMatrixRows rows;

    /**
     * Creates the adapter.
     *
     * @param rows the Spring Data interface
     */
    JpaStoredMatrices(StoredMatrixRows rows) {
        this.rows = Objects.requireNonNull(rows, "rows");
    }

    @Override
    public void store(PlanId plan, JobId job, TravelMatrix matrix) {
        rows.upsert(
                plan.value(),
                job.value(),
                MatrixCodec.hash(matrix.locations()),
                MatrixCodec.locationsJson(matrix.locations()),
                MatrixCodec.deflate(matrix.seconds()),
                MatrixCodec.deflate(matrix.metres()));
    }

    @Override
    public Optional<TravelMatrix> of(PlanId plan) {
        return rows.findById(plan.value()).flatMap(row -> {
            String stored = row.locations();
            return stored == null ? Optional.empty() : Optional.of(matrixOf(row, MatrixCodec.locations(stored)));
        });
    }

    @Override
    public Optional<TravelMatrix> matching(PlanId plan, List<GeoPoint> locations) {
        byte[] wanted = MatrixCodec.hash(locations);
        return rows.findById(plan.value())
                .filter(row -> MessageDigest.isEqual(row.locationsHash(), wanted))
                .map(row -> matrixOf(row, locations));
    }

    /**
     * Not built yet: retention isn't in the Alpha, so nothing calls it.
     *
     * @throws UnsupportedOperationException always, until the nightly retention run builds it
     */
    @Override
    public int dropLocationsDatedBefore(DeliveryDate cutoff) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    private static TravelMatrix matrixOf(StoredMatrix row, List<GeoPoint> locations) {
        int count = locations.size() * locations.size();
        return new TravelMatrix(
                locations, MatrixCodec.inflate(row.seconds(), count), MatrixCodec.inflate(row.metres(), count));
    }
}
