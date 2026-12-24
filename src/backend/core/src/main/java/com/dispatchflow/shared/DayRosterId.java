package com.dispatchflow.shared;

import java.util.Objects;
import java.util.UUID;

/**
 * Names one delivery date's roster, so an audit record can say which date's roster a change touched
 * (NFR-93, ADR-220). The date finds a roster and stays its identity; this is the key stored beside it
 * (ADR-127 decision 5).
 *
 * <p>A typed ID, so one kind of ID can't be passed for another (DL §3.3). The UUID's version is not
 * checked: {@code IdGenerator} makes version 7, and the domain only carries it.
 *
 * @param value the UUID
 */
public record DayRosterId(UUID value) {

    /** Checks the UUID is present. */
    public DayRosterId {
        Objects.requireNonNull(value, "value");
    }

    /**
     * Wraps a UUID.
     *
     * @param value the UUID
     * @return the ID
     */
    public static DayRosterId of(UUID value) {
        return new DayRosterId(value);
    }
}
