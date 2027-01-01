package com.dispatchflow.fleet.application.service.roster;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.DriverNotRostered;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.FleetError.VehicleAlreadyAssigned;
import com.dispatchflow.fleet.domain.FleetError.VehicleNotActive;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/**
 * Giving a rostered driver a vehicle on a date (FR-54, DL §4.2), against in-memory fakes and the
 * real audit log: the driver drives it once stored, and a vehicle another driver has, or one the
 * register retired, is refused and recorded, naming the driver and the vehicle.
 */
class AssignVehicleTest {

    private static final DeliveryDate DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final AccountId OMER = DayRosterBuilder.OMER;
    private static final VehicleId V1 = DayRosterBuilder.V1;
    private static final VehicleId V2 = DayRosterBuilder.V2;

    private final RosterFixtures fixtures = new RosterFixtures();

    @Test
    void GivenARosteredDriver_WhenAssignedAVehicle_ThenTheyDriveIt() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        Version version = assign(DANA, V2, Optional.of(Version.of(0)));

        assertThat(version).isEqualTo(Version.of(1));
        assertThat(fixtures.rosters.find(DATE).orElseThrow().entryOf(DANA))
                .map(RosterEntry::vehicle)
                .contains(new RosterVehicle.Assigned(V2));
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(fixtures.appended.onlyRecord().records())
                .containsExactly(fixtures.storedRosterOn(DATE), NamedRecord.of(DANA), NamedRecord.of(V2));
        assertThat(fixtures.appended.onlyRecord().at()).isEqualTo(RosterFixtures.NOW);
    }

    @Test
    void GivenAVehicleAnotherDriverHas_WhenAssigned_ThenVehicleAlreadyAssigned() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster()
                .withDriverDriving(OMER, V1)
                .withDriver(DANA)
                .build());

        assertAssignRefused(() -> assign(DANA, V1, Optional.of(Version.of(0))), new VehicleAlreadyAssigned(V1, OMER));
    }

    @Test
    void GivenAVehicleTheRegisterHasRetired_WhenAssignVehicle_ThenVehicleNotActive() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(
                aRegister().withVehicle(FleetRegisterBuilder.retiredVehicle(1)).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertAssignRefused(() -> assign(DANA, V1, Optional.of(Version.of(0))), new VehicleNotActive(V1));
    }

    @Test
    void GivenNoRegister_WhenAssignVehicle_ThenVehicleNotActive() {
        addActiveDriver(DANA);
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertAssignRefused(() -> assign(DANA, V1, Optional.of(Version.of(0))), new VehicleNotActive(V1));
    }

    @Test
    void GivenADateWithNoRoster_WhenAssignVehicle_ThenDriverNotRostered() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(1).build());

        assertAssignRefused(() -> assign(DANA, V1, Optional.empty()), new DriverNotRostered(DANA));
        assertThat(fixtures.rosters.find(DATE)).isEmpty();
    }

    @Test
    void GivenAStaleIfMatch_WhenAssignVehicle_ThenStaleVersion() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertThatThrownBy(() -> assign(DANA, V1, Optional.of(Version.of(7)))).isInstanceOf(StaleVersion.class);

        assertThat(fixtures.rosters.storedVersion(DATE)).contains(Version.of(0));
        assertThat(fixtures.rosters.find(DATE).orElseThrow().entryOf(DANA))
                .map(RosterEntry::vehicle)
                .contains(new RosterVehicle.NotSet());
    }

    @Test
    void GivenAnActiveRecordWhoseAccountLostTheDriverRole_WhenAssignVehicle_ThenNotAnActiveDriver() {
        fixtures.drivers.addSaved(aDriver().withId(DANA).build());
        fixtures.accounts.addAccountWithoutDriverRole(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertAssignRefused(() -> assign(DANA, V1, Optional.of(Version.of(0))), new NotAnActiveDriver(DANA));
        assertThat(fixtures.rosters.storedVersion(DATE)).contains(Version.of(0));
    }

    @Test
    void GivenYesterdaysRoster_WhenAssignVehicle_ThenDateInPast() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));
        fixtures.rosters.addSaved(
                DayRosterBuilder.aRoster().on(yesterday).withDriver(DANA).build());

        assertAssignRefused(
                () -> fixtures.assignVehicle()
                        .assign(fixtures.dispatcher, yesterday.value(), DANA, V1, Optional.of(Version.of(0))),
                new DateInPast(yesterday));
        assertThat(fixtures.rosters.storedVersion(yesterday)).contains(Version.of(0));
    }

    /** The contract answers a stale version and a missing account before it refuses a past date. */
    @Test
    void GivenYesterdaysRosterAndAStaleIfMatch_WhenAssignVehicle_ThenStaleVersion() {
        addActiveDriver(DANA);
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));
        fixtures.rosters.addSaved(
                DayRosterBuilder.aRoster().on(yesterday).withDriver(DANA).build());

        assertThatThrownBy(() -> fixtures.assignVehicle()
                        .assign(fixtures.dispatcher, yesterday.value(), DANA, V1, Optional.of(Version.of(7))))
                .isInstanceOf(StaleVersion.class);
    }

    @Test
    void GivenYesterdayAndNoAccountWithTheId_WhenAssignVehicle_ThenNotFound() {
        LocalDate yesterday = RosterFixtures.TODAY.minusDays(1);

        assertThatThrownBy(() ->
                        fixtures.assignVehicle().assign(fixtures.dispatcher, yesterday, DANA, V1, Optional.empty()))
                .isInstanceOf(NotFound.class);
    }

    private void addActiveDriver(AccountId account) {
        fixtures.drivers.addSaved(aDriver().withId(account).build());
        fixtures.accounts.addActiveDriver(account, account.value() + "@dispatchflow.test");
    }

    private Version assign(AccountId driver, VehicleId vehicle, Optional<Version> expected) {
        return fixtures.assignVehicle().assign(fixtures.dispatcher, DATE.value(), driver, vehicle, expected);
    }

    private void assertAssignRefused(ThrowingCallable call, DomainError error) {
        assertRefused(call, error);
        assertRecorded(AuditOutcome.refused(error));
    }

    /** Every test assigns DANA a vehicle, V1 or V2, which the record names after her. */
    private void assertRecorded(AuditOutcome outcome) {
        var record = fixtures.appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).hasSize(2).first().isEqualTo(NamedRecord.of(DANA));
        assertThat(record.records().get(1)).isIn(NamedRecord.of(V1), NamedRecord.of(V2));
    }
}
