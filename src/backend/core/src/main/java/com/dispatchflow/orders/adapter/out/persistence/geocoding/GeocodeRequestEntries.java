package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The Spring Data interface behind {@link JpaGeocodeRequests}: the outbox's rows, and the native
 * statements of the day's count in {@code orders.geocode_tries} (ADR-204 decision 8). Each runs in
 * the caller's transaction.
 */
interface GeocodeRequestEntries extends Repository<GeocodeRequestEntry, GeocodeRequestKey> {

    /**
     * Inserts a request.
     *
     * @param entry the request
     * @return the managed row
     */
    GeocodeRequestEntry save(GeocodeRequestEntry entry);

    /**
     * Locks the due requests, the oldest first, skipping those another run holds, so two runs never
     * claim the same request. A request made after the run's {@code now} is left for the next run,
     * since a try before its request would break {@code geocode_request_tried_after_requested}.
     *
     * @param now the time of the run, the latest request it claims
     * @param triedBy the latest last try that is due again; a request never tried is always due
     * @param max the most rows to lock
     * @return the locked rows, oldest first
     */
    @Query(value = """
            SELECT * FROM orders.geocode_request
            WHERE requested_at <= :now AND (tried_at IS NULL OR tried_at <= :triedBy)
            ORDER BY requested_at, customer_id
            LIMIT :max
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<GeocodeRequestEntry> lockDue(Instant now, Instant triedBy, int max);

    /**
     * Deletes one request, named by its customer, its address and when it was made.
     *
     * @param customerId the customer's UUID
     * @param addressNorm the normalized address's text
     * @param requestedAt when the request was made
     * @return how many rows were deleted, 0 or 1
     */
    @Modifying
    @Query("""
            delete from GeocodeRequestEntry e
            where e.customerId = :customerId and e.addressNorm = :addressNorm and e.requestedAt = :requestedAt
            """)
    int deleteRequest(UUID customerId, String addressNorm, Instant requestedAt);

    /**
     * Takes an Israel day's cap lock for the caller's transaction, waiting for it, as Messaging's
     * daily cap does (ADR-127 decision 9). The day is bound as its ISO text, so the key doesn't
     * depend on the session's date style.
     *
     * @param day the day, as {@code yyyy-MM-dd}
     * @return 1, always: the call is made for its lock
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtext('orders:geocode-cap:' || :day))", nativeQuery = true)
    int lockDay(String day);

    /**
     * How many requests were claimed on a day.
     *
     * @param day the Israel day
     * @return the count, or empty when no request was claimed that day
     */
    @Query(value = "SELECT tried FROM orders.geocode_tries WHERE day = :day", nativeQuery = true)
    Optional<Integer> findTryCountOn(LocalDate day);

    /**
     * Adds claimed requests to a day's count, in one atomic statement.
     *
     * @param day the Israel day
     * @param tried how many were claimed
     * @return 1, the number of rows written
     */
    @Modifying
    @Query(value = """
            INSERT INTO orders.geocode_tries (day, tried) VALUES (:day, :tried)
            ON CONFLICT (day) DO UPDATE SET tried = orders.geocode_tries.tried + EXCLUDED.tried
            """, nativeQuery = true)
    int addTries(LocalDate day, int tried);
}
