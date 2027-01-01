package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.adapter.out.persistence.VersionedSave;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Keeps the drivers in {@code fleet.driver}, keyed by their accounts, and their weekly shifts in
 * {@code fleet.driver_weekly_shift}.
 *
 * <p>The registration order is the {@code registration_order} column, a number the database draws
 * when it inserts a driver's row, so a driver registered later sorts later. The entity doesn't map
 * it: no rule reads it, and only {@link #listAll()} and the drivers read, {@link
 * JpaFleetViews#listDrivers}, order by it.
 */
@Component
class JpaDriverRepository implements DriverRepository {

    private final Drivers drivers;
    private final VersionedSave versionedSave;

    /**
     * Creates the adapter.
     *
     * @param drivers the Spring Data interface
     * @param versionedSave the shared save, which moves the version by exactly 1
     */
    JpaDriverRepository(Drivers drivers, VersionedSave versionedSave) {
        this.drivers = Objects.requireNonNull(drivers, "drivers");
        this.versionedSave = Objects.requireNonNull(versionedSave, "versionedSave");
    }

    @Override
    public Optional<Driver> find(AccountId id) {
        return drivers.findById(id.value());
    }

    /**
     * {@inheritDoc}
     *
     * <p>It loads them with their weekly shifts in one query.
     */
    @Override
    public List<Driver> listByIds(Collection<AccountId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return drivers.findByIdIn(ids.stream().map(AccountId::value).toList());
    }

    /**
     * {@inheritDoc}
     *
     * <p>It reads the keys in order first, then loads those drivers with their weekly shifts in one
     * query, so reading them costs two queries however many drivers there are, and one when there
     * is none.
     */
    @Override
    public List<Driver> listAll() {
        List<UUID> order = drivers.listIdsInRegistrationOrder();
        if (order.isEmpty()) {
            return List.of();
        }
        Map<UUID, Driver> loaded = drivers.findByIdIn(order).stream()
                .collect(Collectors.toMap(driver -> driver.id().value(), Function.identity()));
        return order.stream()
                .map(key -> Objects.requireNonNull(
                        loaded.get(key), "a driver listed in registration order must load with the others"))
                .toList();
    }

    @Override
    public List<AccountId> listIdsDueForAnonymization(Instant now) {
        return drivers
                .listIdsDueForAnonymization(now, IsraelDateTime.ZONE.getId(), Driver.RETENTION.toString())
                .stream()
                .map(AccountId::of)
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>It goes through the shared save, which turns a first save that loses the race for the
     * account's key into {@code StaleVersion}.
     */
    @Override
    public void add(Driver driver) {
        versionedSave.save(driver, drivers::save);
    }

    @Override
    public void save(Driver driver) {
        versionedSave.save(driver, drivers::save);
    }
}
