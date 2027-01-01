package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactions of {@link GeocodeCustomers}, which hold none of its outside calls (ADR-129
 * decision 3): one claims the due requests, and each customer's answer is recorded in one of its
 * own, with an audit record when it changes the customer, so one stale save doesn't hold back the
 * rest. Two more check whether a request is still awaited, and delete one that isn't.
 */
@Transactional
public class GeocodeCustomersChange {

    /**
     * The most requests one run claims (ADR-213). The next run takes the rest 10 seconds later, a
     * restart loses at most this many of the day's tries, and 20 requests at the geocoder's and
     * OSRM's worst timeouts still end well inside the 15 minutes before a claimed request is due
     * again.
     */
    static final int REQUESTS_PER_RUN = 20;

    private final GeocodeRequests geocodeRequests;
    private final CustomerRepository customers;
    private final ServiceAreas serviceAreas;
    private final AuditLog auditLog;

    /**
     * Creates the job's transactions.
     *
     * @param geocodeRequests the geocoding outbox
     * @param customers where customers are kept
     * @param serviceAreas the company's service area, which a found point is checked against
     * @param auditLog the audit trail
     */
    public GeocodeCustomersChange(
            GeocodeRequests geocodeRequests,
            CustomerRepository customers,
            ServiceAreas serviceAreas,
            AuditLog auditLog) {
        this.geocodeRequests = geocodeRequests;
        this.customers = customers;
        this.serviceAreas = serviceAreas;
        this.auditLog = auditLog;
    }

    /**
     * Claims the requests whose next try is due, at most {@value #REQUESTS_PER_RUN} and at most
     * what is left of the Israel day's {@value GeocodeRequests#DAILY_LOOKUPS} lookups (NFR-135).
     * Each is marked tried at {@code now}, so a request the job doesn't finish comes due again
     * (FR-64).
     *
     * @param now the time of the job
     * @return the claimed requests, oldest first, none once the day's cap is reached, and the day
     *     when this claim found the cap reached or took its last lookup
     */
    public Claim claimDue(Instant now) {
        LocalDate today = IsraelDateTime.at(now).date().value();
        int left = GeocodeRequests.DAILY_LOOKUPS - geocodeRequests.countTriesUnderLock(today);
        if (left <= 0) {
            return new Claim(List.of(), Optional.of(today));
        }
        List<GeocodeRequest> claimed = geocodeRequests.claimDue(now, Math.min(left, REQUESTS_PER_RUN));
        return new Claim(claimed, claimed.size() >= left ? Optional.of(today) : Optional.empty());
    }

    /**
     * What one claim took.
     *
     * @param requests the claimed requests, oldest first
     * @param capReachedOn the Israel day whose {@value GeocodeRequests#DAILY_LOOKUPS} lookups are
     *     used up, when they are after this claim (NFR-135)
     */
    public record Claim(List<GeocodeRequest> requests, Optional<LocalDate> capReachedOn) {}

    /**
     * Records one request's answer: {@code Customer.recordGeocode} with the service area, which
     * flags the doubtful ones (FR-63), the customer's save with its audit record, and the request's
     * deletion. An answer for an address the customer no longer has, or for a customer whose
     * location was placed by hand, changes no customer and writes no audit record (BR-104, BR-13).
     *
     * @param request the claimed request
     * @param result the answer built from the geocoder's and the road network's, or {@code
     *     GeocodeResult.GaveUp} after 24 hours of retries (FR-64)
     * @param now the time of this change, which its audit record carries (NFR-93)
     * @param call the job's server step
     * @throws StaleVersion when the customer changed between its read and its save; the request
     *     stays, and comes due again
     */
    public void record(GeocodeRequest request, GeocodeResult result, Instant now, CallContext call) {
        CustomerId id = request.customer();
        Customer customer = getCustomer(id);
        if (customer.recordGeocode(result, serviceAreas.getCurrent())) {
            customers.save(customer);
            auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(id)));
        }
        geocodeRequests.delete(request);
    }

    /**
     * Whether a request's answer would still be recorded: the customer still has that address and
     * no hand-placed location (BR-104, BR-13). The job asks before the lookup, so no lookup is paid
     * for when its answer is already sure to be thrown away (ADR-200 decision 4 prices each
     * lookup).
     *
     * @param request the claimed request
     * @return {@code true} when the request is still worth a lookup
     */
    @Transactional(readOnly = true)
    public boolean isStillAwaited(GeocodeRequest request) {
        return getCustomer(request.customer()).awaitsGeocodeOf(request.address());
    }

    /**
     * Removes a request whose answer no longer matters, with no lookup and no change to the customer.
     *
     * @param request the claimed request
     */
    public void deleteRequest(GeocodeRequest request) {
        geocodeRequests.delete(request);
    }

    private Customer getCustomer(CustomerId id) {
        // The outbox's foreign key keeps the customer, and nothing deletes one.
        return customers
                .find(id)
                .orElseThrow(() -> new IllegalStateException(
                        "a geocoding request names customer " + id.value() + ", which is not stored"));
    }
}
