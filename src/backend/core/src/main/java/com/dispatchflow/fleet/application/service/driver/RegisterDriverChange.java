package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link RegisterDriver}: it asks Access whether the account is an active driver,
 * reads the account's driver record, if any, stores the new one and writes the audit record of its
 * success, all in one transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class RegisterDriverChange {

    private final DriverRepository drivers;
    private final Accounts accounts;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param drivers where the driver records are kept
     * @param accounts Access's answer on whether an account is an active driver (ADR-062)
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public RegisterDriverChange(DriverRepository drivers, Accounts accounts, Clock clock, AuditLog auditLog) {
        this.drivers = drivers;
        this.accounts = accounts;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Registers the driver.
     *
     * @param actor the dispatcher
     * @param account the account the record is keyed by
     * @param contact their name and phone
     * @param defaultShift the shift hours a date gets by default
     * @param defaultVehicle the vehicle a date gets by default
     * @return the account, with the version its driver record was stored at
     * @throws NotFound when no account has the ID
     * @throws RuleViolation with Fleet's {@code DriverAlreadyRegistered} when the account has a
     *     driver record, or {@code NotAnActiveDriver} when it is not active or holds no Driver role
     * @throws StaleVersion when another call stored a driver for the account first
     */
    public RegisteredDriver apply(
            Actor actor, AccountId account, DriverContact contact, ShiftHours defaultShift, VehicleId defaultVehicle) {
        ActiveState state = accounts.isActiveDriver(account) ? ActiveState.ACTIVE : ActiveState.NOT_ACTIVE;
        Driver driver = Driver.register(account, contact, defaultShift, defaultVehicle, state, drivers.find(account));
        drivers.add(driver);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(account)));
        return new RegisteredDriver(account, driver.version());
    }
}
