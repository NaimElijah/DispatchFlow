package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher registers a driver for an account that is active and holds the Driver role, with
 * their name and phone, their default shift and their default vehicle, which are the default for a
 * date (FR-06, FR-132, FR-189). Whether the vehicle is active is not checked here: a fill skips a
 * driver whose default vehicle is not.
 *
 * <p>{@link RegisterDriverChange} holds the transaction, which stores the driver and writes the
 * audit record of its success (ADR-129). A refused registration rolls the change back, and the use
 * case then records the refusal in a transaction of its own, through {@link Refusals} (NFR-23,
 * ADR-110, ADR-149, ADR-150). Either record names the account, which the request names.
 */
public final class RegisterDriver {

    private final RegisterDriverChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the registration's transaction
     * @param auditLog the audit trail, which a refused registration is recorded in
     * @param clock the time a refused registration is recorded at
     */
    public RegisterDriver(RegisterDriverChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Registers the driver.
     *
     * @param actor the dispatcher
     * @param account the account the record is keyed by
     * @param driver their name, phone and defaults, as the request gave them
     * @return the account, with the version its driver record was stored at
     * @throws RuleViolation once its refused record is stored: for a refused value, as {@link
     *     ProposedDriver#toContact} and {@link ProposedDriver#toDefaultShift} say; then with
     *     Fleet's {@code DriverAlreadyRegistered} when the account has a driver record, or {@code
     *     NotAnActiveDriver} when it is not active or holds no Driver role
     * @throws NotFound when no account has the ID, once its refused record is stored
     * @throws StaleVersion when another call registered the account's driver first; the call wrapper
     *     runs the call again, which then answers {@code DriverAlreadyRegistered} (ADR-140)
     */
    public RegisteredDriver register(Actor actor, AccountId account, ProposedDriver driver) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(account)),
                () -> change.apply(
                        actor, account, driver.toContact(), driver.toDefaultShift(), driver.defaultVehicle()));
    }
}
