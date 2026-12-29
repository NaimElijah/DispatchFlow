package com.dispatchflow.planning.adapter.out.persistence.matrix;

import com.dispatchflow.shared.PersonalColumn;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/**
 * One row of {@code planning.plan_matrix}: the travel matrix a plan's latest successful solve was
 * built with (ADR-052, ADR-231). It is an adapter table, not an aggregate (ADR-204): no events, no
 * load check of its own, and no version, since a lost store costs one call to OSRM at most.
 * Hibernate only reads it, so it is {@link Immutable}: {@link StoredMatrixRows#upsert} writes it in
 * one statement, and {@link JpaStoredMatrices} decodes and checks what it reads.
 *
 * <p>The list of locations holds customers' points, personal data (NFR-19), so its column carries
 * {@link PersonalColumn} and the data inventory lists it (ADR-181). The hash and the numbers stay
 * after retention drops the list (ADR-121 decision 8).
 */
@Entity
@Immutable
@Table(schema = "planning", name = "plan_matrix")
class StoredMatrix {

    @Id
    @Column(name = "plan_id")
    private UUID planId;

    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "locations_hash")
    private byte[] locationsHash;

    /** A JSON array of {@code [latitude, longitude]} pairs; null once retention drops it. */
    @PersonalColumn
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "locations")
    private @Nullable String locations;

    @Column(name = "seconds")
    private byte[] seconds;

    @Column(name = "metres")
    private byte[] metres;

    /** For Hibernate, which sets the fields from the stored row. */
    protected StoredMatrix() {}

    byte[] locationsHash() {
        return locationsHash.clone();
    }

    @Nullable
    String locations() {
        return locations;
    }

    byte[] seconds() {
        return seconds.clone();
    }

    byte[] metres() {
        return metres.clone();
    }

    /**
     * A form that hides the locations.
     *
     * @return {@code StoredMatrix[redacted]}
     */
    @Override
    public String toString() {
        return "StoredMatrix[redacted]";
    }
}
