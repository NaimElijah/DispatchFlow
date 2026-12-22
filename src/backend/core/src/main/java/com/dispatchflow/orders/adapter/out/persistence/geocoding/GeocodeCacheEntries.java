package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/** The Spring Data interface behind {@link JpaGeocodeCache}: one row read, one row written. */
interface GeocodeCacheEntries extends Repository<GeocodeCacheEntry, GeocodeCacheKey> {

    /**
     * Loads a row.
     *
     * @param key the cut address text and the provider
     * @return the row, or empty
     */
    Optional<GeocodeCacheEntry> findById(GeocodeCacheKey key);

    /**
     * Inserts a row, or updates the row with its key.
     *
     * @param entry the row
     * @return the managed row
     */
    GeocodeCacheEntry save(GeocodeCacheEntry entry);
}
