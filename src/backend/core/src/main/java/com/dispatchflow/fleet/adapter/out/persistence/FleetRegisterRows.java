package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.register.Depot;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.Vehicle;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaFleetViews}: the register's depots, vehicles and version, each
 * read on its own without loading the aggregate (ADR-178, ADR-126 decision 6). Each row's getters
 * rebuild its domain values through the same code a load uses, so the adapter maps no column by
 * hand.
 */
interface FleetRegisterRows extends Repository<FleetRegister, UUID> {

    /**
     * The register's depots, active and retired, in the order they were added.
     *
     * @param key {@link FleetRegister#KEY}
     * @return each depot, or none before the register is first stored
     */
    @Query("select d from FleetRegister r join r.depots d where r.id = :key order by index(d)")
    List<Depot> depots(UUID key);

    /**
     * The register's vehicles, active and retired, in the order they were added.
     *
     * @param key {@link FleetRegister#KEY}
     * @return each vehicle, or none before the register is first stored
     */
    @Query("select v from FleetRegister r join r.vehicles v where r.id = :key order by index(v)")
    List<Vehicle> vehicles(UUID key);

    /**
     * The register's version.
     *
     * @param key {@link FleetRegister#KEY}
     * @return the stored version, or empty before the register is first stored
     */
    @Query("select r.storedVersion from FleetRegister r where r.id = :key")
    Optional<Long> version(UUID key);
}
