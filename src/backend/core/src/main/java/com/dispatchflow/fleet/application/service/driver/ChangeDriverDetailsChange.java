package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link ChangeDriverDetails}: it loads the driver, checks the version the caller
 * saw, changes the details, saves the driver and writes the audit record of its success, all in one
 * transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class ChangeDriverDetailsChange {

    private static final String KIND = Driver.class.getSimpleName();

    private final DriverRepository drivers;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param drivers where the driver records are kept
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public ChangeDriverDetailsChange(DriverRepository drivers, Clock clock, AuditLog auditLog) {
        this.drivers = drivers;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Changes the driver's details.
     *
     * @param actor the dispatcher
     * @param account the driver's account
     * @param contact their new name and phone
     * @param defaultShift the shift hours a date now gets by default
     * @param defaultVehicle the vehicle a date now gets by default
     * @param expected the version the caller saw (BR-76)
     * @return the driver's version once saved
     * @throws NotFound when no driver record has the account's ID
     * @throws RuleViolation with Fleet's {@code NotAnActiveDriver} when the driver is retired or
     *     anonymized
     * @throws StaleVersion when the driver record changed since {@code expected}
     */
    public Version apply(
            Actor actor,
            AccountId account,
            DriverContact contact,
            ShiftHours defaultShift,
            VehicleId defaultVehicle,
            Version expected) {
        Driver driver = drivers.find(account).orElseThrow(() -> new NotFound(KIND, account.value()));
        StaleVersion.requireCurrent(KIND, account.value(), driver.version(), expected);
        driver.changeDetails(contact, defaultShift, defaultVehicle);
        drivers.save(driver);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(account)));
        return driver.version();
    }
}
