package com.dispatchflow.fleet.application.service.driver;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.application.port.out.InMemoryDriverRepository;
import com.dispatchflow.fleet.domain.FleetError.BlankDriverName;
import com.dispatchflow.fleet.domain.FleetError.DriverAlreadyRegistered;
import com.dispatchflow.fleet.domain.FleetError.InvalidShift;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverDescription;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Registering a driver (FR-06, FR-132, FR-189), against in-memory fakes of Fleet's driver repository
 * and Access's accounts, and the real audit log over an in-memory store: a driver is stored with
 * their defaults, and a refusal is recorded, names the account and stores nothing.
 */
class RegisterDriverTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final AccountId ACCOUNT = AccountId.of(UUID.fromString("0190a5e2-0000-7000-b000-000000000011"));
    private static final VehicleId VEHICLE = FleetRegisterBuilder.vehicleId(1);
    private static final LocalTime SEVEN = LocalTime.of(7, 0);
    private static final LocalTime THREE = LocalTime.of(15, 0);

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    private final FixedAccounts accounts = new FixedAccounts();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private RegisterDriver registerDriver() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new RegisterDriver(new RegisterDriverChange(drivers, accounts, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAnActiveDriverAccount_WhenRegistered_ThenTheRecordIsAddedWithItsDefaults() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        RegisteredDriver registered = registerDriver()
                .register(dispatcher, ACCOUNT, proposedDriver("  Dana Levi ", "052-345-6789", SEVEN, THREE));

        assertThat(registered).isEqualTo(new RegisteredDriver(ACCOUNT, Version.of(0)));
        assertThat(drivers.find(ACCOUNT).map(DriverDescription::of))
                .contains(new DriverDescription(
                        ACCOUNT,
                        new DriverStatus.Active(),
                        Optional.of(new DriverContact(DriverName.of("Dana Levi"), PhoneNumber.parse("+972523456789"))),
                        ShiftHours.of(SEVEN, THREE),
                        VEHICLE,
                        WeeklyShifts.none()));
        assertRecorded(AuditOutcome.succeeded());
    }

    @Test
    void GivenAnAccountWithoutTheDriverRole_WhenRegistered_ThenNotAnActiveDriver() {
        accounts.addAccountWithoutDriverRole(ACCOUNT);

        assertRegistrationRefused(validDriver(), new NotAnActiveDriver(ACCOUNT));
    }

    @Test
    void GivenAnAccountWithADriverRecord_WhenRegisteredAgain_ThenDriverAlreadyRegistered() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");
        drivers.addSaved(aDriver().withId(ACCOUNT).build());

        assertRegistrationRefused(validDriver(), new DriverAlreadyRegistered(ACCOUNT));
    }

    @Test
    void GivenARetiredDriverWhoseAccountLostTheRole_WhenRegisteredAgain_ThenDriverAlreadyRegistered() {
        accounts.addAccountWithoutDriverRole(ACCOUNT);
        drivers.addSaved(aDriver().withId(ACCOUNT).retired().build());

        assertRegistrationRefused(validDriver(), new DriverAlreadyRegistered(ACCOUNT));
    }

    @Test
    void GivenNoAccountWithTheId_WhenRegistered_ThenNotFound() {
        assertThatThrownBy(() -> registerDriver().register(dispatcher, ACCOUNT, validDriver()))
                .isInstanceOfSatisfying(NotFound.class, missing -> {
                    assertThat(missing.kind()).isEqualTo("UserAccount");
                    assertThat(missing.id()).isEqualTo(ACCOUNT.value());
                });

        assertThat(drivers.listAll()).isEmpty();
        assertThat(appended.onlyRecord().records()).isEqualTo(List.of(NamedRecord.of(ACCOUNT)));
    }

    @Test
    void GivenABlankName_WhenRegistered_ThenBlankDriverName() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        assertRegistrationRefused(proposedDriver("   ", "052-345-6789", SEVEN, THREE), new BlankDriverName());
    }

    @Test
    void GivenAnInvalidPhone_WhenRegistered_ThenInvalidPhoneNumber() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        assertRegistrationRefused(proposedDriver("Dana Levi", "12", SEVEN, THREE), new InvalidPhoneNumber());
    }

    @Test
    void GivenAShiftThatEndsAsItStarts_WhenRegistered_ThenInvalidShift() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        assertRegistrationRefused(
                proposedDriver("Dana Levi", "052-345-6789", SEVEN, SEVEN), new InvalidShift(SEVEN, SEVEN));
    }

    /** The order the contract states: the name answers first, then the phone, then the shift. */
    @Test
    void GivenABlankNameAndAnInvalidPhone_WhenRegistered_ThenBlankDriverName() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        assertRegistrationRefused(proposedDriver("   ", "12", SEVEN, THREE), new BlankDriverName());
    }

    @Test
    void GivenAnInvalidPhoneAndAReversedShift_WhenRegistered_ThenInvalidPhoneNumber() {
        accounts.addActiveDriver(ACCOUNT, "driver@dispatchflow.test");

        assertRegistrationRefused(proposedDriver("Dana Levi", "12", THREE, SEVEN), new InvalidPhoneNumber());
    }

    @Test
    void GivenADriversDetails_WhenPrinted_ThenTheNameAndPhoneAreHidden() {
        assertThat(validDriver()).hasToString("ProposedDriver[redacted]");
    }

    private static ProposedDriver validDriver() {
        return proposedDriver("Dana Levi", "052-345-6789", SEVEN, THREE);
    }

    private static ProposedDriver proposedDriver(String name, String phone, LocalTime start, LocalTime end) {
        return new ProposedDriver(name, phone, start, end, VEHICLE);
    }

    private void assertRegistrationRefused(ProposedDriver proposed, DomainError error) {
        List<DriverDescription> before = storedDrivers();

        assertRefused(() -> registerDriver().register(dispatcher, ACCOUNT, proposed), error);

        assertThat(storedDrivers()).isEqualTo(before);
        assertRecorded(AuditOutcome.refused(error));
    }

    private List<DriverDescription> storedDrivers() {
        return drivers.listAll().stream().map(DriverDescription::of).toList();
    }

    private void assertRecorded(AuditOutcome outcome) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(ACCOUNT)));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
