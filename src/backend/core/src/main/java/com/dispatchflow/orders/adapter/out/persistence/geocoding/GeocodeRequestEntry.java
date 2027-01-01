package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import com.dispatchflow.shared.PersonalColumn;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One row of {@code orders.geocode_request}: a customer's address waiting in the geocoding outbox
 * (FR-12, FR-64, DL §12). It is an adapter table, not an aggregate (ADR-204): no events and no
 * version, and its key is its natural key, {@link GeocodeRequestKey}. Only the geocoding job
 * changes a row, by claiming it under {@code FOR UPDATE SKIP LOCKED} and deleting it, so no update
 * is ever lost. {@link JpaGeocodeRequests} rebuilds the address through {@code
 * NormalizedAddress.ofStored}, and logs and leaves out a row it can't rebuild.
 *
 * <p>The address is personal data (NFR-19), so its column carries {@link PersonalColumn} and the
 * data inventory lists it (ADR-181).
 */
@Entity
@Table(schema = "orders", name = "geocode_request")
@IdClass(GeocodeRequestKey.class)
class GeocodeRequestEntry {

    @Id
    @Column(name = "customer_id")
    private UUID customerId;

    @Id
    @PersonalColumn
    @Column(name = "address_norm")
    private String addressNorm;

    @Id
    @Column(name = "requested_at")
    private Instant requestedAt;

    @Column(name = "tried_at")
    private @Nullable Instant triedAt;

    /** For Hibernate, which sets the fields from the stored row. */
    protected GeocodeRequestEntry() {}

    /**
     * Creates a request no one has tried yet.
     *
     * @param customerId the customer to geocode
     * @param addressNorm its normalized address's text
     * @param requestedAt when the request was made
     */
    GeocodeRequestEntry(UUID customerId, String addressNorm, Instant requestedAt) {
        this.customerId = Objects.requireNonNull(customerId, "customerId");
        this.addressNorm = Objects.requireNonNull(addressNorm, "addressNorm");
        this.requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
    }

    /**
     * Records a try. The next try comes due 15 minutes after it (FR-64).
     *
     * @param at when the job claimed the request
     */
    void markTried(Instant at) {
        this.triedAt = Objects.requireNonNull(at, "at");
    }

    UUID customerId() {
        return customerId;
    }

    String normalizedAddress() {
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
