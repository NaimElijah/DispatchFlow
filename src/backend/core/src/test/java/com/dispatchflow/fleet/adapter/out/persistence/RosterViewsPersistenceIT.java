package com.dispatchflow.fleet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PhoneNumber;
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
 * {@link JpaFleetViews#roster} against PostgreSQL (ADR-178): a date's entries, selected by path as
 * their stored form, come back in the order the drivers were rostered, each with its driver record's
 * own status, beside the vehicles marked unavailable in the order they were marked and the roster's
 * version; a date nobody rostered reads empty, with no version.
 *
 * <p>Each test rosters a date of 2033, which no other class rosters. The driver records are shared
 * with the driver ITs and the ones that fill a roster, which delete every one before their tests, so
 * this class does the same; its drivers' accounts don't exist, so it deletes them after each test
 * too, before a fill could ask Access about them.
 */
@IntegrationTest
class RosterViewsPersistenceIT {

    private static final DeliveryDate NOBODY_ROSTERED = DeliveryDate.of(LocalDate.of(2033, 5, 2));
    private static final DeliveryDate ROSTERED = DeliveryDate.of(LocalDate.of(2033, 5, 3));
    private static final UUID ROSTER_ID = UUID.fromString("0190a5e2-0000-7000-c000-000000002101");
    private static final AccountId ACTIVE = driver(1);
    private static final AccountId RETIRED = driver(2);
    private static final AccountId NO_RECORD = driver(3);
    private static final VehicleId V1 = vehicle(1);
    private static final VehicleId V2 = vehicle(2);
    private static final VehicleId V3 = vehicle(3);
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
        RosterView view = views.roster(NOBODY_ROSTERED);

        assertThat(view.date()).isEqualTo(NOBODY_ROSTERED);
        assertThat(view.entries()).isEmpty();
        assertThat(view.unavailableVehicles()).isEmpty();
        assertThat(view.version()).isEmpty();
    }

    @Test
    void GivenARosterInTheDatabase_WhenTheRosterViewIsRead_ThenEachLineHasItsEntryAndItsRecordsStatusInOrder() {
        register(ACTIVE);
        register(RETIRED);
        transactions.inTransaction(() -> {
            Driver retired = drivers.get(RETIRED).orElseThrow();
            retired.retire(PlanUses.none(), LocalDate.of(2033, 4, 1), RETIRED_AT);
            drivers.save(retired);
        });
        transactions.inTransaction(() -> {
            DayRoster roster = DayRoster.open(ROSTER_ID, ROSTERED);
            roster.changeShift(RETIRED, LATE, ActiveState.ACTIVE);
            roster.fill(List.of(RosterDefault.working(ACTIVE, DAY, V1, ActiveState.ACTIVE)), List.of(V1, V2, V3));
            roster.changeShift(NO_RECORD, DAY, ActiveState.ACTIVE);
            roster.unassign(NO_RECORD);
            roster.markDriverUnavailable(NO_RECORD);
            roster.markVehicleUnavailable(V3, ActiveState.ACTIVE);
            roster.markVehicleUnavailable(V2, ActiveState.ACTIVE);
            rosters.add(roster);
        });

        RosterView view = views.roster(ROSTERED);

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

    private void register(AccountId account) {
        transactions.inTransaction(() -> drivers.add(Driver.register(
                account,
                new DriverContact(DriverName.of("Roster Driver"), PhoneNumber.parse("052-345-6789")),
                DAY,
                V1,
                ActiveState.ACTIVE,
                Optional.empty())));
    }

    private static RosterEntry entry(
            AccountId driver, ShiftHours hours, RosterVehicle vehicle, Availability availability) {
        return new RosterEntry(driver, Shift.on(ROSTERED, hours), vehicle, availability);
    }

    private static AccountId driver(int n) {
        return AccountId.of(UUID.fromString("0190a5e2-0000-7000-b000-0000000021%02d".formatted(n)));
    }

    private static VehicleId vehicle(int n) {
        return VehicleId.of(UUID.fromString("0190a5e2-0000-7000-9000-0000000021%02d".formatted(n)));
    }
}
