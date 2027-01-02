package com.dispatchflow.access.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.List;
import java.util.Set;

/**
 * Access's answer on whether accounts may drive (DL §2.2). Fleet asks before it registers, rosters
 * or assigns a driver, and turns the answer into its {@code ActiveState}; it asks again each time
 * it reads a date's roster (FR-06, FR-54). Once publishing a plan and accepting a proposal are
 * built, Planning asks before either, for BR-20's Driver role in its {@code RouteStaffing} and
 * {@code VehicleAsSolved} (BR-20, BR-64). Once hand-overs are built, a hand-over reads the answer
 * through Fleet's {@code AssignabilityFact} instead (FR-302, ADR-062). Access also lists the
 * accounts that may drive, which Fleet's driver form picks from (FR-06).
 */
public interface Accounts {

    /**
     * Whether one account is an active driver now: the account is active and holds the Driver
     * role.
     *
     * @param account the account
     * @return {@code true} when the account is active and holds the Driver role
     * @throws NotFound when no account has the ID
     */
    boolean isActiveDriver(AccountId account);

    /**
     * Which of several accounts are active drivers now, in one read.
     *
     * @param accounts the accounts asked about; an ID asked twice is answered once
     * @return the asked accounts that are active and hold the Driver role, unmodifiable and in no
     *     particular order; empty when none is asked or none is an active driver
     * @throws NotFound naming the first ID asked that no account has
     */
    Set<AccountId> activeDriversAmong(List<AccountId> accounts);

    /**
     * Every account that is active and holds the Driver role now, which Fleet's driver form picks
     * the account of a new driver from (FR-06). Access doesn't know Fleet's driver records, so the
     * accounts already keying one are among them, and Fleet leaves those out.
     *
     * @return the accounts, in the order of their addresses' characters ({@link
     *     String#compareTo}), so the order is the same in every database; empty when none
     */
    List<DriverAccount> listActiveDrivers();
}
