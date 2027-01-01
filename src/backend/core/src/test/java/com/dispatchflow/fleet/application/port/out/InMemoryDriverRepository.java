package com.dispatchflow.fleet.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The driver records, in memory, for application tests. It does to a driver what the JPA adapter's
 * writes do: {@link #add} refuses an account that already keys one with {@code StaleVersion}, as a
 * losing first save does, and {@link #save} refuses a driver whose version moved since it was
 * loaded. Both publish the driver's events and move its version, by {@link
 * com.dispatchflow.shared.AsSaved#saveInMemory} (ADR-126, ADR-127).
 */
public final class InMemoryDriverRepository implements DriverRepository {

    private static final String KIND = Driver.class.getSimpleName();

    private final Map<AccountId, Driver> drivers = new LinkedHashMap<>();
    private final Map<AccountId, Version> storedVersions = new LinkedHashMap<>();

    /**
     * Keeps a driver a test built and saved, at the version it was saved at.
     *
     * @param saved the driver, saved at least once
     * @return this repository
     */
    public InMemoryDriverRepository addSaved(Driver saved) {
        keep(saved);
        return this;
    }

    /**
     * The version a driver was last stored at. {@link #find} hands out the live instance, so a test
     * reads this to tell a {@code Change} that saved from one that only changed the loaded driver.
     *
     * @param account the driver's account
     * @return the stored version, or empty when the account keys no driver
     */
    public Optional<Version> storedVersion(AccountId account) {
        return Optional.ofNullable(storedVersions.get(account));
    }

    @Override
    public Optional<Driver> find(AccountId id) {
        return Optional.ofNullable(drivers.get(id));
    }

    @Override
    public List<Driver> listByIds(Collection<AccountId> ids) {
        return ids.stream()
                .distinct()
                .map(drivers::get)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<Driver> listAll() {
        return List.copyOf(drivers.values());
    }

    @Override
    public List<AccountId> listIdsDueForAnonymization(Instant now) {
        throw new UnsupportedOperationException("no test of a dispatcher's use case reads the drivers due");
    }

    @Override
    public void add(Driver driver) {
        if (driver.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a driver never saved");
        }
        if (drivers.containsKey(driver.id())) {
            throw new StaleVersion(KIND, driver.id().value());
        }
        keep(saveInMemory(driver));
    }

    @Override
    public void save(Driver driver) {
        if (!driver.version().equals(storedVersions.get(driver.id()))) {
            throw new StaleVersion(KIND, driver.id().value());
        }
        keep(saveInMemory(driver));
    }

    private void keep(Driver driver) {
        drivers.put(driver.id(), driver);
        storedVersions.put(driver.id(), driver.version());
    }
}
