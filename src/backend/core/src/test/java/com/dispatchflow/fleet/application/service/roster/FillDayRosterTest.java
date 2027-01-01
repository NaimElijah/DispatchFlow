package com.dispatchflow.fleet.application.service.roster;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.FleetError.VehicleNotActive;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterDescription;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.fleet.domain.roster.Shift;
import com.dispatchflow.fleet.domain.roster.SkippedDriver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.SharedKernelError.DateOutOfRange;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Filling a date's roster from the drivers' defaults (FR-54, FR-79, FR-189, ADR-103), against
 * in-memory fakes of Fleet's repositories and Access's accounts, and the real audit log over an
 * in-memory store: each active driver gets their default shift and vehicle where nobody set one, a
 * driver whose default can't be used is skipped with the reason, and filling again changes nothing.
 */
class FillDayRosterTest {

    private static final LocalDate DATE = DayRosterBuilder.ORDINARY_DAY.value();
    private static final DeliveryDate DELIVERY_DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final AccountId OMER = DayRosterBuilder.OMER;
    private static final VehicleId V1 = DayRosterBuilder.V1;
    private static final VehicleId V2 = DayRosterBuilder.V2;
    private static final ShiftHours EARLY = ShiftHours.of(LocalTime.of(7, 0), LocalTime.of(15, 0));
    private static final ShiftHours LATE = ShiftHours.of(LocalTime.of(10, 0), LocalTime.of(18, 0));

    private final RosterFixtures fixtures = new RosterFixtures();

    @Test
    void GivenADateWithNoRoster_WhenFilled_ThenEachActiveDriverGetsTheirDefaultShiftAndVehicle() {
        saveRegisterWithTwoVehicles();
        addActiveDriver(DANA, EARLY, V1);
        addActiveDriver(OMER, LATE, V2);

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).containsExactly(DANA, OMER);
        assertThat(filled.fillResult().skippedDrivers()).isEmpty();
        assertThat(filled.version()).contains(Version.of(0));
        assertThat(storedRoster())
                .contains(new RosterDescription(
                        DELIVERY_DATE, List.of(entry(DANA, EARLY, V1), entry(OMER, LATE, V2)), List.of()));
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(fixtures.appended.onlyRecord().records())
                .containsExactly(fixtures.storedRosterOn(DELIVERY_DATE), NamedRecord.of(DANA), NamedRecord.of(OMER));
        assertThat(fixtures.appended.onlyRecord().at()).isEqualTo(RosterFixtures.NOW);
    }

    @Test
    void GivenADriverWhoseDefaultVehicleIsRetired_WhenFilled_ThenTheyAreSkippedWithTheReason() {
        fixtures.registers.addSaved(aRegister()
                .withVehicle(FleetRegisterBuilder.retiredVehicle(1))
                .withActiveVehicles(0)
                .build());
        addActiveDriver(DANA, EARLY, V1);

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).isEmpty();
        assertThat(filled.fillResult().skippedDrivers())
                .containsExactly(new SkippedDriver(DANA, new VehicleNotActive(V1)));
        assertThat(filled.version()).isEmpty();
        assertThat(fixtures.rosters.find(DELIVERY_DATE)).isEmpty();
    }

    @Test
    void GivenAFilledRoster_WhenFilledAgain_ThenNothingChangesAndTheRecordNamesTheRosterAlone() {
        saveRegisterWithTwoVehicles();
        addActiveDriver(DANA, EARLY, V1);
        fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);
        Optional<RosterDescription> once = storedRoster();

        FilledRoster again = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(again.fillResult().filledDrivers()).isEmpty();
        assertThat(again.fillResult().skippedDrivers()).isEmpty();
        assertThat(again.version()).contains(Version.of(0));
        assertThat(fixtures.rosters.storedVersion(DELIVERY_DATE)).contains(Version.of(0));
        assertThat(storedRoster()).isEqualTo(once);
        assertThat(fixtures.appended.records().getLast().records())
                .containsExactly(fixtures.storedRosterOn(DELIVERY_DATE));
    }

    @Test
    void GivenADriverWhoseAccountLostTheDriverRole_WhenFilled_ThenTheyAreSkippedAsNotAnActiveDriver() {
        saveRegisterWithTwoVehicles();
        fixtures.drivers.addSaved(aDriver().withId(DANA).withDefaults(EARLY, V1).build());
        fixtures.accounts.addAccountWithoutDriverRole(DANA);

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().skippedDrivers())
                .containsExactly(new SkippedDriver(DANA, new NotAnActiveDriver(DANA)));
    }

    /** The retired driver has no account set up here, so asking Access about them would fail. */
    @Test
    void
            GivenARetiredDriverBesideAnActiveOne_WhenFilled_ThenOnlyTheActiveOneIsFilledAndAccessIsNotAskedAboutTheOther() {
        saveRegisterWithTwoVehicles();
        fixtures.drivers.addSaved(
                aDriver().withId(OMER).withDefaults(LATE, V2).retired().build());
        addActiveDriver(DANA, EARLY, V1);

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).containsExactly(DANA);
        assertThat(filled.fillResult().skippedDrivers()).isEmpty();
    }

    @Test
    void GivenADispatchersVehicleChoice_WhenFilled_ThenItStays() {
        saveRegisterWithTwoVehicles();
        addActiveDriver(DANA, EARLY, V1);
        fixtures.rosters.addSaved(
                DayRosterBuilder.aRoster().withDriverWithoutVehicle(DANA).build());

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).isEmpty();
        assertThat(storedRoster().orElseThrow().entries())
                .singleElement()
                .extracting(RosterEntry::vehicle)
                .isEqualTo(new RosterVehicle.NoVehicle());
    }

    @Test
    void GivenAShiftSetByHand_WhenFilled_ThenTheyGetTheirDefaultVehicleAndTheVersionMovesOn() {
        saveRegisterWithTwoVehicles();
        addActiveDriver(DANA, EARLY, V1);
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).containsExactly(DANA);
        assertThat(filled.version()).contains(Version.of(1));
        // The fake returns the live roster, so only the stored version proves the save.
        assertThat(fixtures.rosters.storedVersion(DELIVERY_DATE)).contains(Version.of(1));
        assertThat(storedRoster().orElseThrow().entries()).singleElement().satisfies(entry -> {
            assertThat(entry.shift().hours()).isEqualTo(DayRosterBuilder.DAY_SHIFT);
            assertThat(entry.vehicle()).isEqualTo(new RosterVehicle.Assigned(V1));
        });
    }

    /** The anonymized driver has no account set up here, so asking Access would fail the fill. */
    @Test
    void GivenAnAnonymizedDriverAccessDoesNotKnow_WhenFilled_ThenNobodyIsFilledAndItsSuccessIsStillRecorded() {
        saveRegisterWithTwoVehicles();
        fixtures.drivers.addSaved(
                aDriver().withId(DANA).withDefaults(EARLY, V1).anonymized().build());

        FilledRoster filled = fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE);

        assertThat(filled.fillResult().filledDrivers()).isEmpty();
        assertThat(filled.fillResult().skippedDrivers()).isEmpty();
        assertThat(filled.version()).isEmpty();
        assertThat(fixtures.rosters.find(DELIVERY_DATE)).isEmpty();
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(fixtures.appended.onlyRecord().records()).isEmpty();
    }

    @Test
    void GivenYesterday_WhenFilled_ThenDateInPast() {
        saveRegisterWithTwoVehicles();
        addActiveDriver(DANA, EARLY, V1);
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));

        assertRefused(
                () -> fixtures.fillDayRoster().fill(fixtures.dispatcher, yesterday.value()), new DateInPast(yesterday));
        assertThat(fixtures.rosters.find(yesterday)).isEmpty();
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.refused(new DateInPast(yesterday)));
        assertThat(fixtures.appended.onlyRecord().records()).isEmpty();
    }

    /** With nobody to fill, a past date is still refused, never answered as a fill of nobody. */
    @Test
    void GivenYesterdayAndNoDrivers_WhenFilled_ThenDateInPast() {
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));

        assertRefused(
                () -> fixtures.fillDayRoster().fill(fixtures.dispatcher, yesterday.value()), new DateInPast(yesterday));
    }

    @Test
    void GivenAYearPast9999_WhenFilled_ThenDateOutOfRangeIsRecorded() {
        LocalDate past9999 = LocalDate.of(10_000, 1, 1);

        assertRefused(() -> fixtures.fillDayRoster().fill(fixtures.dispatcher, past9999), new DateOutOfRange(past9999));
        assertThat(fixtures.appended.onlyRecord().outcome())
                .isEqualTo(AuditOutcome.refused(new DateOutOfRange(past9999)));
    }

    private void saveRegisterWithTwoVehicles() {
        fixtures.registers.addSaved(aRegister().withActiveVehicles(2).build());
    }

    private void addActiveDriver(AccountId account, ShiftHours shift, VehicleId vehicle) {
        fixtures.drivers.addSaved(
                aDriver().withId(account).withDefaults(shift, vehicle).build());
        fixtures.accounts.addActiveDriver(account, account.value() + "@dispatchflow.test");
    }

    private Optional<RosterDescription> storedRoster() {
        return fixtures.rosters.find(DELIVERY_DATE).map(RosterDescription::of);
    }

    private static RosterEntry entry(AccountId driver, ShiftHours hours, VehicleId vehicle) {
        return new RosterEntry(
                driver, Shift.on(DELIVERY_DATE, hours), new RosterVehicle.Assigned(vehicle), Availability.AVAILABLE);
    }
}
