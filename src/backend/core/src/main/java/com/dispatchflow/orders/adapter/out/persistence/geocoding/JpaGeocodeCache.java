package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Keeps the geocode cache in {@code orders.geocode_cache}, keyed by the cut address text and the
 * provider (FR-13, ADR-085, ADR-173 decision 3).
 *
 * <p>The geocoder is called outside any transaction (ADR-129), and this adapter opens none of its
 * own: each repository call runs in Spring Data's own short one. So a hit is one read and one write
 * of its last use, and nothing here takes a lock. Two lookups of one new address at once would both
 * ask the provider, and the second write would fail on the key; the geocoding job looks addresses up
 * one at a time, so that waits for a job that doesn't.
 */
@Component
class JpaGeocodeCache implements GeocodeCache {

    private final GeocodeCacheEntries entries;

    /**
     * Creates the adapter.
     *
     * @param entries the Spring Data interface
     */
    JpaGeocodeCache(GeocodeCacheEntries entries) {
        this.entries = Objects.requireNonNull(entries, "entries");
    }

    @Override
    public Optional<GeocodeMatch> find(GeocodeQuery query, String provider, Instant usedAt) {
        Optional<GeocodeCacheEntry> found = entries.findById(new GeocodeCacheKey(query.text(), provider));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        GeocodeCacheEntry entry = found.get();
        GeocodeMatch match = new GeocodeMatch(pointOf(entry), entry.quality());
        entry.usedAt(usedAt);
        entries.save(entry);
        return Optional.of(match);
    }

    @Override
    public void store(GeocodeQuery query, String provider, ProviderAnswer answer, Instant fetchedAt) {
        GeoPoint at = answer.match().at();
        entries.save(new GeocodeCacheEntry(
                query.text(),
                provider,
                at.latitude(),
                at.longitude(),
                answer.match().quality(),
                answer.answerType(),
                answer.answerScore(),
                fetchedAt));
    }

    /** The row's point, rebuilt as stored state: one out of range is an incident, not a refusal. */
    private static GeoPoint pointOf(GeocodeCacheEntry entry) {
        return StoredStateInvalid.whileRestoring(GeoPoint.class, () -> GeoPoint.of(entry.lat(), entry.lon()));
    }
}
