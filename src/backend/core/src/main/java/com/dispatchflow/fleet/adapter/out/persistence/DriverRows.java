package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.driver.Driver;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaFleetViews#listDrivers} and the statuses of {@link
 * JpaFleetViews#getRoster}: drivers' columns, and every weekly shift, each read by its path and
 * never by loading a driver (ADR-178 decision 4). They answer in no order: {@link
 * Drivers#listIdsInRegistrationOrder} gives the registration order, from a column the entity
 * doesn't map.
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
    List<StoredDriverRow> listAll();

    /**
     * The statuses of some accounts' driver records, in any state, for the roster's lines. It selects
     * only the key, the status and its two times, never the contact or the defaults, so a damaged
     * phone can't make a roster unreadable and no personal field is read for a status.
     *
     * @param ids the accounts asked about
     * @return the status columns of each one that has a record, in no order
     */
    @Query("select d.id as id, cast(d.status as String) as status, d.retiredAt as retiredAt, "
            + "d.anonymizedAt as anonymizedAt from Driver d where d.id in :ids")
    List<StatusRow> listStatuses(Collection<UUID> ids);

    /** A driver record's status columns, which {@code DriverStatus.ofStored} rebuilds (ADR-178). */
    interface StatusRow {

        /**
         * The driver's account.
         *
         * @return its key
         */
        UUID getId();

        /**
         * The stored status's name.
         *
         * @return {@code ACTIVE}, {@code RETIRED} or {@code ANONYMIZED}
         */
        String getStatus();

        /**
         * When the driver was retired, if they were.
         *
         * @return the time, or null
         */
        @Nullable
        Instant getRetiredAt();

        /**
         * When the driver's personal fields were removed, if they were.
         *
         * @return the time, or null
         */
        @Nullable
        Instant getAnonymizedAt();
    }

    /**
     * Every weekday of every driver's weekly shifts.
     *
     * @return each weekday's row, in no order
     */
    @Query("select new com.dispatchflow.fleet.adapter.out.persistence.StoredWeeklyShiftRow("
            + "d.id, key(w), value(w)) from Driver d join d.weeklyShifts w")
    List<StoredWeeklyShiftRow> listWeeklyShifts();
}
