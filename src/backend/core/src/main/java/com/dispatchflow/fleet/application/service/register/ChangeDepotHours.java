package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher sets or clears an active depot's opening hours, one opening and one closing time for
 * every date (FR-129, BR-46, ADR-103).
 *
 * <p>{@link ChangeDepotHoursChange} holds the transaction, which changes the hours, saves the
 * register and writes the audit record of its success (ADR-129). A refused change rolls the change
 * back, and the use case then records the refusal in a transaction of its own, through {@link
 * Refusals}, naming the depot (NFR-23, ADR-110, ADR-149, ADR-150). A stale version's refusal is
 * instead recorded by the call wrapper, and names no record (ADR-162).
 *
 * <p>The hours go in as a plain value and become a {@link DepotHours} inside the recorded attempt,
 * so hours whose closing time is not after the opening time are refused and recorded (ADR-160).
 */
public final class ChangeDepotHours {

    private final ChangeDepotHoursChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public ChangeDepotHours(ChangeDepotHoursChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Changes the hours.
     *
     * @param actor the dispatcher
     * @param depot the depot
     * @param hours the new hours, as the request gave them, or empty for none
     * @param expected the register's version the caller last read (BR-76)
     * @return the register's version once saved, for the answer's {@code ETag}
     * @throws NotFound when no register is stored yet, once its refused record is stored
     * @throws RuleViolation with Fleet's {@code UnknownDepot} when no active depot has the ID, or
     *     {@code InvalidDepotHours} when the closing time is not after the opening time, once its
     *     refused record is stored
     * @throws StaleVersion when the register changed since {@code expected}
     */
    public Version change(Actor actor, DepotId depot, Optional<ProposedDepotHours> hours, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(depot)),
                () -> change.apply(
                        actor,
                        depot,
                        hours.map(proposed -> DepotHours.of(proposed.opens(), proposed.closes())),
                        expected));
    }
}
