package com.dispatchflow.access.application.port.out;

import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * An account and the address it signs in with, as {@link UserAccountRepository#activeHoldersOf}
 * reads them for a list of accounts that hold a role, such as the Driver accounts the driver form
 * picks from (FR-06). It holds an address, so it prints redacted (NFR-19).
 *
 * @param account the account
 * @param address the address it signs in with
 */
public record AccountAddress(AccountId account, EmailAddress address) implements PersonalData {

    /** Checks both parts are present. */
    public AccountAddress {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(address, "address");
    }

    /**
     * A form that hides the address.
     *
     * @return {@code AccountAddress[redacted]}
     */
    @Override
    public String toString() {
        return "AccountAddress[redacted]";
    }
}
