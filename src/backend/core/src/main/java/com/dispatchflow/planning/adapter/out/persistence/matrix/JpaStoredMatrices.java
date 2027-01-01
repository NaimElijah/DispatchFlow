package com.dispatchflow.planning.adapter.out.persistence.matrix;

import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.StoredStateInvalid;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Keeps each plan's travel matrix in {@code planning.plan_matrix}, one row per plan (BR-37,
 * ADR-052, ADR-231). A store is one native upsert in the caller's transaction, which leaves a row
 * over the same list as it is; a read loads the row and decodes it. {@link #findMatching} compares
 * the hash of the caller's list with the stored one, so it needs no stored list, which retention
 * drops (ADR-121 decision 8), and gives the rows the caller's locations. Stored numbers that {@code
 * findMatching} can't read are an ERROR in the log and no match: the road network can give them
 * again, and a damaged row must not end every later solve of its plan. {@link #of} throws {@link
 * StoredStateInvalid} for a damaged row instead.
 */
@Component
class JpaStoredMatrices implements StoredMatrices {

    private static final Logger log = LoggerFactory.getLogger(JpaStoredMatrices.class);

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
                MatrixCodec.toLocationsJson(matrix.locations()),
                MatrixCodec.deflate(matrix.seconds()),
                MatrixCodec.deflate(matrix.metres()));
    }

    @Override
    public Optional<TravelMatrix> of(PlanId plan) {
        return rows.findById(plan.value()).flatMap(row -> {
            String stored = row.locations();
            return stored == null ? Optional.empty() : Optional.of(matrixOf(row, MatrixCodec.parseLocations(stored)));
        });
    }

    @Override
    public Optional<TravelMatrix> findMatching(PlanId plan, List<GeoPoint> locations) {
        byte[] wanted = MatrixCodec.hash(locations);
        return rows.findById(plan.value())
                .filter(row -> MessageDigest.isEqual(row.locationsHash(), wanted))
                .flatMap(row -> readableMatrixOf(plan, row, locations));
    }

    private static Optional<TravelMatrix> readableMatrixOf(PlanId plan, StoredMatrix row, List<GeoPoint> locations) {
        try {
            return Optional.of(matrixOf(row, locations));
        } catch (StoredStateInvalid damaged) {
            // Its subject and detail are value-free by contract, so the line may carry them.
            log.atError()
                    .addKeyValue("plan", plan.value())
                    .addKeyValue("subject", damaged.subject())
                    .addKeyValue("detail", damaged.detail())
                    .log("A stored travel matrix could not be read, so the road network is asked again");
            return Optional.empty();
        }
    }

    /**
     * To Be Implemented.
     *
     * <p>Nothing calls it: the nightly retention run is not built either.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public int eraseLocationsDatedBefore(DeliveryDate cutoff) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    private static TravelMatrix matrixOf(StoredMatrix row, List<GeoPoint> locations) {
        int count = locations.size() * locations.size();
        return new TravelMatrix(
                locations, MatrixCodec.inflate(row.seconds(), count), MatrixCodec.inflate(row.metres(), count));
    }
}
