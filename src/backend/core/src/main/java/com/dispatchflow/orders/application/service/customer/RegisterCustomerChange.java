package com.dispatchflow.orders.application.service.customer;

import static com.dispatchflow.shared.RuleViolation.buildOrRefuseField;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer.Command;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer.ProposedDefaults;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link RegisterCustomer}: it builds the form's values, stores the customer and
 * writes the audit record of its success, all in one transaction (DL §6.1, TS §6.2, ADR-129,
 * ADR-149). The phone arrives as typed and becomes E.164 through {@link PhoneNumber#parse}
 * (FR-377). The customer has no location until geocoding answers or a dispatcher places one (FR-12,
 * FR-14), so the registration writes a geocoding request in this transaction, which commits with
 * the customer or not at all (DL §6.1 point 2), and the geocoding job answers it later.
 */
@Transactional
public class RegisterCustomerChange {

    private static final int SECONDS_PER_MINUTE = 60;

    private final CustomerRepository customers;
    private final GeocodeRequests geocodeRequests;
    private final Company company;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param customers where customers are kept
     * @param geocodeRequests the geocoding outbox
     * @param company Access's company profile, for the defaults a form leaves out
     * @param ids the source of the new customer's ID
     * @param clock the time of creation, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public RegisterCustomerChange(
            CustomerRepository customers,
            GeocodeRequests geocodeRequests,
            Company company,
            IdGenerator ids,
            Clock clock,
            AuditLog auditLog) {
        this.customers = customers;
        this.geocodeRequests = geocodeRequests;
        this.company = company;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Builds the form's values, registers the customer and records the success.
     *
     * @param actor the dispatcher
     * @param command what the form gives, as plain values
     * @return the new customer's ID and the version its first entity tag carries
     * @throws RuleViolation with the error for the value the domain refused: {@code
     *     BlankContactName}, {@code InvalidPhoneNumber}, {@code BlankAddress}, {@code
     *     InvalidDailyWindow}, {@code NonPositiveServiceTime}, {@code ServiceTimeTooLong} or a
     *     kernel text error. A refused text or phone names its field (ADR-215)
     */
    public RegisteredCustomer apply(Actor actor, Command command) {
        Instant now = clock.now();
        OrderDefaults defaults =
                command.defaults().map(RegisterCustomerChange::toOrderDefaults).orElseGet(this::companyDefaults);
        CustomerId id = CustomerId.of(ids.next());
        Customer customer = Customer.register(
                id,
                buildOrRefuseField("name", () -> ContactName.of(command.name())),
                buildOrRefuseField("phone", () -> PhoneNumber.parse(command.phone())),
                buildOrRefuseField("address", () -> Address.of(command.address())),
                buildOrRefuseField("note", () -> command.note().flatMap(DriverNote::of)),
                defaults,
                now);
        customers.add(customer);
        // A registered customer always has an address; only anonymization takes it away.
        geocodeRequests.add(id, customer.normalizedAddress().orElseThrow(), now);
        auditLog.recordSuccess(actor.callContext(), now, List.of(AuditedRecord.of(id)));
        return new RegisteredCustomer(id, customer.version());
    }

    /** The form's defaults, built from its plain values (FR-125). */
    private static OrderDefaults toOrderDefaults(ProposedDefaults defaults) {
        return new OrderDefaults(
                DailyWindow.of(defaults.windowStart(), defaults.windowEnd()),
                defaults.serviceTimeMinutes()
                        .map(minutes -> ServiceTime.ofSeconds((long) minutes * SECONDS_PER_MINUTE)));
    }

    /**
     * The company's default window and service time, for a form that sends none (FR-125, ADR-104).
     * A migration creates the one profile, so there is always one to read.
     *
     * @return the company's defaults
     */
    private OrderDefaults companyDefaults() {
        CompanyFacts facts = company.getProfile();
        return new OrderDefaults(
                DailyWindow.of(facts.defaultWindowOpens(), facts.defaultWindowCloses()),
                facts.defaultServiceTime().map(duration -> ServiceTime.ofSeconds(duration.toSeconds())));
    }
}
