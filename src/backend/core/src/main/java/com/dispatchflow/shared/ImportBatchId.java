package com.dispatchflow.shared;

import java.util.Objects;
import java.util.UUID;

/**
 * Names one import of an order file: it is previewed, and then confirmed, discarded or left to
 * expire. Confirming imports the valid rows and keeps the rejected rows' numbers and reasons (DL
 * §4.3, ADR-172).
 *
 * <p>A typed ID, so one kind of ID can't be passed for another (DL §3.3). The UUID's version is not
 * checked: {@code IdGenerator} makes version 7, and the domain only carries it.
 *
 * @param value the UUID
 */
public record ImportBatchId(UUID value) {

    /** Checks the UUID is present. */
    public ImportBatchId {
        Objects.requireNonNull(value, "value");
    }

    /**
     * Wraps a UUID.
     *
     * @param value the UUID
     * @return the ID
     */
    public static ImportBatchId of(UUID value) {
        return new ImportBatchId(value);
    }
}
