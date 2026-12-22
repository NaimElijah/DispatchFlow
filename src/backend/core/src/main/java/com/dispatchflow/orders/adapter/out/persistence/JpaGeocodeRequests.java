package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import com.dispatchflow.shared.application.IdGenerator;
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
    private final IdGenerator ids;

    /**
     * Creates the adapter.
     *
     * @param entries the Spring Data interface
     * @param ids the source of each row's ID
     */
    JpaGeocodeRequests(GeocodeRequestEntries entries, IdGenerator ids) {
        this.entries = Objects.requireNonNull(entries, "entries");
        this.ids = Objects.requireNonNull(ids, "ids");
    }

    @Override
    public void request(CustomerId customer, NormalizedAddress address, Instant at) {
        entries.save(new GeocodeRequestEntry(ids.next(), customer.value(), address.text(), at));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Each row is rebuilt on its own. One that can't be, because its text is no longer in normal
     * form (a changed abbreviation table, say), is still marked tried but left out and not counted,
     * and logged at ERROR by its customer alone: one damaged row must not stop every other
     * customer's geocoding. It is logged again at each try until someone repairs or deletes it.
     */
    @Override
    public List<GeocodeRequest> due(Instant now, int max) {
        OpenTransaction.require("due");
        List<GeocodeRequestEntry> claimed = entries.lockDue(now.minus(RETRY_SPACING), max);
        claimed.forEach(entry -> entry.triedAt(now));
        List<GeocodeRequest> rebuilt = claimed.stream()
                .map(JpaGeocodeRequests::rebuilt)
                .flatMap(Optional::stream)
                .toList();
        if (!rebuilt.isEmpty()) {
            entries.addTries(israelDayOf(now), rebuilt.size());
        }
        return rebuilt;
    }

    @Override
    public void done(GeocodeRequest request) {
        entries.deleteRequest(request.customer().value(), request.address().text(), request.requestedAt());
    }

    /**
     * {@inheritDoc}
     *
     * <p>It first takes the day's lock for the caller's transaction, so a second claim counts the day
     * only after this one's tries are added and committed (ADR-127 decision 9).
     */
    @Override
    public int triedOn(LocalDate day) {
        OpenTransaction.require("triedOn");
        entries.lockDay(day.toString());
        return entries.triedOn(day).orElse(0);
    }

    private static LocalDate israelDayOf(Instant instant) {
        return instant.atZone(IsraelDateTime.ZONE).toLocalDate();
    }

    private static Optional<GeocodeRequest> rebuilt(GeocodeRequestEntry entry) {
        try {
            return Optional.of(new GeocodeRequest(
                    CustomerId.of(entry.customerId()),
                    NormalizedAddress.ofStored(entry.addressNorm()),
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
