package com.dispatchflow.access.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.List;

/**
 * Access's answer on whether accounts may drive (DL §2.2): Fleet asks before it registers,
 * rosters or assigns a driver, and Planning before it hands a route over or publishes (FR-06,
 * FR-54, FR-302, BR-20). It also lists the accounts that may drive, which Fleet's driver form picks
 * from (FR-06).
 */
public interface Accounts {

    /**
     * One account's standing now.
     *
     * @param account the account
     * @return its standing
     * @throws NotFound when no account has the ID
     */
    AccountStanding standingOf(AccountId account);

    /**
     * Several accounts' standings now, in one read.
     *
     * @param accounts the accounts; an ID named twice is answered twice
     * @return one standing per ID asked, in the order asked; empty when none is asked
     * @throws NotFound naming the first ID asked that no account has
     */
    List<AccountStanding> standingsOf(List<AccountId> accounts);

    /**
     * Every account that is active and holds the Driver role now, which Fleet's driver form picks
     * the account of a new driver from (FR-06). Access doesn't know Fleet's driver records, so the
     * accounts already keying one are among them, and Fleet leaves those out.
     *
     * @return the accounts, in the order of their addresses' characters ({@link
     *     String#compareTo}), so the order is the same in every database; empty when none
     */
    List<DriverAccount> activeDriverAccounts();
}
