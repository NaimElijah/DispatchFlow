package com.dispatchflow.orders.domain;

import jakarta.persistence.Embeddable;

/**
 * The columns one {@link RejectedRow} is stored in, a row of its {@link ImportBatch}'s rejected-row
 * table (ADR-127 decision 3, ADR-172). A rejected row has no ID of its own, so it is stored as this
 * embeddable: the row's number and its errors, the one {@link RowErrors} JSON column (ADR-127
 * decision 7). {@link #toRejectedRow()} builds the public record every caller sees. Only {@code
 * ImportBatch} and Hibernate make one, and Orders' read adapter selects it in JPQL to read a
 * confirmed import's rejected rows without loading its batch (ADR-178 decision 2).
 */
@Embeddable
public class StoredRejectedRow {

    private int rowNumber;

    private RowErrors errors;

    /** For Hibernate, which sets the fields from the stored row. */
    protected StoredRejectedRow() {}

    /**
     * Stores a rejected row.
     *
     * @param rejected the row's number and reasons
     */
    StoredRejectedRow(RejectedRow rejected) {
        this.rowNumber = rejected.rowNumber().value();
        this.errors = rejected.errors();
    }

    /**
     * The rejected row these columns store.
     *
     * @return the row's number and reasons
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored row number is below 2, or
     *     the stored errors are empty
     */
    public RejectedRow toRejectedRow() {
        return new RejectedRow(RowNumber.of(rowNumber), errors);
    }
}
