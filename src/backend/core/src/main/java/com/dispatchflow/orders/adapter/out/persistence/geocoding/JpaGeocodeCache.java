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
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Keeps the geocode cache in {@code orders.geocode_cache}, keyed by the cut address text and the
 * provider (FR-13, ADR-085, ADR-173 decision 3).
 *
 * <p>The geocoder is called outside any transaction (ADR-129, as ADR-204 amends it), and this adapter
 * opens none of its own: each repository call runs in Spring Data's own short one. So a hit reads
 * the row in one transaction and writes its last use in another, and nothing here takes a lock.
 *
 * <p>Two runs of the geocoding job can look up one new address at once, for example for two
 * customers of one building. Both ask the provider and both store. The first answer stored is kept:
 * the second store finds it, or meets it on the key, and returns. {@link GeocodeCache#store} says
 * when the second answer replaces the first instead (ADR-204).
 *
 * <p>A store inside a caller's transaction would meet the key only at that commit, so it is
 * refused.
 */
@Component
class JpaGeocodeCache implements GeocodeCache {

    /** The table's primary key, whose violation means another run stored this key first. */
    static final String PRIMARY_KEY = "geocode_cache_pkey";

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
    public Optional<GeocodeMatch> findAndMarkUsed(GeocodeQuery query, String provider, Instant usedAt) {
        Optional<GeocodeCacheEntry> found = entries.findById(new GeocodeCacheKey(query.text(), provider));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        GeocodeCacheEntry entry = found.get();
        GeocodeMatch match = new GeocodeMatch(pointOf(entry), entry.quality());
        entry.markUsed(usedAt);
        entries.save(entry);
        return Optional.of(match);
    }

    @Override
    public void store(GeocodeQuery query, String provider, ProviderAnswer answer, Instant fetchedAt) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalTransactionStateException(
                    "GeocodeCache.store must run outside any transaction, so it meets another run's row on the key");
        }
        if (entries.findById(new GeocodeCacheKey(query.text(), provider)).isPresent()) {
            return;
        }
        GeoPoint at = answer.match().coordinates();
        try {
            insert(query, provider, answer, at, fetchedAt);
        } catch (DataIntegrityViolationException refused) {
            if (!violatesThePrimaryKey(refused)) {
                throw refused;
            }
        }
    }

    private void insert(GeocodeQuery query, String provider, ProviderAnswer answer, GeoPoint at, Instant fetchedAt) {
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

    /**
     * Whether the refusal is this table's key, which another run's row holds. Spring turns Hibernate's
     * {@link ConstraintViolationException} into a {@link DataIntegrityViolationException}, never a
     * {@code DuplicateKeyException}, so the constraint's name is read from the cause.
     */
    private static boolean violatesThePrimaryKey(DataIntegrityViolationException refused) {
        for (Throwable cause = refused.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return PRIMARY_KEY.equals(violation.getConstraintName());
            }
        }
        return false;
    }

    /** The row's point, rebuilt as stored state: one out of range is an incident, not a refusal. */
    private static GeoPoint pointOf(GeocodeCacheEntry entry) {
        return StoredStateInvalid.restoreOrThrow(GeoPoint.class, () -> GeoPoint.of(entry.lat(), entry.lon()));
    }
}
