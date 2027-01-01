package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.register.FleetRegister;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaFleetViews#getFleetRegister}: depots, vehicles and version,
 * each read on its own and by the value's path, never by loading the aggregate (ADR-178 decision 4,
 * ADR-126 decision 6). A scalar column, the converted name and the embeddable records each come
 * back rebuilt through their own mapping, so the adapter maps no column by hand.
 */
interface FleetRegisterRows extends Repository<FleetRegister, UUID> {

    /**
     * The register's depots, active and retired, in the order they were added.
     *
     * @param key {@link FleetRegister#KEY}
     * @return each depot's row, or none before the register is first stored
     */
    @Query("select new com.dispatchflow.fleet.adapter.out.persistence.StoredDepotRow("
            + "d.id, d.name, d.location, d.hours, d.retiredAt) "
            + "from FleetRegister r join r.depots d where r.id = :key order by index(d)")
    List<StoredDepotRow> listDepots(UUID key);

    /**
     * The register's vehicles, active and retired, in the order they were added.
     *
     * @param key {@link FleetRegister#KEY}
     * @return each vehicle's row, or none before the register is first stored
     */
    @Query("select new com.dispatchflow.fleet.adapter.out.persistence.StoredVehicleRow("
            + "v.id, v.details, v.retiredAt) "
            + "from FleetRegister r join r.vehicles v where r.id = :key order by index(v)")
    List<StoredVehicleRow> listVehicles(UUID key);

    /**
     * The register's version.
     *
     * @param key {@link FleetRegister#KEY}
     * @return the stored version, or empty before the register is first stored
     */
    @Query("select r.storedVersion from FleetRegister r where r.id = :key")
    Optional<Long> findVersion(UUID key);
}
