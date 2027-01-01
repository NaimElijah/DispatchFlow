package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher changes an active driver's name, phone and defaults (FR-06, FR-56, FR-189). A
 * changed default applies to dates filled later, and never to a value a roster already holds
 * (FR-79).
 *
 * <p>{@link ChangeDriverDetailsChange} holds the transaction, which changes the driver and writes
 * the audit record of its success (ADR-129). A refused change rolls it back, and the use case then
 * records the refusal, naming the driver, in a transaction of its own, through {@link Refusals}
 * (NFR-23, ADR-110, ADR-149, ADR-150). A stale version's refusal is instead recorded by the call
 * wrapper, and names the driver too (ADR-162).
 */
public final class ChangeDriverDetails {

    private final ChangeDriverDetailsChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public ChangeDriverDetails(ChangeDriverDetailsChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Changes the driver's details.
     *
     * @param actor the dispatcher
     * @param account the driver's account
     * @param proposed the driver's new details, all of them, as the request gave them
     * @param expected the version of the driver record the caller last read (BR-76)
     * @return the driver's version once saved, for the answer's {@code ETag}
     * @throws RuleViolation once its refused record is stored: for a refused value, as {@link
     *     ProposedDriver#toContact} and {@link ProposedDriver#toDefaultShift} say; then with
     *     Fleet's {@code NotAnActiveDriver} when the driver is retired or anonymized
     * @throws NotFound when no driver record has the account's ID, once its refused record is stored
     * @throws StaleVersion when the driver record is no longer at {@code expected}, or changed
     *     before the save (BR-76)
     */
    public Version change(Actor actor, AccountId account, ProposedDriver proposed, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(account)),
                () -> change.apply(
                        actor,
                        account,
                        proposed.toContact(),
                        proposed.toDefaultShift(),
                        proposed.defaultVehicle(),
                        expected));
    }
}
