package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher records that a rostered driver drives no vehicle on a date; they still work their
 * shift (FR-54). The choice counts as set, so a fill leaves it alone (FR-79). A date with no roster
 * yet is opened empty, never saved, so the domain answers a driver who is not on it.
 *
 * <p>{@link UnassignVehicleChange} holds the transaction, which stores the roster and writes the
 * audit record of its success (ADR-129). A refused change rolls back, and the use case then records
 * the refusal in a transaction of its own, through {@link Refusals} (NFR-23, ADR-110, ADR-149,
 * ADR-150). A success names the roster and the driver. A rule's refusal names the driver, and a
 * stale version's, which the call wrapper records, names the roster (ADR-220).
 */
public final class UnassignVehicle {

    private final UnassignVehicleChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public UnassignVehicle(UnassignVehicleChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Takes the vehicle off the driver.
     *
     * @param actor the signed-in user acting
     * @param date the roster's date
     * @param driver the driver's account
     * @param expected the version of the date's roster the caller last read, or empty for a date
     *     with none yet, which sends {@code If-None-Match: *} (BR-76)
     * @return the roster's version once stored
     * @throws RuleViolation once its refused record is stored: with the kernel's {@code
     *     DateOutOfRange} for a date the calendar can't hold, or Fleet's {@code DateInPast} for a
     *     past date (BR-142) or {@code DriverNotRostered} when the driver has no shift that date
     * @throws StaleVersion when the roster is no longer at {@code expected}, or changed before the
     *     save (BR-76)
     */
    public Version unassign(Actor actor, LocalDate date, AccountId driver, Optional<Version> expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(driver)),
                () -> change.apply(actor, DeliveryDate.of(date), driver, expected));
    }
}
