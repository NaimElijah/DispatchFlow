package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher renames an active depot and sets or clears its location (FR-04, FR-130, FR-197).
 * Here a location is a point on the map; once setting a depot's location by address is built, an
 * address can give it too (FR-130).
 *
 * <p>{@link ChangeDepotChange} holds the transaction, which changes the depot, saves the register
 * and writes the audit record of its success (ADR-129). A refused change rolls the change back, and
 * the use case then records the refusal in a transaction of its own, through {@link Refusals},
 * naming the depot (NFR-23, ADR-110, ADR-149, ADR-150). A stale version's refusal is instead
 * recorded by the call wrapper, and names no record (ADR-162).
 *
 * <p>The name goes in as a plain value and becomes a {@link DepotName} inside the recorded attempt,
 * so a name the domain refuses leaves an audit record; a location is a {@link GeoPoint}, whose
 * coordinates the contract fully checks, so the controller builds it (ADR-160).
 */
public final class ChangeDepot {

    private final ChangeDepotChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public ChangeDepot(ChangeDepotChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Changes the depot.
     *
     * @param actor the dispatcher
     * @param depot the depot
     * @param name its new name, as the request gave it
     * @param location its location, or empty to clear it (FR-130)
     * @param expected the register's version the caller last read (BR-76)
     * @return the register's version once saved, for the answer's {@code ETag}
     * @throws NotFound when no register is stored yet, once its refused record is stored
     * @throws RuleViolation with Fleet's {@code UnknownDepot} when no active depot has the ID, {@code
     *     BlankDepotName} for a blank name, or the kernel's {@code TextTooLong} or {@code
     *     TextHasForbiddenCharacters}, once its refused record is stored; the name's refusals name
     *     their field (ADR-215)
     * @throws StaleVersion when the register changed since {@code expected}
     */
    public Version change(Actor actor, DepotId depot, String name, Optional<GeoPoint> location, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(depot)),
                () -> change.apply(
                        actor,
                        depot,
                        RuleViolation.buildOrRefuseField("name", () -> DepotName.of(name)),
                        location,
                        expected));
    }
}
