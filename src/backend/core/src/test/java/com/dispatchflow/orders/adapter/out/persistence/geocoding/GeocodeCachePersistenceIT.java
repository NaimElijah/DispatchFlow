package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link GeocodeCache} against a real PostgreSQL, called as the core calls it, as {@code app} and
 * outside any transaction (ADR-129): what a row stores, that a hit moves its last use, that the
 * first answer stored is kept, that one provider's answer isn't served for another, and that the
 * table refuses what it must. Each test uses invented addresses of its own, so the shared database
 * holds no clash.
 */
@IntegrationTest
class GeocodeCachePersistenceIT {

    private static final Instant FETCHED = Instant.parse("2026-12-20T08:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-21T09:30:00Z");
    private static final String ESRI = "esri";
    private static final String FAKE = "esri-fake";
    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private GeocodeCache cache;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private Transactions transactions;

    private static GeocodeQuery inventedQuery() {
        return new GeocodeQuery("רחוב הדוגמה " + UUID.randomUUID() + " עיר הדוגמה");
    }

    private static ProviderAnswer answer(MatchQuality quality, Double score) {
        return new ProviderAnswer(new GeocodeMatch(GeoPoint.of(31.25, 34.79), quality), "PointAddress", score);
    }

    private Map<String, Object> cacheRow(GeocodeQuery query, String provider) {
        return jdbc.sql("SELECT * FROM orders.geocode_cache WHERE address_norm = ? AND provider = ?")
                .params(query.text(), provider)
                .query()
                .singleRow();
    }

    @Test
    void GivenAStoredAnswer_WhenItsRowIsRead_ThenItHoldsThePointTheQualityAndEsrisTypeAndScore() {
        GeocodeQuery query = inventedQuery();

        cache.store(query, ESRI, answer(MatchQuality.EXACT, 99.4), FETCHED);

        Map<String, Object> stored = cacheRow(query, ESRI);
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
        GeocodeQuery query = inventedQuery();
        cache.store(query, ESRI, answer(MatchQuality.PARTIAL, 85.0), FETCHED);

        assertThat(cache.findAndMarkUsed(query, ESRI, LATER))
                .contains(new GeocodeMatch(GeoPoint.of(31.25, 34.79), MatchQuality.PARTIAL));
        assertThat(((java.sql.Timestamp) cacheRow(query, ESRI).get("last_used_at")).toInstant())
                .isEqualTo(LATER);
    }

    @Test
    void GivenAStoredAnswer_WhenFoundWithAnEarlierTime_ThenItsLastUseDoesNotMoveBack() {
        GeocodeQuery query = inventedQuery();
        cache.store(query, ESRI, answer(MatchQuality.EXACT, 99.0), FETCHED);
        cache.findAndMarkUsed(query, ESRI, LATER);

        // Between the fetch and the last use: a guard that compared with the fetch would move it.
        cache.findAndMarkUsed(
                query, ESRI, FETCHED.plus(Duration.between(FETCHED, LATER).dividedBy(2)));

        assertThat(((java.sql.Timestamp) cacheRow(query, ESRI).get("last_used_at")).toInstant())
                .isEqualTo(LATER);
    }

    @Test
    void GivenAnAnswerWithNoScore_WhenStored_ThenItsScoreIsNull() {
        GeocodeQuery query = inventedQuery();

        cache.store(query, ESRI, answer(MatchQuality.EXACT, null), FETCHED);

        assertThat(cacheRow(query, ESRI).get("answer_score")).isNull();
    }

    @Test
    void GivenAnAnswerCachedFromTheFake_WhenLookingUpForTheRealEsri_ThenItIsNotFound() {
        GeocodeQuery query = inventedQuery();
        cache.store(query, FAKE, answer(MatchQuality.EXACT, 100.0), FETCHED);

        assertThat(cache.findAndMarkUsed(query, ESRI, LATER)).isEmpty();
        assertThat(cache.findAndMarkUsed(query, FAKE, LATER)).isPresent();
    }

    @Test
    void GivenNoRow_WhenFound_ThenNothingAndNoRowIsWritten() {
        GeocodeQuery query = inventedQuery();

        assertThat(cache.findAndMarkUsed(query, ESRI, LATER)).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM orders.geocode_cache WHERE address_norm = ?")
                        .param(query.text())
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenASecondAnswerForTheSameTextAndProvider_WhenStored_ThenTheFirstIsKept() {
        GeocodeQuery query = inventedQuery();
        cache.store(query, ESRI, answer(MatchQuality.PARTIAL, 80.0), FETCHED);

        cache.store(query, ESRI, answer(MatchQuality.EXACT, 98.0), LATER);

        assertThat(cacheRow(query, ESRI)).containsEntry("quality", "PARTIAL").containsEntry("answer_score", 80.0);
    }

    @Test
    void GivenAnotherRunStoringTheSameKey_WhenItCommitsWhileThisStoreWaits_ThenThisStoreReturnsAndTheFirstAnswerStays()
            throws Exception {
        GeocodeQuery query = inventedQuery();
        try (ExecutorService secondRun = Executors.newSingleThreadExecutor()) {
            Future<?> waiting = transactions.inTransaction(() -> {
                jdbc.sql("""
                                INSERT INTO orders.geocode_cache (address_norm, provider, lat, lon, quality,
                                    answer_type, answer_score, fetched_at, last_used_at)
                                VALUES (?, 'esri', 31.25, 34.79, 'EXACT', 'PointAddress', 99.0, now(), now())
                                """).param(query.text()).update();
                Future<?> store =
                        secondRun.submit(() -> cache.store(query, ESRI, answer(MatchQuality.PARTIAL, 80.0), LATER));
                awaitASessionBlockedByThisOne();
                return store;
            });

            waiting.get(WAIT.toSeconds(), TimeUnit.SECONDS);
        }

        assertThat(cacheRow(query, ESRI)).containsEntry("quality", "EXACT").containsEntry("answer_score", 99.0);
    }

    @Test
    void GivenAPointOutOfRange_WhenWritten_ThenItIsRefused() {
        GeocodeQuery query = inventedQuery();

        assertThatThrownBy(() -> owner.sql("""
                                INSERT INTO orders.geocode_cache (address_norm, provider, lat, lon, quality,
                                    answer_type, fetched_at, last_used_at)
                                VALUES (?, 'esri', 31, 181, 'EXACT', 'PointAddress', now(), now())
                                """).param(query.text()).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("geocode_cache_point_in_range");
    }

    @Test
    void GivenAQualityTheTableDoesntKnow_WhenWritten_ThenItIsRefused() {
        GeocodeQuery query = inventedQuery();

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
        GeocodeQuery query = inventedQuery();

        assertThatThrownBy(() -> owner.sql("""
                                INSERT INTO orders.geocode_cache (address_norm, provider, lat, lon, quality,
                                    answer_type, fetched_at, last_used_at)
                                VALUES (?, 'esri', 31, 34, 'EXACT', 'PointAddress', now(), now() - interval '1 day')
                                """).param(query.text()).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("geocode_cache_used_after_fetched");
    }

    /** Waits a bounded time, polling, until another session waits for a lock this one holds. */
    private void awaitASessionBlockedByThisOne() {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (countSessionsBlockedByThisOne() == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no session waited for the cache's key within " + WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Read from {@code pg_locks}, which shows the locks as they are, even inside one transaction. */
    private int countSessionsBlockedByThisOne() {
        return jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid))
                        """).query(Integer.class).single();
    }
}
