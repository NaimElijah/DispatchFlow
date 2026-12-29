package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The geocoding outbox's key, as JPA's {@code @IdClass} reads it: the customer, its normalized
 * address and when the request was made, the natural key that names a request (ADR-204 decision
 * 2). It is an id class, as {@link GeocodeCacheKey} is, so the code keeps one style. The address is
 * personal data, so it prints redacted.
 */
final class GeocodeRequestKey implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private @Nullable UUID customerId;
    private @Nullable String addressNorm;
    private @Nullable Instant requestedAt;

    /** For Hibernate. */
    GeocodeRequestKey() {}

    /**
     * Creates the key.
     *
     * @param customerId the customer's UUID
     * @param addressNorm the normalized address's text
     * @param requestedAt when the request was made
     */
    GeocodeRequestKey(UUID customerId, String addressNorm, Instant requestedAt) {
        this.customerId = Objects.requireNonNull(customerId, "customerId");
        this.addressNorm = Objects.requireNonNull(addressNorm, "addressNorm");
        this.requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof GeocodeRequestKey that
                && Objects.equals(customerId, that.customerId)
                && Objects.equals(addressNorm, that.addressNorm)
                && Objects.equals(requestedAt, that.requestedAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(customerId, addressNorm, requestedAt);
    }

    /**
     * A form that hides the address.
     *
     * @return {@code GeocodeRequestKey[redacted]}
     */
    @Override
    public String toString() {
        return "GeocodeRequestKey[redacted]";
    }
}
