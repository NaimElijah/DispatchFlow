package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.shared.PersonalColumn;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One row of {@code orders.geocode_request}: a customer's address waiting in the geocoding outbox
 * (FR-12, FR-64, DL §12). It is an adapter table, not an aggregate (ADR-204): no events and no
 * version. Only the geocoding job changes a row, by claiming it under {@code FOR UPDATE SKIP LOCKED}
 * and deleting it, so no update is ever lost. {@link JpaGeocodeRequests} rebuilds the address
 * through {@code NormalizedAddress.ofStored}, so a damaged row is an incident, not a refusal.
 *
 * <p>The address is personal data (NFR-19), so its column carries {@link PersonalColumn} and the
 * data inventory lists it (ADR-181).
 */
@Entity
@Table(schema = "orders", name = "geocode_request")
class GeocodeRequestEntry {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "customer_id")
    private UUID customerId;

    @PersonalColumn
    @Column(name = "address_norm")
    private String addressNorm;

    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "tried_at")
    private @Nullable Instant triedAt;

    /** For Hibernate, which sets the fields from the stored row. */
    protected GeocodeRequestEntry() {}

    /**
     * Creates a request no one has tried yet.
     *
     * @param id the row's ID
     * @param customerId the customer to geocode
     * @param addressNorm its normalized address's text
     * @param requestedAt when the request was made
     */
    GeocodeRequestEntry(UUID id, UUID customerId, String addressNorm, Instant requestedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.customerId = Objects.requireNonNull(customerId, "customerId");
        this.addressNorm = Objects.requireNonNull(addressNorm, "addressNorm");
        this.requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
    }

    /**
     * Records a try, from which the next comes due (FR-64).
     *
     * @param at when the job claimed the request
     */
    void triedAt(Instant at) {
        this.triedAt = Objects.requireNonNull(at, "at");
    }

    UUID customerId() {
        return customerId;
    }

    String addressNorm() {
        return addressNorm;
    }

    Instant requestedAt() {
        return requestedAt;
    }

    /**
     * A form that hides the address.
     *
     * @return {@code GeocodeRequestEntry[redacted]}
     */
    @Override
    public String toString() {
        return "GeocodeRequestEntry[redacted]";
    }
}
