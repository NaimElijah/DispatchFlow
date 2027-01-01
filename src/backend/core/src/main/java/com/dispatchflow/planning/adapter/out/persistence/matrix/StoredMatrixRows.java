package com.dispatchflow.planning.adapter.out.persistence.matrix;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The Spring Data interface behind {@link JpaStoredMatrices}: one row read, one row written. */
interface StoredMatrixRows extends Repository<StoredMatrix, UUID> {

    /**
     * Loads a plan's row.
     *
     * @param plan the plan's ID
     * @return the row, or empty when no successful solve of the plan has stored one
     */
    Optional<StoredMatrix> findById(UUID plan);

    /**
     * Adds the plan's row, or replaces it when its list's hash differs, in one atomic statement, so
     * two stores for one plan never meet on the key. Hibernate flushes the session before a native
     * statement, so the caller's job is saved first (ADR-128).
     *
     * @param plan the plan's ID
     * @param job the job that built the matrix
     * @param hash the SHA-256 of the list of locations
     * @param locations the list as JSON text
     * @param seconds the deflated seconds
     * @param metres the deflated metres
     * @return 1 when the row was added or replaced, 0 when it held this list already
     */
    @Modifying
    @Query(value = """
            INSERT INTO planning.plan_matrix (plan_id, job_id, locations_hash, locations, seconds, metres)
            VALUES (:plan, :job, :hash, CAST(:locations AS jsonb), :seconds, :metres)
            ON CONFLICT (plan_id) DO UPDATE SET
                job_id = EXCLUDED.job_id,
                locations_hash = EXCLUDED.locations_hash,
                locations = EXCLUDED.locations,
                seconds = EXCLUDED.seconds,
                metres = EXCLUDED.metres
            WHERE planning.plan_matrix.locations_hash <> EXCLUDED.locations_hash
            """, nativeQuery = true)
    int upsert(UUID plan, UUID job, byte[] hash, String locations, byte[] seconds, byte[] metres);
}
