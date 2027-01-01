package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher sets a driver's shift on a date (FR-54, FR-190). A driver not yet on the roster is
 * added, available, with their vehicle not set, so a later fill may give them their default vehicle
 * (FR-79). Neither end may fall in the hour the clock skips (BR-111). A date with no roster yet is
 * opened, and stored with the shift.
 *
 * <p>The shift's hours come plain from the request, and are built here inside the recorded attempt,
 * so a refused pair leaves an audit record (ADR-160 decision 8). {@link ChangeShiftChange} holds
 * the transaction, which stores the roster and writes the audit record of its success (ADR-129). A
 * refused change rolls back, and the use case then records the refusal in a transaction of its own,
 * through {@link Refusals} (NFR-23, ADR-110, ADR-149, ADR-150). A success names the roster and the
 * driver. A rule's refusal names the driver, and a stale version's, which the call wrapper records,
 * names the roster (ADR-220).
 */
public final class ChangeShift {

    private final ChangeShiftChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public ChangeShift(ChangeShiftChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Sets the shift.
     *
     * @param actor the signed-in user acting
     * @param date the roster's date
     * @param driver the driver's account
     * @param start when the shift starts, a wall-clock time in Israel on the date
     * @param end when it ends
     * @param expected the version of the date's roster the caller last read, or empty for a date
     *     with none yet, which sends {@code If-None-Match: *} (BR-76)
     * @return the roster's version once stored
     * @throws RuleViolation once its refused record is stored: with the kernel's {@code
     *     DateOutOfRange} for a date the calendar can't hold; with Fleet's {@code InvalidShift}
     *     when the end is not after the start (FR-190); {@code DateInPast} for a past date
     *     (BR-142); {@code NotAnActiveDriver} when the driver is not active; or the kernel's {@code
     *     NonexistentLocalTime} when the shift starts or ends in the hour the clock skips (BR-111)
     * @throws NotFound when no account has the driver's ID, once its refused record is stored
     * @throws StaleVersion when the roster is no longer at {@code expected}, or changed before the
     *     save (BR-76)
     */
    public Version change(
            Actor actor, LocalDate date, AccountId driver, LocalTime start, LocalTime end, Optional<Version> expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(driver)),
                () -> change.apply(actor, DeliveryDate.of(date), driver, ShiftHours.of(start, end), expected));
    }
}
