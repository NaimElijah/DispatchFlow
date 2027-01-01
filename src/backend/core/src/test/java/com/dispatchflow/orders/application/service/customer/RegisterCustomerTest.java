package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer.Command;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer.ProposedDefaults;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Registering a customer against in-memory fakes and the real audit log (FR-08, FR-59, ADR-104,
 * ADR-149): the form's values are built in the transaction, the form's defaults are kept as sent, a
 * form without defaults takes the company's, success is recorded, and a refused value leaves a
 * refusal record and no customer. A new customer has no location yet, so its registration writes
 * one geocoding request (FR-12, DL §6.1).
 */
class RegisterCustomerTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T06:00:00Z");
    private static final long ID_PREFIX = 0x0190a5e200007000L;
    private static final CustomerId FIRST_CUSTOMER = CustomerId.of(SequentialIds.nth(ID_PREFIX, 1));

    private static final String NAME = "רות ישראלי";
    private static final String PHONE = "052-345-6780";
    private static final String ADDRESS = "הנביאים 10, ירושלים";
    private static final String NOTE = "קוד בניין 1234";
    private static final ProposedDefaults FORM_DEFAULTS =
            new ProposedDefaults(LocalTime.of(8, 0), LocalTime.of(20, 0), Optional.of(10));
    private static final OrderDefaults FORM_DEFAULTS_KEPT = new OrderDefaults(
            DailyWindow.of(LocalTime.of(8, 0), LocalTime.of(20, 0)), Optional.of(ServiceTime.ofSeconds(600)));
    private static final OrderDefaults COMPANY_DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final CompanyFacts FACTS = new CompanyFacts(
            "DispatchFlow",
            CompanyLanguage.HEBREW,
            LocalTime.of(9, 0),
            LocalTime.of(17, 0),
            Optional.of(Duration.ofMinutes(5)));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final InMemoryGeocodeRequests geocodeRequests = new InMemoryGeocodeRequests();

    private RegisterCustomer registerCustomer() {
        return registerCustomerUseCaseWith(() -> FACTS);
    }

    private RegisterCustomer registerCustomerUseCaseWith(Company company) {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        RegisterCustomerChange change = new RegisterCustomerChange(
                customers, geocodeRequests, company, new SequentialIds(ID_PREFIX), clock, auditLog);
        return new RegisterCustomer(change, auditLog, clock);
    }

    @Test
    void GivenAFormWithDefaultsAndANote_WhenRegistered_ThenTheCustomerIsStoredWithThemAndSuccessIsRecorded() {
        RegisteredCustomer registered = registerCustomer()
                .register(dispatcher, new Command(NAME, PHONE, ADDRESS, Optional.of(NOTE), Optional.of(FORM_DEFAULTS)));

        Customer stored = customers.find(registered.customer()).orElseThrow();
        assertThat(stored.orderDefaults()).isEqualTo(FORM_DEFAULTS_KEPT);
        assertThat(stored.note()).contains(DriverNote.of(NOTE).orElseThrow());
        assertThat(stored.location()).isEqualTo(new Location.Missing());
        assertThat(registered.version()).isEqualTo(Version.of(0));
        assertRecorded(AuditOutcome.succeeded(), List.of(NamedRecord.of(registered.customer())));
    }

    @Test
    void GivenAFormWithoutDefaults_WhenRegistered_ThenItTakesTheCompanysDefaults() {
        CustomerId id = registerCustomer()
                .register(dispatcher, new Command(NAME, PHONE, ADDRESS, Optional.of(NOTE), Optional.empty()))
                .customer();

        assertThat(customers.find(id).orElseThrow().orderDefaults()).isEqualTo(COMPANY_DEFAULTS);
    }

    /**
     * The company's default and a customer's are two types with one limit (BR-140), in modules whose
     * domains may not import each other. A lower limit on the customer's would refuse a default the
     * company allows, and with it every registration without defaults.
     */
    @Test
    void GivenACompanyDefaultOfExactlyADay_WhenRegisteredWithoutDefaults_ThenTheCustomerTakesIt() {
        CompanyFacts facts = new CompanyFacts(
                FACTS.name(),
                FACTS.language(),
                FACTS.defaultWindowOpens(),
                FACTS.defaultWindowCloses(),
                Optional.of(Duration.ofDays(1)));

        CustomerId id = registerCustomerUseCaseWith(() -> facts)
                .register(dispatcher, new Command(NAME, PHONE, ADDRESS, Optional.empty(), Optional.empty()))
                .customer();

        assertThat(customers.find(id).orElseThrow().orderDefaults().serviceTime())
                .contains(ServiceTime.ofSeconds(86_400));
    }

    @Test
    void GivenANewCustomer_WhenRegistered_ThenOneGeocodeRequestIsWrittenInItsTransaction() {
        CustomerId id = registerCustomer()
                .register(dispatcher, new Command(NAME, PHONE, ADDRESS, Optional.empty(), Optional.empty()))
                .customer();

        assertThat(geocodeRequests.waiting())
                .containsExactly(new GeocodeRequest(id, NormalizedAddress.of(Address.of(ADDRESS)), NOW));
    }

    @Test
    void GivenAnInvalidPhone_WhenRegistered_ThenInvalidPhoneNumberAndTheRefusalIsRecordedAndNoCustomer() {
        Command badPhone = new Command(NAME, "not-a-phone", ADDRESS, Optional.empty(), Optional.of(FORM_DEFAULTS));

        assertThatThrownBy(() -> registerCustomer().register(dispatcher, badPhone))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isInstanceOf(InvalidPhoneNumber.class));

        assertThat(customers.find(FIRST_CUSTOMER)).isEmpty();
        assertThat(geocodeRequests.waiting()).isEmpty();
        assertRecorded(AuditOutcome.refused(new InvalidPhoneNumber()), List.of());
    }

    private void assertRecorded(AuditOutcome outcome, List<NamedRecord> named) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(named);
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
