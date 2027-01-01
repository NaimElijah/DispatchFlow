package com.dispatchflow.fleet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.PlanUses;
import com.dispatchflow.fleet.domain.RosterDefault;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.fleet.domain.roster.Shift;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DayRosterId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link JpaFleetViews#getRoster} against PostgreSQL (ADR-178): a date's entries, selected by path
 * as their stored form, come back in the order the drivers were rostered, each with a status from
 * its driver record alone ({@code NOT_A_DRIVER} with none), beside the vehicles marked unavailable
 * in the order they were marked and the roster's version; a date nobody rostered reads empty, with
 * no version.
 *
 * <p>The tests use dates of 2033, which no other class rosters. Other test classes share the
 * driver records, and some delete every one before their tests, so this class does the same. Its
 * drivers' accounts don't exist, so it deletes them after each test too, before a fill in another
 * class could ask Access about them.
 */
@IntegrationTest
class RosterViewsPersistenceIT {

    /** A day before every date below, so none of their rosters is past (BR-142). */
    private static final LocalDate TODAY = LocalDate.of(2033, 3, 1);

    private static final DeliveryDate NOBODY_ROSTERED = DeliveryDate.of(LocalDate.of(2033, 5, 2));
    private static final DeliveryDate ROSTERED = DeliveryDate.of(LocalDate.of(2033, 5, 3));
    private static final UUID ROSTER_ID = UUID.fromString("0190a5e2-0000-7000-c000-000000002101");
    private static final DeliveryDate CHANGED = DeliveryDate.of(LocalDate.of(2033, 5, 10));
    private static final UUID CHANGED_ID = UUID.fromString("0190a5e2-0000-7000-c000-000000002102");
    private static final UUID NEXT_DAY_ID = UUID.fromString("0190a5e2-0000-7000-c000-000000002103");
    /** The day Israel's clocks go forward in 2033, when 02:00 to 03:00 doesn't happen (BR-111). */
    private static final DeliveryDate SPRING_FORWARD = DeliveryDate.of(LocalDate.of(2033, 3, 25));

    private static final UUID DAMAGED_ID = UUID.fromString("0190a5e2-0000-7000-c000-000000002104");
    private static final AccountId ACTIVE = driverId(1);
    private static final AccountId RETIRED = driverId(2);
    private static final AccountId NO_RECORD = driverId(3);
    private static final VehicleId V1 = vehicleId(1);
    private static final VehicleId V2 = vehicleId(2);
    private static final VehicleId V3 = vehicleId(3);
    private static final ShiftHours DAY = ShiftHours.of(LocalTime.of(8, 0), LocalTime.of(16, 0));
    private static final ShiftHours LATE = ShiftHours.of(LocalTime.of(10, 0), LocalTime.of(18, 0));
    private static final Instant RETIRED_AT = Instant.parse("2033-04-01T08:00:00Z");

    @Autowired
    private FleetViews views;

    @Autowired
    private DayRosterRepository rosters;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private Transactions transactions;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    @AfterEach
    void startAndEndWithNoDriver() {
        owner.sql("DELETE FROM fleet.driver_weekly_shift").update();
        owner.sql("DELETE FROM fleet.driver").update();
    }

    @Test
    void GivenADateNobodyRostered_WhenTheRosterViewIsRead_ThenItIsEmptyWithNoVersion() {
        RosterView view = views.getRoster(NOBODY_ROSTERED);

        assertThat(view.date()).isEqualTo(NOBODY_ROSTERED);
        assertThat(view.entries()).isEmpty();
        assertThat(view.unavailableVehicles()).isEmpty();
        assertThat(view.version()).isEmpty();
    }

    @Test
    void GivenARosterInTheDatabase_WhenTheRosterViewIsRead_ThenEachLineHasItsEntryAndItsRecordsStatusInOrder() {
        registerDriver(ACTIVE);
        registerDriver(RETIRED);
        transactions.inTransaction(() -> {
            Driver retired = drivers.find(RETIRED).orElseThrow();
            retired.retire(PlanUses.none(), LocalDate.of(2033, 4, 1), RETIRED_AT);
            drivers.save(retired);
        });
        transactions.inTransaction(() -> {
            DayRoster roster = DayRoster.open(DayRosterId.of(ROSTER_ID), ROSTERED);
            roster.changeShift(RETIRED, LATE, ActiveState.ACTIVE, TODAY);
            roster.fill(
                    List.of(RosterDefault.forWorkday(ACTIVE, DAY, V1, ActiveState.ACTIVE)), List.of(V1, V2, V3), TODAY);
            roster.changeShift(NO_RECORD, DAY, ActiveState.ACTIVE, TODAY);
            roster.unassignVehicle(NO_RECORD, TODAY);
            roster.markDriverUnavailable(NO_RECORD, TODAY);
            roster.markVehicleUnavailable(V3, ActiveState.ACTIVE, TODAY);
            roster.markVehicleUnavailable(V2, ActiveState.ACTIVE, TODAY);
            rosters.add(roster);
        });

        RosterView view = views.getRoster(ROSTERED);

        assertThat(view.entries())
                .containsExactly(
                        new RosterView.Line(
                                entry(RETIRED, LATE, new RosterVehicle.NotSet(), Availability.AVAILABLE),
                                DriverStatusFact.RETIRED),
                        new RosterView.Line(
                                entry(ACTIVE, DAY, new RosterVehicle.Assigned(V1), Availability.AVAILABLE),
                                DriverStatusFact.ACTIVE),
                        new RosterView.Line(
                                entry(NO_RECORD, DAY, new RosterVehicle.NoVehicle(), Availability.UNAVAILABLE),
                                DriverStatusFact.NOT_A_DRIVER));
        assertThat(view.unavailableVehicles()).containsExactly(V3, V2);
        assertThat(view.version()).contains(Version.of(0));
    }

    /**
     * ADR-178 decision 8: a list a command changed after the first save reads as the command left
     * it, beside an anonymized driver's line and a roster on the next date, which the read leaves
     * out.
     */
    @Test
    void GivenARosterACommandChanged_WhenTheRosterViewIsRead_ThenItReadsAsTheCommandLeftItAndNoOtherDatesLines() {
        registerDriver(ACTIVE);
        registerDriver(RETIRED);
        transactions.inTransaction(() -> {
            Driver anonymized = drivers.find(RETIRED).orElseThrow();
            anonymized.retire(PlanUses.none(), LocalDate.of(2031, 4, 1), Instant.parse("2031-04-01T08:00:00Z"));
            anonymized.anonymize(RETIRED_AT);
            drivers.save(anonymized);
        });
        transactions.inTransaction(() -> {
            DayRoster roster = DayRoster.open(DayRosterId.of(CHANGED_ID), CHANGED);
            roster.fill(
                    List.of(RosterDefault.forWorkday(ACTIVE, DAY, V1, ActiveState.ACTIVE)), List.of(V1, V2, V3), TODAY);
            roster.changeShift(RETIRED, DAY, ActiveState.ACTIVE, TODAY);
            rosters.add(roster);
            DayRoster nextDay = DayRoster.open(
                    DayRosterId.of(NEXT_DAY_ID), DeliveryDate.of(CHANGED.value().plusDays(1)));
            nextDay.changeShift(NO_RECORD, LATE, ActiveState.ACTIVE, TODAY);
            rosters.add(nextDay);
        });
        transactions.inTransaction(() -> {
            DayRoster roster = rosters.find(CHANGED).orElseThrow();
            roster.changeShift(ACTIVE, LATE, ActiveState.ACTIVE, TODAY);
            roster.unassignVehicle(ACTIVE, TODAY);
            roster.markVehicleUnavailable(V1, ActiveState.ACTIVE, TODAY);
            rosters.save(roster);
        });

        RosterView view = views.getRoster(CHANGED);

        assertThat(view.entries())
                .containsExactly(
                        new RosterView.Line(
                                new RosterEntry(
                                        ACTIVE,
                                        Shift.on(CHANGED, LATE),
                                        new RosterVehicle.NoVehicle(),
                                        Availability.AVAILABLE),
                                DriverStatusFact.ACTIVE),
                        new RosterView.Line(
                                new RosterEntry(
                                        RETIRED,
                                        Shift.on(CHANGED, DAY),
                                        new RosterVehicle.NotSet(),
                                        Availability.AVAILABLE),
                                DriverStatusFact.ANONYMIZED));
        assertThat(view.unavailableVehicles()).containsExactly(V1);
        assertThat(view.version()).contains(Version.of(1));
    }

    /** ADR-178 decision 8: a damaged row is an incident, as the aggregate's load makes it. */
    @Test
    void GivenAStoredShiftThatNowStartsInTheHourTheClockSkips_WhenTheRosterViewIsRead_ThenStoredStateInvalid() {
        transactions.inTransaction(() -> {
            DayRoster roster = DayRoster.open(DayRosterId.of(DAMAGED_ID), SPRING_FORWARD);
            roster.changeShift(ACTIVE, DAY, ActiveState.ACTIVE, TODAY);
            rosters.add(roster);
        });
        owner.sql("UPDATE fleet.roster_entry SET starts_at = '02:30' WHERE day_roster_id = ?")
                .param(DAMAGED_ID)
                .update();

        assertThatThrownBy(() -> views.getRoster(SPRING_FORWARD))
                .isInstanceOfSatisfying(
                        StoredStateInvalid.class,
                        invalid -> assertThat(invalid.subject()).isEqualTo("Shift"));
    }

    private void registerDriver(AccountId account) {
        transactions.inTransaction(() -> drivers.add(Driver.register(
                account,
                new DriverContact(DriverName.of("Roster Driver"), PhoneNumber.parse("050-0012347")),
                DAY,
                V1,
                ActiveState.ACTIVE,
                Optional.empty())));
    }

    private static RosterEntry entry(
            AccountId driver, ShiftHours hours, RosterVehicle vehicle, Availability availability) {
        return new RosterEntry(driver, Shift.on(ROSTERED, hours), vehicle, availability);
    }

    private static AccountId driverId(int n) {
        return AccountId.of(UUID.fromString("0190a5e2-0000-7000-b000-0000000021%02d".formatted(n)));
    }

    private static VehicleId vehicleId(int n) {
        return VehicleId.of(UUID.fromString("0190a5e2-0000-7000-9000-0000000021%02d".formatted(n)));
    }
}
