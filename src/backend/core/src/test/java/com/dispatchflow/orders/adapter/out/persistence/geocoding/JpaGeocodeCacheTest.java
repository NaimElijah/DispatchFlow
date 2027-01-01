package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@link JpaGeocodeCache}'s handling of a refused insert and of an open transaction, against a fake
 * {@link GeocodeCacheEntries} that refuses every save. {@code GeocodeCachePersistenceIT} covers the
 * stored state against PostgreSQL.
 */
class JpaGeocodeCacheTest {

    private static final GeocodeQuery QUERY = new GeocodeQuery("רחוב הבדיקה 1 עיר הבדיקה");
    private static final String ESRI = "esri";
    private static final Instant FETCHED = Instant.parse("2026-12-21T08:00:00Z");
    private static final ProviderAnswer ANSWER =
            new ProviderAnswer(new GeocodeMatch(GeoPoint.of(31.25, 34.79), MatchQuality.EXACT), "PointAddress", 99.0);

    @AfterEach
    void closeTheTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    /** A repository that finds nothing and refuses every save on the named constraint. */
    private static GeocodeCacheEntries entriesRefusingSavesOn(String constraint) {
        return new GeocodeCacheEntries() {
            @Override
            public Optional<GeocodeCacheEntry> findById(GeocodeCacheKey key) {
                return Optional.empty();
            }

            @Override
            public GeocodeCacheEntry save(GeocodeCacheEntry entry) {
                throw new DataIntegrityViolationException(
                        "refused", new ConstraintViolationException("refused", new SQLException(), constraint));
            }
        };
    }

    @Test
    void GivenAnotherRunsRowOnTheKey_WhenStoring_ThenItReturns() {
        JpaGeocodeCache cache = new JpaGeocodeCache(entriesRefusingSavesOn(JpaGeocodeCache.PRIMARY_KEY));

        assertThatCode(() -> cache.store(QUERY, ESRI, ANSWER, FETCHED)).doesNotThrowAnyException();
    }

    @Test
    void GivenAnotherConstraintRefusesTheRow_WhenStoring_ThenTheRefusalIsRethrown() {
        JpaGeocodeCache cache = new JpaGeocodeCache(entriesRefusingSavesOn("geocode_cache_quality_known"));

        assertThatThrownBy(() -> cache.store(QUERY, ESRI, ANSWER, FETCHED))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void GivenAnOpenTransaction_WhenStoring_ThenItIsRefusedBeforeTheRowIsRead() {
        JpaGeocodeCache cache = new JpaGeocodeCache(entriesRefusingSavesOn(JpaGeocodeCache.PRIMARY_KEY));
        TransactionSynchronizationManager.setActualTransactionActive(true);

        assertThatThrownBy(() -> cache.store(QUERY, ESRI, ANSWER, FETCHED))
                .isInstanceOf(IllegalTransactionStateException.class)
                .hasMessageContaining("outside any transaction");
    }
}
