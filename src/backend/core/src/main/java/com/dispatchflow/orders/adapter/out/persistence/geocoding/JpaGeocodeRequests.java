package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Keeps the geocoding outbox in {@code orders.geocode_request}, and the day's count of claimed
 * requests in {@code orders.geocode_tries} (FR-12, FR-64, NFR-135, DL §12). Every method runs in
 * the caller's transaction: a request commits with its customer, and a claim holds its rows' locks
 * until the job's claiming transaction commits.
 *
 * <p>A day is Israel's ({@link IsraelDateTime#ZONE}), never the JVM's (ADR-088).
 */
@Component
class JpaGeocodeRequests implements GeocodeRequests {

    /** How long after its last try a request comes due again (FR-64). */
    static final Duration RETRY_SPACING = Duration.ofMinutes(15);

    private static final Logger log = LoggerFactory.getLogger(JpaGeocodeRequests.class);
    private static final String CUSTOMER = "customer";

    private final GeocodeRequestEntries entries;
    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param entries the Spring Data interface
     * @param entityManager the transaction-bound entity manager, which {@code add} persists through
     */
    JpaGeocodeRequests(GeocodeRequestEntries entries, EntityManager entityManager) {
        this.entries = Objects.requireNonNull(entries, "entries");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    /**
     * {@inheritDoc}
     *
     * <p>A request is always new, so it is persisted: Spring Data's {@code save} would first read
     * the row, since the entry has its key already and no version, one query per new customer of an
     * import (ADR-136).
     */
    @Override
    public void add(CustomerId customer, NormalizedAddress address, Instant at) {
        entityManager.persist(new GeocodeRequestEntry(customer.value(), address.text(), at));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Each row is rebuilt on its own. One that can't be, such as one whose text is no longer in
     * normal form (after a changed abbreviation table, say), is still marked tried but left out and
     * not counted, and logged at ERROR by its customer alone: one damaged row must not stop every
     * other customer's geocoding. It is logged again at each try until someone repairs or deletes
     * it.
     */
    @Override
    public List<GeocodeRequest> claimDue(Instant now, int max) {
        OpenTransaction.require("claimDue");
        List<GeocodeRequestEntry> claimed = entries.lockDue(now, now.minus(RETRY_SPACING), max);
        claimed.forEach(entry -> entry.markTried(now));
        List<GeocodeRequest> rebuilt = claimed.stream()
                .map(JpaGeocodeRequests::toRequestOrLogDamaged)
                .flatMap(Optional::stream)
                .toList();
        if (!rebuilt.isEmpty()) {
            entries.addTries(IsraelDateTime.at(now).date().value(), rebuilt.size());
        }
        return rebuilt;
    }

    @Override
    public void delete(GeocodeRequest request) {
        entries.deleteRequest(request.customer().value(), request.address().text(), request.requestedAt());
    }

    /**
     * {@inheritDoc}
     *
     * <p>It first takes the day's lock for the caller's transaction, so a second claim counts the day
     * only after this one's tries are added and committed (ADR-127 decision 9).
     */
    @Override
    public int countTriesUnderLock(LocalDate day) {
        OpenTransaction.require("countTriesUnderLock");
        entries.lockDay(day.toString());
        return entries.findTryCountOn(day).orElse(0);
    }

    private static Optional<GeocodeRequest> toRequestOrLogDamaged(GeocodeRequestEntry entry) {
        try {
            return Optional.of(new GeocodeRequest(
                    CustomerId.of(entry.customerId()),
                    NormalizedAddress.ofStored(entry.normalizedAddress()),
                    entry.requestedAt()));
        } catch (StoredStateInvalid damaged) {
            // Its subject and detail are value-free by contract, so the line may carry them.
            log.atError()
                    .addKeyValue(CUSTOMER, entry.customerId())
                    .addKeyValue("subject", damaged.subject())
                    .addKeyValue("detail", damaged.detail())
                    .log("A geocoding request could not be rebuilt and was left out of the claim");
            return Optional.empty();
        }
    }
}
