package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link GeocodeCache} against a real PostgreSQL, called as the core calls it, as {@code app} and
 * outside any transaction (ADR-129): what a row stores, that a hit moves its last use, and that the
 * table refuses what it must. Each test uses invented addresses of its own, so the shared database
 * holds no clash.
 */
@IntegrationTest
class GeocodeCachePersistenceIT {

    private static final Instant FETCHED = Instant.parse("2026-12-20T08:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-21T09:30:00Z");
    private static final String ESRI = "esri";
    private static final String FAKE = "esri-fake";

    @Autowired
    private GeocodeCache cache;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    private static GeocodeQuery invented() {
        return new GeocodeQuery("רחוב הדוגמה " + UUID.randomUUID() + " עיר הדוגמה");
    }

    private static ProviderAnswer answer(MatchQuality quality, Double score) {
        return new ProviderAnswer(new GeocodeMatch(GeoPoint.of(31.25, 34.79), quality), "PointAddress", score);
    }

    private Map<String, Object> row(GeocodeQuery query, String provider) {
        return jdbc.sql("SELECT * FROM orders.geocode_cache WHERE address_norm = ? AND provider = ?")
                .params(query.text(), provider)
                .query()
                .singleRow();
    }

    @Test
    void GivenAStoredAnswer_WhenItsRowIsRead_ThenItHoldsThePointTheQualityAndEsrisTypeAndScore() {
        GeocodeQuery query = invented();

        cache.store(query, ESRI, answer(MatchQuality.EXACT, 99.4), FETCHED);

        Map<String, Object> stored = row(query, ESRI);
        assertThat(stored)
                .containsEntry("lat", 31.25)
                .containsEntry("lon", 34.79)
                .containsEntry("quality", "EXACT")
                .containsEntry("answer_type", "PointAddress")
                .containsEntry("answer_score", 99.4);
        assertThat(((java.sql.Timestamp) stored.get("fetched_at")).toInstant()).isEqualTo(FETCHED);
        assertThat(((java.sql.Timestamp) stored.get("last_used_at")).toInstant())
                .isEqualTo(FETCHED);
    }

    @Test
    void GivenAStoredAnswer_WhenFound_ThenTheMatchComesBackAndItsLastUseMoves() {
        GeocodeQuery query = invented();
        cache.store(query, ESRI, answer(MatchQuality.PARTIAL, 85.0), FETCHED);

        assertThat(cache.find(query, ESRI, LATER))
                .contains(new GeocodeMatch(GeoPoint.of(31.25, 34.79), MatchQuality.PARTIAL));
        assertThat(((java.sql.Timestamp) row(query, ESRI).get("last_used_at")).toInstant())
                .isEqualTo(LATER);
    }

    @Test
    void GivenAnAnswerWithNoScore_WhenStored_ThenItsScoreIsNull() {
        GeocodeQuery query = invented();

        cache.store(query, ESRI, answer(MatchQuality.EXACT, null), FETCHED);

        assertThat(row(query, ESRI).get("answer_score")).isNull();
    }

    @Test
    void GivenAnAnswerCachedFromTheFake_WhenLookingUpForTheRealEsri_ThenItIsNotFound() {
        GeocodeQuery query = invented();
        cache.store(query, FAKE, answer(MatchQuality.EXACT, 100.0), FETCHED);

        assertThat(cache.find(query, ESRI, LATER)).isEmpty();
        assertThat(cache.find(query, FAKE, LATER)).isPresent();
    }

    @Test
    void GivenNoRow_WhenFound_ThenNothingAndNoRowIsWritten() {
        GeocodeQuery query = invented();

        assertThat(cache.find(query, ESRI, LATER)).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM orders.geocode_cache WHERE address_norm = ?")
                        .param(query.text())
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenASecondAnswerForTheSameTextAndProvider_WhenStored_ThenItReplacesTheFirst() {
        GeocodeQuery query = invented();
        cache.store(query, ESRI, answer(MatchQuality.PARTIAL, 80.0), FETCHED);

        cache.store(query, ESRI, answer(MatchQuality.EXACT, 98.0), LATER);

        assertThat(row(query, ESRI)).containsEntry("quality", "EXACT").containsEntry("answer_score", 98.0);
    }

    @Test
    void GivenARowWhosePointIsOutOfRange_WhenFound_ThenTheStoredStateIsInvalid() {
        GeocodeQuery query = invented();
        cache.store(query, ESRI, answer(MatchQuality.EXACT, 99.0), FETCHED);
        owner.sql("ALTER TABLE orders.geocode_cache DROP CONSTRAINT geocode_cache_point_in_range")
                .update();
        try {
            owner.sql("UPDATE orders.geocode_cache SET lat = 95 WHERE address_norm = ?")
                    .param(query.text())
                    .update();

            assertThatThrownBy(() -> cache.find(query, ESRI, LATER)).isInstanceOf(StoredStateInvalid.class);
        } finally {
            owner.sql("DELETE FROM orders.geocode_cache WHERE address_norm = ?")
                    .param(query.text())
                    .update();
            owner.sql("ALTER TABLE orders.geocode_cache ADD CONSTRAINT geocode_cache_point_in_range"
                            + " CHECK (lat BETWEEN -90 AND 90 AND lon BETWEEN -180 AND 180)")
                    .update();
        }
    }

    @Test
    void GivenAQualityTheTableDoesntKnow_WhenWritten_ThenItIsRefused() {
        GeocodeQuery query = invented();

        assertThatThrownBy(() -> owner.sql("""
                                INSERT INTO orders.geocode_cache (address_norm, provider, lat, lon, quality,
                                    answer_type, fetched_at, last_used_at)
                                VALUES (?, 'esri', 31, 34, 'MAYBE', 'PointAddress', now(), now())
                                """).param(query.text()).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("geocode_cache_quality_known");
    }

    @Test
    void GivenALastUseBeforeTheFetch_WhenWritten_ThenItIsRefused() {
        GeocodeQuery query = invented();

        assertThatThrownBy(() -> owner.sql("""
                                INSERT INTO orders.geocode_cache (address_norm, provider, lat, lon, quality,
                                    answer_type, fetched_at, last_used_at)
                                VALUES (?, 'esri', 31, 34, 'EXACT', 'PointAddress', now(), now() - interval '1 day')
                                """).param(query.text()).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("geocode_cache_used_after_fetched");
    }
}
