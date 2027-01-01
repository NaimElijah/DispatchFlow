package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import java.util.Optional;

/**
 * Whether a driver may be rostered: Access's answer on the account combined with the driver
 * record's own state (ADR-062, DL §4.2). A driver with no record, or a retired or anonymized one,
 * is not active, whatever Access answers.
 */
final class DriverActivity {

    private DriverActivity() {}

    /**
     * Returns whether the driver is active, counting both the driver record and the account.
     *
     * @param record the driver record, if the account has one
     * @param activeAccount Access's answer that the account is active and holds the Driver role
     * @return {@link ActiveState#ACTIVE} when both are active, else {@link ActiveState#NOT_ACTIVE}
     */
    static ActiveState activeStateOf(Optional<Driver> record, boolean activeAccount) {
        return activeAccount && hasActiveRecord(record) ? ActiveState.ACTIVE : ActiveState.NOT_ACTIVE;
    }

    /**
     * Whether a driver record is active: not retired and not anonymized.
     *
     * @param record the driver record, if the account has one
     * @return {@code true} for an active record
     */
    static boolean hasActiveRecord(Optional<Driver> record) {
        return record.filter(driver -> driver.status() instanceof DriverStatus.Active)
                .isPresent();
    }
}
