package com.dispatchflow.access.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * An active account that holds the Driver role, as Fleet's driver form lists it to pick the account
 * a new driver record is keyed by (FR-06, DL §4.2). A Dispatcher may read the company's users (the
 * permission matrix), so the form may show the address; it holds that address, so it prints
 * redacted (NFR-19).
 *
 * @param account the account
 * @param address the address it signs in with, in its canonical form
 */
public record DriverAccount(AccountId account, String address) implements PersonalData {

    /** Checks both parts are present. */
    public DriverAccount {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(address, "address");
    }

    /**
     * A form that hides the address.
     *
     * @return {@code DriverAccount[redacted]}
     */
    @Override
    public String toString() {
        return "DriverAccount[redacted]";
    }
}
