package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.driver.Driver;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaFleetViews#drivers}: every driver's columns, and every weekly
 * shift, each read by its path and never by loading a driver (ADR-178 decision 4). They answer in no
 * order: {@link Drivers#inRegistrationOrder} gives it, from a column the entity doesn't map.
 */
interface DriverRows extends Repository<Driver, UUID> {

    /**
     * Every driver record, in any state.
     *
     * @return each driver's row, in no order
     */
    @Query("select new com.dispatchflow.fleet.adapter.out.persistence.StoredDriverRow("
            + "d.id, cast(d.status as String), d.retiredAt, d.anonymizedAt, d.contact, d.defaultShift, "
            + "d.defaultVehicle, d.storedVersion) from Driver d")
    List<StoredDriverRow> all();

    /**
     * Every weekday of every driver's weekly shifts.
     *
     * @return each weekday's row, in no order
     */
    @Query("select new com.dispatchflow.fleet.adapter.out.persistence.StoredWeeklyShiftRow("
            + "d.id, key(w), value(w)) from Driver d join d.weeklyShifts w")
    List<StoredWeeklyShiftRow> weeklyShifts();
}
