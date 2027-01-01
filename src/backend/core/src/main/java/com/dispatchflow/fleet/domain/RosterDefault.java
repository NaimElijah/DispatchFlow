package com.dispatchflow.fleet.domain;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.VehicleId;
import java.util.Objects;
import java.util.Optional;

/**
 * What one driver's records give a date by default: their shift hours, if the date has any, and
 * their default vehicle (FR-06, FR-79, FR-189, ADR-103), with whether the driver may be rostered.
 * {@link com.dispatchflow.fleet.domain.driver.Driver#rosterDefaultOn} builds it, and {@link
 * com.dispatchflow.fleet.domain.roster.DayRoster#fill} uses it for the values a dispatcher has not
 * set.
 *
 * @param driver the driver
 * @param hours the shift hours for that date's weekday, or the default shift; empty on a weekday the
 *     driver's weekly shifts give no shift, so a fill adds no entry for them but still gives the
 *     default vehicle to an entry they already have whose vehicle is not set
 * @param vehicle the driver's default vehicle
 * @param driverActiveState Access's answer on the account combined with the driver record's state
 *     (ADR-062): a fill skips a driver who is not {@link ActiveState#ACTIVE}
 */
public record RosterDefault(
        AccountId driver, Optional<ShiftHours> hours, VehicleId vehicle, ActiveState driverActiveState) {

    /** Checks every field is present. */
    public RosterDefault {
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(hours, "hours");
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(driverActiveState, "driverActiveState");
    }

    /**
     * Returns the default of a date that gets a shift: its hours and the driver's default vehicle.
     *
     * @param driver the driver
     * @param hours the shift hours the date gets
     * @param vehicle the driver's default vehicle
     * @param driverActiveState whether the driver may be rostered
     * @return the default
     */
    public static RosterDefault forWorkday(
            AccountId driver, ShiftHours hours, VehicleId vehicle, ActiveState driverActiveState) {
        return new RosterDefault(driver, Optional.of(hours), vehicle, driverActiveState);
    }

    /**
     * The default of a weekday the driver's weekly shifts leave off: no hours, and the vehicle only.
     *
     * @param driver the driver
     * @param vehicle the driver's default vehicle
     * @param driverActiveState whether the driver may be rostered
     * @return the default
     */
    public static RosterDefault forDayOff(AccountId driver, VehicleId vehicle, ActiveState driverActiveState) {
        return new RosterDefault(driver, Optional.empty(), vehicle, driverActiveState);
    }
}
