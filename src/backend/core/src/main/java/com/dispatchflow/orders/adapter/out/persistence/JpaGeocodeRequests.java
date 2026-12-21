package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import com.dispatchflow.shared.application.IdGenerator;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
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

    @Override
    public List<GeocodeRequest> due(Instant now, int max) {
        OpenTransaction.require("due");
        List<GeocodeRequestEntry> claimed = entries.lockDue(now.minus(RETRY_SPACING), max);
        if (claimed.isEmpty()) {
            return List.of();
        }
        claimed.forEach(entry -> entry.triedAt(now));
        entries.addTries(israelDayOf(now), claimed.size());
        return claimed.stream().map(JpaGeocodeRequests::requestOf).toList();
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

    private static GeocodeRequest requestOf(GeocodeRequestEntry entry) {
        return new GeocodeRequest(
                CustomerId.of(entry.customerId()),
                NormalizedAddress.ofStored(entry.addressNorm()),
                entry.requestedAt());
    }
}
