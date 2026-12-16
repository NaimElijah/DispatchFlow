package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyNotSetUp;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.GeocodeRequests;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * A dispatcher creates a customer (FR-08, FR-59): {@code Customer.register} with a new ID, its
 * defaults from the form or, when the form gives none, the company's (FR-125, ADR-104). The phone
 * arrives already checked and in E.164 form, because the web adapter builds the {@link
 * PhoneNumber} at the boundary (FR-377). The customer has no location until geocoding answers, so
 * the use case writes a geocoding request in the same transaction once geocoding is built (FR-12,
 * DL §6.1); until #208 builds that, {@link GeocodeRequests} stays injected and unused.
 *
 * <p>Like every changing call it writes its audit record in the transaction that stores the
 * customer (NFR-23, ADR-110). Nothing here refuses: the web adapter has already built every value,
 * so the use case changes one aggregate and records its success (ADR-063, ADR-149).
 */
@Transactional
public class RegisterCustomer {

    private final CustomerRepository customers;
    private final GeocodeRequests geocodeRequests;
    private final Company company;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the use case.
     *
     * @param customers where customers are kept
     * @param geocodeRequests the geocoding outbox
     * @param company Access's company profile, for the defaults a form leaves out
     * @param ids the source of the new customer's ID
     * @param clock the time of creation
     * @param auditLog the audit trail
     */
    public RegisterCustomer(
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
     * Registers the customer with its defaults, or the company's when the form gives none, and
     * records the success.
     *
     * @param actor the dispatcher
     * @param command what the form gives
     * @return the new customer's ID and the version its first entity tag carries
     * @throws CompanyNotSetUp when the form gives no defaults and no Admin has set the company
     *     profile up yet
     */
    public Registered register(Actor actor, Command command) {
        Instant now = clock.now();
        OrderDefaults defaults = command.defaults().orElseGet(this::companyDefaults);
        CustomerId id = CustomerId.of(ids.next());
        Customer customer = Customer.register(
                id, command.name(), command.phone(), command.address(), command.note(), defaults, now);
        customers.add(customer);
        auditLog.succeeded(actor.call(), now, List.of(AuditedRecord.of(id)));
        return new Registered(id, customer.version());
    }

    /**
     * A newly registered customer, with the version its first entity tag carries (BR-76, ADR-057,
     * ADR-157): a new customer is stored at version 0, which the 201's {@code ETag} sends and its
     * next change returns as {@code If-Match}.
     *
     * @param customer the new customer's ID
     * @param version the version it was stored at
     */
    public record Registered(CustomerId customer, Version version) {

        /** Checks both parts are present. */
        public Registered {
            Objects.requireNonNull(customer, "customer");
            Objects.requireNonNull(version, "version");
        }
    }

    /**
     * The company's default window and service time, for a form that sends none (FR-125, ADR-104).
     *
     * @return the company's defaults
     * @throws CompanyNotSetUp when no Admin has set the company profile up yet
     */
    private OrderDefaults companyDefaults() {
        CompanyFacts facts = company.profile().orElseThrow(CompanyNotSetUp::new);
        return new OrderDefaults(
                DailyWindow.of(facts.defaultWindowOpens(), facts.defaultWindowCloses()),
                facts.defaultServiceTime().map(duration -> ServiceTime.ofSeconds(duration.toSeconds())));
    }

    /**
     * What the customer form gives (FR-08, FR-59). It holds personal data, so it prints redacted.
     *
     * @param name the customer's name
     * @param phone its contact phone, in E.164 form (FR-377)
     * @param address its address as typed
     * @param note its standing notes for drivers, if any (FR-08)
     * @param defaults its default window and service time, or empty for the company's (FR-125)
     */
    public record Command(
            ContactName name,
            PhoneNumber phone,
            Address address,
            Optional<DriverNote> note,
            Optional<OrderDefaults> defaults)
            implements PersonalData {

        /** Checks every part is present, possibly empty. */
        public Command {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(phone, "phone");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(note, "note");
            Objects.requireNonNull(defaults, "defaults");
        }

        /**
         * A form that hides the customer's data.
         *
         * @return {@code Command[redacted]}
         */
        @Override
        public String toString() {
            return "Command[redacted]";
        }
    }
}
