package com.dispatchflow.fleet.domain.roster;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverBuilder;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DayRosterId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.VehicleId;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The test builder of {@link DayRoster}: {@code aRoster().build()} is a saved, empty roster for
 * Tuesday 15 June 2027.
 *
 * <p>The builder lists the entries and unavailable vehicles it wants, in order; {@link #build}
 * reaches that state through the roster's commands alone (ADR-127 decision 1), on the roster's own
 * day and with every driver and vehicle active, then saves it. Each entry's shift is set first,
 * then its vehicle and its availability. A state no command reaches, such as a shift on another
 * date, fails the build. {@link #description} is the state the builder describes, for a test to
 * compare a roster with.
 */
public final class DayRosterBuilder {

    public static final DeliveryDate ORDINARY_DAY = DeliveryDate.of(LocalDate.of(2027, 6, 15));
    public static final DeliveryDate SPRING_FORWARD = DeliveryDate.of(LocalDate.of(2027, 3, 26));
    public static final DeliveryDate FALL_BACK = DeliveryDate.of(LocalDate.of(2027, 10, 31));
    public static final AccountId DANA = DriverBuilder.DANA;
    public static final AccountId OMER = AccountId.of(UUID.fromString("0190a5e2-0000-7000-b000-000000000002"));
    public static final AccountId NOA = AccountId.of(UUID.fromString("0190a5e2-0000-7000-b000-000000000003"));
    public static final VehicleId V1 = FleetRegisterBuilder.vehicleId(1);
    public static final VehicleId V2 = FleetRegisterBuilder.vehicleId(2);
    public static final VehicleId V3 = FleetRegisterBuilder.vehicleId(3);
    public static final ShiftHours DAY_SHIFT = ShiftHours.of(LocalTime.of(8, 0), LocalTime.of(16, 0));
    public static final DayRosterId ROSTER_ID = DayRosterId.of(UUID.fromString("0190a5e2-0000-7000-c000-000000000001"));

    /** A day before every date above, so none of their rosters is past (BR-142). */
    public static final LocalDate TODAY = LocalDate.of(2027, 3, 1);

    private DeliveryDate date = ORDINARY_DAY;
    private final List<RosterEntry> entries = new ArrayList<>();
    private final List<VehicleId> unavailableVehicles = new ArrayList<>();

    private DayRosterBuilder() {}

    /** Starts a builder for an empty roster on {@link #ORDINARY_DAY}. */
    public static DayRosterBuilder aRoster() {
        return new DayRosterBuilder();
    }

    /**
     * Sets the roster's date. Call it before listing drivers: a driver's {@link #DAY_SHIFT} is
     * placed on the date the builder has when the driver is listed.
     */
    public DayRosterBuilder on(DeliveryDate date) {
        this.date = date;
        return this;
    }

    /** Lists a driver whose shift a dispatcher set, with the vehicle not set yet. */
    public DayRosterBuilder withDriver(AccountId driver) {
        return withEntry(driver, new RosterVehicle.NotSet(), Availability.AVAILABLE);
    }

    /** Lists a driver for whom a dispatcher chose no vehicle. */
    public DayRosterBuilder withDriverWithoutVehicle(AccountId driver) {
        return withEntry(driver, new RosterVehicle.NoVehicle(), Availability.AVAILABLE);
    }

    /** Lists an available driver who drives the vehicle. */
    public DayRosterBuilder withDriverDriving(AccountId driver, VehicleId vehicle) {
        return withEntry(driver, new RosterVehicle.Assigned(vehicle), Availability.AVAILABLE);
    }

    /** Lists an unavailable driver whose vehicle is not set. */
    public DayRosterBuilder withUnavailableDriver(AccountId driver) {
        return withEntry(driver, new RosterVehicle.NotSet(), Availability.UNAVAILABLE);
    }

    /** Lists a driver who works {@link #DAY_SHIFT} on the builder's date. */
    public DayRosterBuilder withEntry(AccountId driver, RosterVehicle vehicle, Availability availability) {
        return withEntry(new RosterEntry(driver, Shift.on(date, DAY_SHIFT), vehicle, availability));
    }

    /** Lists an entry as given; {@link #build} rosters the entries in the order they are listed. */
    public DayRosterBuilder withEntry(RosterEntry entry) {
        entries.add(entry);
        return this;
    }

    /** Lists a vehicle as marked unavailable. */
    public DayRosterBuilder withUnavailableVehicle(VehicleId vehicle) {
        unavailableVehicles.add(vehicle);
        return this;
    }

    /**
     * The roster this builder describes.
     *
     * @return the description {@link #build}'s roster matches
     */
    public RosterDescription description() {
        return new RosterDescription(date, entries, unavailableVehicles);
    }

    /**
     * Opens the roster, sets each entry's shift, vehicle and availability, marks the vehicles
     * unavailable, and saves the roster.
     *
     * @return the roster, saved at version 0 with no pending event
     * @throws AssertionError when the commands reach another state than the builder describes
     * @throws com.dispatchflow.shared.RuleViolation when the roster refuses one of the commands
     */
    public DayRoster build() {
        DayRoster roster = DayRoster.open(ROSTER_ID, date);
        for (RosterEntry entry : entries) {
            AccountId driver = entry.driver();
            roster.changeShift(driver, entry.shift().hours(), ActiveState.ACTIVE, date.value());
            switch (entry.vehicle()) {
                case RosterVehicle.NotSet notSet -> {}
                case RosterVehicle.NoVehicle noVehicle -> roster.unassignVehicle(driver, date.value());
                case RosterVehicle.Assigned(VehicleId vehicle) ->
                    roster.assignVehicle(driver, vehicle, ActiveState.ACTIVE, ActiveState.ACTIVE, date.value());
            }
            if (entry.availability() == Availability.UNAVAILABLE) {
                roster.markDriverUnavailable(driver, date.value());
            }
        }
        unavailableVehicles.forEach(
                vehicle -> roster.markVehicleUnavailable(vehicle, ActiveState.ACTIVE, date.value()));
        if (!RosterDescription.of(roster).equals(description())) {
            throw new AssertionError("the commands reached " + RosterDescription.of(roster) + ", not " + description());
        }
        return saveInMemory(roster);
    }
}
