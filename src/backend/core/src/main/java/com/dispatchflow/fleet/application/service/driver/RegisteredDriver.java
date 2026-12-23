package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Version;
import java.util.Objects;

/**
 * A newly registered driver, with the version their first entity tag carries (BR-76, ADR-157): the
 * 201's {@code ETag} sends it, and their next change returns it as {@code If-Match}.
 *
 * @param account the account that keys the driver's record
 * @param version the version the record was stored at
 */
public record RegisteredDriver(AccountId account, Version version) {

    /** Checks both parts are present. */
    public RegisteredDriver {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(version, "version");
    }
}
