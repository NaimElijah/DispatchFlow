package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher places a customer's location by hand, to fix a bad match or when geocoding found
 * none (FR-14, FR-218): {@code Customer.placeLocation}. Until the customer's address changes
 * (BR-104), the point wins over every later geocoding result (BR-13) and serves every future order
 * (FR-215). Placing it clears the address's flags (FR-217), and it must lie inside the service area
 * (FR-320). With no fallback geocoder in the Alpha, this is how every address geocoding missed gets
 * its location (ADR-173 decision 5).
 *
 * <p>{@link PlaceCustomerLocationChange} holds the transaction, which places the point, saves the
 * customer and writes the audit record of its success (ADR-129).
 *
 * <p>A refused attempt is recorded once the change has rolled back, in a transaction of its own,
 * through {@link Refusals}, naming the customer (NFR-23, ADR-110, ADR-149, ADR-150). A {@code
 * StaleVersion} is a race, which the call wrapper records (ADR-140 decision 6).
 */
public final class PlaceCustomerLocation {

    private final PlaceCustomerLocationChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the placing's transaction
     * @param auditLog the audit trail, which a refused attempt is recorded in
     * @param clock the time a refused attempt is recorded at
     */
    public PlaceCustomerLocation(PlaceCustomerLocationChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Places the location.
     *
     * @param actor the dispatcher
     * @param customer the customer
     * @param point the point placed on the map
     * @param expected the version the dispatcher changed, from the flagged list ({@code
     *     FlaggedCustomer}) or, once the customer's page is built, from that page ({@code
     *     CustomerView}) (BR-76)
     * @return the customer's version once saved, which the answer's entity tag carries
     * @throws NotFound when no customer has the ID, once its refused record is stored
     * @throws RuleViolation with {@code CustomerAnonymized}, {@code CustomerRetired} or {@code
     *     OutsideServiceArea} (FR-320), in that order, once its refused record is stored
     * @throws StaleVersion when the customer changed since {@code expected} or while it was being
     *     placed, unrecorded here
     */
    public Version place(Actor actor, CustomerId customer, GeoPoint point, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(customer)),
                () -> change.apply(actor, customer, point, expected));
    }
}
