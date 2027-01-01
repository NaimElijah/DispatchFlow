package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.fleet.domain.roster.StoredRosterEntry;
import com.dispatchflow.shared.DeliveryDate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaFleetViews#getRoster}: a date's roster version, its entries and
 * its unavailable vehicles, each read on its own, never by loading the {@code DayRoster} (ADR-178
 * decision 4). The version and the entries are read by their paths; the unavailable vehicles are
 * read with SQL, as bare keys. An entry comes back as its stored form, whose {@code toRosterEntry}
 * rebuilds the domain's record (decision 2), so the adapter maps no entry column by hand.
 */
interface RosterRows extends Repository<DayRoster, UUID> {

    /**
     * The date's roster version.
     *
     * @param date the delivery date, which the table keeps unique
     * @return the stored version, or empty when nobody rostered the date
     */
    @Query("select r.storedVersion from DayRoster r where r.date = :date")
    Optional<Long> findVersion(DeliveryDate date);

    /**
     * The date's entries, in the order the drivers were rostered.
     *
     * @param date the delivery date
     * @return each entry's stored form, or none when nobody rostered the date
     */
    @Query("select e from DayRoster r join r.entries e where r.date = :date order by index(e)")
    List<StoredRosterEntry> listEntries(DeliveryDate date);

    /**
     * The keys of the vehicles marked unavailable on the date, in the order they were marked. It is
     * SQL and returns bare keys. In JPQL, Spring Data would take {@code VehicleId} for a projection
     * and look for a path to fill its constructor from, and a converted column has none.
     *
     * @param date the delivery date
     * @return the vehicles' keys, or none
     */
    @Query(value = """
            SELECT u.vehicle FROM fleet.unavailable_vehicle u
            JOIN fleet.day_roster r ON r.id = u.day_roster_id
            WHERE r.date = :date
            ORDER BY u.position
            """, nativeQuery = true)
    List<UUID> listUnavailableVehicles(LocalDate date);
}
