package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.PersonalColumn;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One row of {@code orders.geocode_cache}: a provider's answer for one cut address text (ADR-085,
 * ADR-173 decision 3). It is an adapter table, not an aggregate (ADR-204): no events, no load check
 * of its own, and no version, since a lost update of its last use costs one lookup at most. {@link
 * JpaGeocodeCache} rebuilds the point through {@code StoredStateInvalid}, so a damaged row is an
 * incident, not a refusal.
 *
 * <p>The address and the point are personal data (NFR-19), so their columns carry {@link
 * PersonalColumn} and the data inventory lists them (ADR-181).
 */
@Entity
@Table(schema = "orders", name = "geocode_cache")
@IdClass(GeocodeCacheKey.class)
class GeocodeCacheEntry {

    @Id
    @PersonalColumn
    @Column(name = "address_norm")
    private String addressNorm;

    @Id
    @Column(name = "provider")
    private String provider;

    @PersonalColumn
    @Column(name = "lat")
    private double lat;

    @PersonalColumn
    @Column(name = "lon")
    private double lon;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality")
    private MatchQuality quality;

    @Column(name = "answer_type")
    private String answerType;

    @Column(name = "answer_score")
    private @Nullable Double answerScore;

    @Column(name = "fetched_at")
    private Instant fetchedAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    /** For Hibernate, which sets the fields from the stored row. */
    protected GeocodeCacheEntry() {}

    /**
     * Creates a row for a provider's answer, first used when it is fetched.
     *
     * @param addressNorm the cut address text
     * @param provider the provider's name
     * @param lat the point's latitude
     * @param lon the point's longitude
     * @param quality our match quality
     * @param answerType the provider's own kind of answer
     * @param answerScore the provider's score, or null when it gives none
     * @param fetchedAt when the provider answered
     */
    GeocodeCacheEntry(
            String addressNorm,
            String provider,
            double lat,
            double lon,
            MatchQuality quality,
            String answerType,
            @Nullable Double answerScore,
            Instant fetchedAt) {
        this.addressNorm = Objects.requireNonNull(addressNorm, "addressNorm");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.lat = lat;
        this.lon = lon;
        this.quality = Objects.requireNonNull(quality, "quality");
        this.answerType = Objects.requireNonNull(answerType, "answerType");
        this.answerScore = answerScore;
        this.fetchedAt = Objects.requireNonNull(fetchedAt, "fetchedAt");
        this.lastUsedAt = fetchedAt;
    }

    /**
     * Records a lookup's use of the row, so a row still in use is kept (NFR-259). A use at an
     * earlier time never moves the last use back.
     *
     * @param usedAt when the lookup was made
     */
    void markUsed(Instant usedAt) {
        if (usedAt.isAfter(lastUsedAt)) {
            lastUsedAt = usedAt;
        }
    }

    double lat() {
        return lat;
    }

    double lon() {
        return lon;
    }

    MatchQuality quality() {
        return quality;
    }

    String answerType() {
        return answerType;
    }

    @Nullable
    Double answerScore() {
        return answerScore;
    }

    Instant fetchedAt() {
        return fetchedAt;
    }

    Instant lastUsedAt() {
        return lastUsedAt;
    }

    /**
     * A form that hides the address and the point.
     *
     * @return {@code GeocodeCacheEntry[redacted]}
     */
    @Override
    public String toString() {
        return "GeocodeCacheEntry[redacted]";
    }
}
