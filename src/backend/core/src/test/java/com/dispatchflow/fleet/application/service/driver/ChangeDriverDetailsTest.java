package com.dispatchflow.fleet.application.service.driver;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.DANA;
import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.application.port.out.InMemoryDriverRepository;
import com.dispatchflow.fleet.domain.FleetError.BlankDriverName;
import com.dispatchflow.fleet.domain.FleetError.InvalidShift;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverDescription;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Changing a driver's details (FR-06, FR-56, FR-189), against an in-memory fake of Fleet's driver
 * repository and the real audit log over an in-memory store: a change replaces the contact and the
 * defaults and is saved at the next version, and a rule's refusal is recorded under the driver and
 * leaves no change.
 */
class ChangeDriverDetailsTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final VehicleId OTHER_VEHICLE = FleetRegisterBuilder.vehicleId(2);
    private static final LocalTime SIX = LocalTime.of(6, 0);
    private static final LocalTime TWO = LocalTime.of(14, 0);

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeDriverDetails changeDriverDetails() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new ChangeDriverDetails(new ChangeDriverDetailsChange(drivers, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAnActiveDriver_WhenChanged_ThenEveryDetailIsSavedAtTheNextVersionAndTheirWeeklyShiftsStay() {
        WeeklyShifts sundays = WeeklyShifts.of(Map.of(DayOfWeek.SUNDAY, ShiftHours.of(SIX, TWO)));
        drivers.addSaved(aDriver().withWeeklyShifts(sundays).build());

        Version after = changeDriverDetails()
                .change(dispatcher, DANA, proposedDriver("Dana Cohen", "052-345-6780", SIX, TWO), Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(drivers.storedVersion(DANA)).contains(Version.of(1));
        assertThat(storedDriver())
                .isEqualTo(new DriverDescription(
                        DANA,
                        new DriverStatus.Active(),
                        Optional.of(new DriverContact(DriverName.of("Dana Cohen"), PhoneNumber.parse("+972523456780"))),
                        ShiftHours.of(SIX, TWO),
                        OTHER_VEHICLE,
                        sundays));
        assertRecorded(AuditOutcome.succeeded());
    }

    @Test
    void GivenARetiredDriver_WhenChanged_ThenNotAnActiveDriver() {
        drivers.addSaved(aDriver().retired().build());

        assertChangeRefused(validDriver(), new NotAnActiveDriver(DANA));
    }

    @Test
    void GivenABlankName_WhenChanged_ThenBlankDriverName() {
        drivers.addSaved(aDriver().build());

        assertChangeRefused(proposedDriver("   ", "052-345-6780", SIX, TWO), new BlankDriverName());
    }

    @Test
    void GivenAnInvalidPhone_WhenChanged_ThenInvalidPhoneNumber() {
        drivers.addSaved(aDriver().build());

        assertChangeRefused(proposedDriver("Dana Cohen", "12", SIX, TWO), new InvalidPhoneNumber());
    }

    /** The order the contract states: the phone answers before the shift. */
    @Test
    void GivenAnInvalidPhoneAndAReversedShift_WhenChanged_ThenInvalidPhoneNumber() {
        drivers.addSaved(aDriver().build());

        assertChangeRefused(proposedDriver("Dana Cohen", "12", TWO, SIX), new InvalidPhoneNumber());
    }

    @Test
    void GivenAShiftThatEndsBeforeItStarts_WhenChanged_ThenInvalidShift() {
        drivers.addSaved(aDriver().build());

        assertChangeRefused(proposedDriver("Dana Cohen", "052-345-6780", TWO, SIX), new InvalidShift(TWO, SIX));
    }

    @Test
    void GivenAStaleVersion_WhenDetailsAreChanged_ThenStaleVersion() {
        drivers.addSaved(aDriver().build());
        DriverDescription before = storedDriver();

        assertThatThrownBy(() -> changeDriverDetails().change(dispatcher, DANA, validDriver(), Version.of(5)))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("Driver");
                    assertThat(stale.id()).isEqualTo(DANA.value());
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });

        assertThat(storedDriver()).isEqualTo(before);
        assertThat(drivers.storedVersion(DANA)).contains(Version.of(0));
    }

    @Test
    void GivenAnAccountWithNoDriverRecord_WhenDetailsAreChanged_ThenNotFound() {
        assertThatThrownBy(() -> changeDriverDetails().change(dispatcher, DANA, validDriver(), Version.of(0)))
                .isInstanceOfSatisfying(NotFound.class, missing -> {
                    assertThat(missing.kind()).isEqualTo("Driver");
                    assertThat(missing.id()).isEqualTo(DANA.value());
                });

        assertThat(appended.onlyRecord().records()).isEqualTo(List.of(NamedRecord.of(DANA)));
    }

    private static ProposedDriver validDriver() {
        return proposedDriver("Dana Cohen", "052-345-6780", SIX, TWO);
    }

    private static ProposedDriver proposedDriver(String name, String phone, LocalTime start, LocalTime end) {
        return new ProposedDriver(name, phone, start, end, OTHER_VEHICLE);
    }

    private void assertChangeRefused(ProposedDriver proposed, DomainError error) {
        DriverDescription before = storedDriver();

        assertRefused(() -> changeDriverDetails().change(dispatcher, DANA, proposed, Version.of(0)), error);

        assertThat(storedDriver()).isEqualTo(before);
        assertThat(drivers.storedVersion(DANA)).contains(Version.of(0));
        assertRecorded(AuditOutcome.refused(error));
    }

    private DriverDescription storedDriver() {
        return DriverDescription.of(drivers.find(DANA).orElseThrow());
    }

    private void assertRecorded(AuditOutcome outcome) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(DANA)));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
