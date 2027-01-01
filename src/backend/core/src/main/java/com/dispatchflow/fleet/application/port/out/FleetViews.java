package com.dispatchflow.fleet.application.port.out;

import com.dispatchflow.shared.DeliveryDate;
import java.util.List;

/**
 * The read models of Fleet's screens: the register, the drivers and a date's roster (DL §3.6,
 * CQRS-lite). It never returns an aggregate.
 */
public interface FleetViews {

    /**
     * Returns the register, retired records included (FR-56, FR-193).
     *
     * @return every depot and vehicle; no depot, no vehicle and no version before the register is
     *     first stored
     */
    RegisterView getFleetRegister();

    /**
     * Returns every driver record, retired and anonymized ones included (FR-56).
     *
     * @return the drivers, in the order they were registered, as the register lists its vehicles
     */
    List<DriverView> listDrivers();

    /**
     * Returns one date's roster (FR-54, FR-79). Each line's status is the driver record's alone:
     * {@code RETIRED}, {@code ANONYMIZED}, or {@code ACTIVE} for an active record, which {@code
     * RosterQueries} turns into {@code NOT_A_DRIVER} when Access answers that the account is not an
     * active Driver (ADR-062). The role lives in Access, so this port can't read it. A rostered
     * driver with no record reads as {@code NOT_A_DRIVER}.
     *
     * @param date the date
     * @return the roster, empty and with no version for a date nobody rostered
     */
    RosterView getRoster(DeliveryDate date);
}
