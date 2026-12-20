package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The geocode cache's key, as JPA's {@code @IdClass} reads it: the cut address text and the provider
 * that answered. An id class keeps the two as plain attributes of {@link GeocodeCacheEntry}, so only
 * the address's column carries {@code @PersonalColumn}; an embedded key would mark the provider's
 * too. The address is personal data, so it prints redacted.
 */
final class GeocodeCacheKey implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private @Nullable String addressNorm;
    private @Nullable String provider;

    /** For Hibernate. */
    GeocodeCacheKey() {}

    /**
     * Creates the key.
     *
     * @param addressNorm the cut address text
     * @param provider the provider's name
     */
    GeocodeCacheKey(String addressNorm, String provider) {
        this.addressNorm = Objects.requireNonNull(addressNorm, "addressNorm");
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof GeocodeCacheKey that
                && Objects.equals(addressNorm, that.addressNorm)
                && Objects.equals(provider, that.provider);
    }

    @Override
    public int hashCode() {
        return Objects.hash(addressNorm, provider);
    }

    /**
     * A form that hides the address.
     *
     * @return {@code GeocodeCacheKey[redacted]}
     */
    @Override
    public String toString() {
        return "GeocodeCacheKey[redacted]";
    }
}
