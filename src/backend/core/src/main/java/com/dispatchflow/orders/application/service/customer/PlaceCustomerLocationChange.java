package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link PlaceCustomerLocation}: it loads the customer, checks the version the
 * dispatcher saw, places the point inside the current service area, saves the customer and writes
 * the audit record of its success, all in one transaction (ADR-129, ADR-149).
 */
@Transactional
public class PlaceCustomerLocationChange {

    private static final String KIND = Customer.class.getSimpleName();

    private final CustomerRepository customers;
    private final ServiceAreas serviceAreas;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param customers where customers are kept
     * @param serviceAreas the company's service area
     * @param clock the time of the change, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public PlaceCustomerLocationChange(
            CustomerRepository customers, ServiceAreas serviceAreas, Clock clock, AuditLog auditLog) {
        this.customers = customers;
        this.serviceAreas = serviceAreas;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Places the location.
     *
     * @param actor the dispatcher
     * @param customer the customer
     * @param point the point placed on the map
     * @param expected the customer's version the dispatcher saw (BR-76)
     * @return the customer's version once saved, which its next change sends back
     * @throws NotFound when no customer has the ID
     * @throws StaleVersion when the customer changed since {@code expected}, or since it was loaded
     * @throws RuleViolation with {@code CustomerAnonymized}, {@code CustomerRetired} or {@code
     *     OutsideServiceArea} (FR-320), in that order
     */
    public Version apply(Actor actor, CustomerId customer, GeoPoint point, Version expected) {
        Customer loaded = customers.find(customer).orElseThrow(() -> new NotFound(KIND, customer.value()));
        StaleVersion.requireCurrent(KIND, customer.value(), loaded.version(), expected);
        loaded.placeLocation(point, serviceAreas.getCurrent());
        customers.save(loaded);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(customer)));
        return loaded.version();
    }
}
