package com.dispatchflow.orders.application.port.out.geocoding;

import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The geocoding outbox, in memory, for application tests. As in the JPA adapter, a request is due
 * when it was made no later than the claim's time and was never tried or was tried at least 15
 * minutes before (FR-64), the oldest first; a claim marks it tried and adds it to the Israel day's
 * count; {@link #delete} removes it. Unlike the adapter, it needs no transaction and takes no lock.
 * A test seeds a day's count with {@link #setTriesOn}, and reads what waits with {@link #waiting}.
 */
public final class InMemoryGeocodeRequests implements GeocodeRequests {

    private static final Duration RETRY_SPACING = Duration.ofMinutes(15);

    /** One request, with its last try. */
    private static final class Row {
        private final GeocodeRequest request;
        private Optional<Instant> triedAt = Optional.empty();

        private Row(GeocodeRequest request) {
            this.request = request;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Map<LocalDate, Integer> tried = new HashMap<>();

    /**
     * Seeds how many requests were claimed on a day.
     *
     * @param day the Israel day
     * @param count the count
     * @return this outbox
     */
    public InMemoryGeocodeRequests setTriesOn(LocalDate day, int count) {
        tried.put(day, count);
        return this;
    }

    /**
     * The requests still in the outbox, the oldest first.
     *
     * @return the requests
     */
    public List<GeocodeRequest> waiting() {
        return rows.stream().map(row -> row.request).toList();
    }

    @Override
    public void add(CustomerId customer, NormalizedAddress address, Instant at) {
        rows.add(new Row(new GeocodeRequest(customer, address, at)));
        rows.sort(Comparator.comparing(row -> row.request.requestedAt()));
    }

    @Override
    public List<GeocodeRequest> claimDue(Instant now, int max) {
        List<Row> claimed = rows.stream()
                .filter(row -> !row.request.requestedAt().isAfter(now))
                .filter(row -> row.triedAt.isEmpty() || !row.triedAt.get().isAfter(now.minus(RETRY_SPACING)))
                .limit(max)
                .toList();
        claimed.forEach(row -> row.triedAt = Optional.of(now));
        tried.merge(now.atZone(IsraelDateTime.ZONE).toLocalDate(), claimed.size(), Integer::sum);
        return claimed.stream().map(row -> row.request).toList();
    }

    @Override
    public void delete(GeocodeRequest request) {
        rows.removeIf(row -> row.request.equals(request));
    }

    @Override
    public int countTriesUnderLock(LocalDate day) {
        return tried.getOrDefault(day, 0);
    }
}
