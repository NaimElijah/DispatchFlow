package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.orders.application.port.out.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.GeocodeRequests;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Registering a customer against in-memory fakes and the real audit log (FR-08, FR-59, ADR-104):
 * the form's defaults are kept as sent, and a form without defaults takes the company's. A new
 * customer has no location until geocoding answers (FR-12).
 */
class RegisterCustomerTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T06:00:00Z");
    private static final long ID_PREFIX = 0x0190a5e200007000L;

    private static final ContactName NAME = ContactName.of("רות ישראלי");
    private static final PhoneNumber PHONE = PhoneNumber.parse("052-345-6780");
    private static final Address ADDRESS = Address.of("הנביאים 10, ירושלים");
    private static final OrderDefaults FORM_DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(8, 0), LocalTime.of(20, 0)), Optional.of(ServiceTime.ofSeconds(600)));
    private static final OrderDefaults COMPANY_DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final CompanyFacts FACTS = new CompanyFacts(
            "DispatchFlow",
            CompanyLanguage.HEBREW,
            LocalTime.of(9, 0),
            LocalTime.of(17, 0),
            Optional.of(java.time.Duration.ofMinutes(5)));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final Company company = () -> Optional.of(FACTS);
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private RegisterCustomer registerCustomer() {
        return new RegisterCustomer(
                customers,
                new NoGeocodeRequests(),
                company,
                new SequentialIds(ID_PREFIX),
                new FixedClock(NOW, TODAY),
                new AuditLogService(appended));
    }

    @Test
    void GivenAFormWithDefaults_WhenRegistered_ThenTheCustomerHasNoLocationAndTheFormsDefaults() {
        RegisterCustomer.Registered registered = registerCustomer()
                .register(
                        dispatcher,
                        new RegisterCustomer.Command(
                                NAME, PHONE, ADDRESS, Optional.empty(), Optional.of(FORM_DEFAULTS)));

        Customer stored = customers.get(registered.customer()).orElseThrow();
        assertThat(stored.orderDefaults()).isEqualTo(FORM_DEFAULTS);
        assertThat(stored.location()).isEqualTo(new Location.Missing());
        assertThat(registered.version()).isEqualTo(Version.of(0));
        assertThat(appended.records()).hasSize(1);
    }

    @Test
    void GivenAFormWithoutDefaults_WhenRegistered_ThenItTakesTheCompanysDefaults() {
        CustomerId id = registerCustomer()
                .register(
                        dispatcher,
                        new RegisterCustomer.Command(
                                NAME, PHONE, ADDRESS, DriverNote.of("קוד בניין 1234"), Optional.empty()))
                .customer();

        assertThat(customers.get(id).orElseThrow().orderDefaults()).isEqualTo(COMPANY_DEFAULTS);
    }

    /** A geocoding outbox that does nothing: #208 adds the call, and no test here reaches it. */
    private static final class NoGeocodeRequests implements GeocodeRequests {

        @Override
        public void request(CustomerId customer, NormalizedAddress address, Instant at) {
            // #208 writes the request; registering a customer writes none yet.
        }

        @Override
        public List<GeocodeRequest> due(Instant now, int max) {
            throw new UnsupportedOperationException("no test claims geocoding requests here");
        }

        @Override
        public void done(GeocodeRequest request) {
            throw new UnsupportedOperationException("no test finishes geocoding requests here");
        }

        @Override
        public int triedOn(LocalDate day) {
            throw new UnsupportedOperationException("no test counts geocoding tries here");
        }
    }
}
