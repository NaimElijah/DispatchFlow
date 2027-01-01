package com.dispatchflow.fleet.application.service.roster;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.InvalidShift;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterDescription;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.fleet.domain.roster.Shift;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.SharedKernelError.DateOutOfRange;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/**
 * Setting a driver's shift on a date (FR-54, FR-190, BR-111), against in-memory fakes and the real
 * audit log: a date with no roster is opened and stored with the shift, a shift a rule refuses
 * stores nothing and is recorded, and a version that is no longer the roster's is refused.
 */
class ChangeShiftTest {

    private static final DeliveryDate ORDINARY_DAY = DayRosterBuilder.ORDINARY_DAY;
    private static final DeliveryDate SPRING_FORWARD = DayRosterBuilder.SPRING_FORWARD;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final LocalTime EIGHT = LocalTime.of(8, 0);
    private static final LocalTime FOUR = LocalTime.of(16, 0);

    private final RosterFixtures fixtures = new RosterFixtures();

    @Test
    void GivenADateWithNoRoster_WhenAShiftIsSetWithIfNoneMatch_ThenTheRosterIsStoredWithTheDriver() {
        addActiveDriver();

        Version version = change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty());

        assertThat(version).isEqualTo(Version.of(0));
        assertThat(fixtures.rosters.find(ORDINARY_DAY).map(RosterDescription::of))
                .contains(new RosterDescription(
                        ORDINARY_DAY,
                        List.of(new RosterEntry(
                                DANA,
                                Shift.on(ORDINARY_DAY, ShiftHours.of(EIGHT, FOUR)),
                                new RosterVehicle.NotSet(),
                                Availability.AVAILABLE)),
                        List.of()));
        assertStoredChangeRecorded();
    }

    @Test
    void GivenAShiftThatStartsInTheSkippedHour_WhenChanged_ThenNonexistentLocalTime() {
        addActiveDriver();
        LocalTime skipped = LocalTime.of(2, 30);

        assertChangeRefused(
                () -> change(SPRING_FORWARD.value(), skipped, FOUR, Optional.empty()),
                new NonexistentLocalTime(LocalDateTime.of(SPRING_FORWARD.value(), skipped)));
        assertThat(fixtures.rosters.find(SPRING_FORWARD)).isEmpty();
    }

    @Test
    void GivenAShiftThatEndsAsItStarts_WhenChanged_ThenInvalidShift() {
        addActiveDriver();

        assertChangeRefused(
                () -> change(ORDINARY_DAY.value(), EIGHT, EIGHT, Optional.empty()), new InvalidShift(EIGHT, EIGHT));
    }

    @Test
    void GivenARetiredDriver_WhenTheirShiftIsChanged_ThenNotAnActiveDriver() {
        fixtures.drivers.addSaved(aDriver().withId(DANA).retired().build());
        fixtures.accounts.addActiveDriver(DANA, "dana@dispatchflow.test");

        assertChangeRefused(
                () -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty()), new NotAnActiveDriver(DANA));
    }

    @Test
    void GivenAnAccountWithNoDriverRecord_WhenTheirShiftIsChanged_ThenNotAnActiveDriver() {
        fixtures.accounts.addActiveDriver(DANA, "dana@dispatchflow.test");

        assertChangeRefused(
                () -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty()), new NotAnActiveDriver(DANA));
    }

    @Test
    void GivenNoAccountWithTheId_WhenTheShiftIsChanged_ThenNotFound() {
        assertThatThrownBy(() -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty()))
                .isInstanceOfSatisfying(
                        NotFound.class, missing -> assertThat(missing.id()).isEqualTo(DANA.value()));

        assertThat(fixtures.rosters.find(ORDINARY_DAY)).isEmpty();
        assertThat(fixtures.appended.onlyRecord().records()).containsExactly(NamedRecord.of(DANA));
    }

    @Test
    void GivenAStaleIfMatch_WhenTheShiftIsChanged_ThenStaleVersion() {
        addActiveDriver();
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertThatThrownBy(() -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.of(Version.of(7))))
                .isInstanceOf(StaleVersion.class);

        assertThat(fixtures.rosters.storedVersion(ORDINARY_DAY)).contains(Version.of(0));
    }

    @Test
    void GivenAStoredRoster_WhenAChangeSendsIfNoneMatch_ThenStaleVersion() {
        addActiveDriver();
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertThatThrownBy(() -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty()))
                .isInstanceOf(StaleVersion.class);
    }

    @Test
    void GivenTheCurrentVersion_WhenTheShiftIsChanged_ThenTheRosterMovesOn() {
        addActiveDriver();
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        Version version = change(ORDINARY_DAY.value(), EIGHT, LocalTime.of(12, 0), Optional.of(Version.of(0)));

        assertThat(version).isEqualTo(Version.of(1));
        assertThat(fixtures.rosters.find(ORDINARY_DAY).orElseThrow().entryOf(DANA))
                .map(entry -> entry.shift().hours())
                .contains(ShiftHours.of(EIGHT, LocalTime.of(12, 0)));
        assertStoredChangeRecorded();
    }

    @Test
    void GivenAnActiveRecordWhoseAccountLostTheDriverRole_WhenTheirShiftIsChanged_ThenNotAnActiveDriver() {
        fixtures.drivers.addSaved(aDriver().withId(DANA).build());
        fixtures.accounts.addAccountWithoutDriverRole(DANA);

        assertChangeRefused(
                () -> change(ORDINARY_DAY.value(), EIGHT, FOUR, Optional.empty()), new NotAnActiveDriver(DANA));
        assertThat(fixtures.rosters.find(ORDINARY_DAY)).isEmpty();
    }

    @Test
    void GivenYesterday_WhenTheShiftIsChanged_ThenDateInPast() {
        addActiveDriver();
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));

        assertChangeRefused(() -> change(yesterday.value(), EIGHT, FOUR, Optional.empty()), new DateInPast(yesterday));
        assertThat(fixtures.rosters.find(yesterday)).isEmpty();
    }

    @Test
    void GivenToday_WhenTheShiftIsChanged_ThenItIsStored() {
        addActiveDriver();

        change(RosterFixtures.TODAY, EIGHT, FOUR, Optional.empty());

        assertThat(fixtures.rosters.storedVersion(DeliveryDate.of(RosterFixtures.TODAY)))
                .contains(Version.of(0));
    }

    /** The contract answers a stale version before a past date, so the dispatcher reloads first. */
    @Test
    void GivenYesterdaysRosterAndAStaleIfMatch_WhenTheShiftIsChanged_ThenStaleVersion() {
        addActiveDriver();
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));
        fixtures.rosters.addSaved(
                DayRosterBuilder.aRoster().on(yesterday).withDriver(DANA).build());

        assertThatThrownBy(() -> change(yesterday.value(), EIGHT, FOUR, Optional.of(Version.of(7))))
                .isInstanceOf(StaleVersion.class);
    }

    @Test
    void GivenYesterdayAndNoAccountWithTheId_WhenTheShiftIsChanged_ThenNotFound() {
        assertThatThrownBy(() -> change(RosterFixtures.TODAY.minusDays(1), EIGHT, FOUR, Optional.empty()))
                .isInstanceOf(NotFound.class);
    }

    @Test
    void GivenYesterdayAndAShiftThatEndsAsItStarts_WhenTheShiftIsChanged_ThenInvalidShift() {
        addActiveDriver();

        assertChangeRefused(
                () -> change(RosterFixtures.TODAY.minusDays(1), EIGHT, EIGHT, Optional.empty()),
                new InvalidShift(EIGHT, EIGHT));
    }

    @Test
    void GivenAYearPast9999_WhenTheShiftIsChanged_ThenDateOutOfRangeIsRecorded() {
        addActiveDriver();
        LocalDate past9999 = LocalDate.of(10_000, 1, 1);

        assertChangeRefused(() -> change(past9999, EIGHT, FOUR, Optional.empty()), new DateOutOfRange(past9999));
    }

    private void addActiveDriver() {
        fixtures.drivers.addSaved(aDriver().withId(DANA).build());
        fixtures.accounts.addActiveDriver(DANA, "dana@dispatchflow.test");
    }

    private Version change(LocalDate date, LocalTime start, LocalTime end, Optional<Version> expected) {
        return fixtures.changeShift().change(fixtures.dispatcher, date, DANA, start, end, expected);
    }

    private void assertChangeRefused(ThrowingCallable change, DomainError error) {
        assertRefused(change, error);
        assertRecorded(AuditOutcome.refused(error));
    }

    /** A stored change names the roster, whose row holds the date, and then the driver. */
    private void assertStoredChangeRecorded() {
        var record = fixtures.appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).containsExactly(fixtures.storedRosterOn(ORDINARY_DAY), NamedRecord.of(DANA));
        assertThat(record.at()).isEqualTo(RosterFixtures.NOW);
    }

    private void assertRecorded(AuditOutcome outcome) {
        var record = fixtures.appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).containsExactly(NamedRecord.of(DANA));
        assertThat(record.at()).isEqualTo(RosterFixtures.NOW);
    }
}
