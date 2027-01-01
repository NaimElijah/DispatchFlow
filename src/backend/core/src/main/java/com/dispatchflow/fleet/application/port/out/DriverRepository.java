package com.dispatchflow.fleet.application.port.out;

import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Where the driver records are kept, each keyed by its account's ID (DL §3.6, §4.2). Saving a
 * record also publishes the {@code DriverRetired} event it raised.
 */
public interface DriverRepository {

    /**
     * Returns the driver record of an account.
     *
     * @param id the driver's account
     * @return the record, or empty when the account has none
     */
    Optional<Driver> find(AccountId id);

    /**
     * Returns the driver records of several accounts, read at once, so a roster's drivers cost at
     * most one query whatever their number.
     *
     * @param ids the accounts
     * @return the records of those that have one, in no order
     */
    List<Driver> listByIds(Collection<AccountId> ids);

    /**
     * Returns every driver record, in any state. A roster fill reads their defaults (FR-79,
     * FR-189); {@code Driver.rosterDefaultOn} answers empty for one retired or anonymized.
     *
     * @return the records, in the order they were registered
     */
    List<Driver> listAll();

    /**
     * Returns the retired drivers whose retention may be over at an instant: retired at least a
     * year before it, and not yet anonymized (BR-98, NFR-184, ADR-075). {@code Driver.anonymize}
     * decides each one, in Israel's calendar. It answers IDs, so that each record can be loaded,
     * changed and saved in its own transaction.
     *
     * @param now the time of the retention job
     * @return their IDs, in any order; an anonymized driver is never among them
     */
    List<AccountId> listIdsDueForAnonymization(Instant now);

    /**
     * Stores a new driver record (DL §3.6).
     *
     * @param driver the new record, never saved
     * @throws StaleVersion when another call stored a driver for the account first
     */
    void add(Driver driver);

    /**
     * Stores a changed driver record with a version check, and publishes the events it raised in
     * the same transaction (DL §3.6, BR-76).
     *
     * @param driver the changed record
     * @throws StaleVersion when the stored record is no longer at the version it was loaded at
     */
    void save(Driver driver);
}
