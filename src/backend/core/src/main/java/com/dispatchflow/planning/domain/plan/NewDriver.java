package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.shared.AccountId;
import java.util.Objects;

/**
 * The driver a route is handed to, as Access and Fleet answer before the hand-over, once hand-overs
 * are built (FR-302, DL §4.4). Whether the hand-over breaks their shift comes from the optimizer's
 * evaluation instead (FR-304, ADR-101).
 *
 * @param driver the driver's account
 * @param isActiveDriver whether the account is active and holds the Driver role
 * @param isAvailable whether the driver is on the roster of the plan's date and not marked
 *     unavailable
 */
public record NewDriver(AccountId driver, boolean isActiveDriver, boolean isAvailable) {

    /** Checks the driver is present. */
    public NewDriver {
        Objects.requireNonNull(driver, "driver");
    }
}
