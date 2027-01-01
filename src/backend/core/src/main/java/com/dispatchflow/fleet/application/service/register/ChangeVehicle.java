package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher changes an active vehicle's details, which later plans use (FR-05, FR-56, FR-306).
 * Names and plates stay unique among active vehicles (BR-48).
 *
 * <p>{@link ChangeVehicleChange} holds the transaction, which changes the vehicle, saves the register
 * and writes the audit record of its success (ADR-129). A refused change rolls the change back, and
 * the use case then records the refusal in a transaction of its own, through {@link Refusals},
 * naming the vehicle (NFR-23, ADR-110, ADR-149, ADR-150). A stale version's refusal is instead
 * recorded by the call wrapper, and names no record (ADR-162).
 *
 * <p>The details go in as plain values, a {@link ProposedVehicle}, and become the domain's inside the
 * recorded attempt, so a value the domain refuses leaves an audit record (ADR-160).
 */
public final class ChangeVehicle {

    private final ChangeVehicleChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the change's transaction
     * @param auditLog the audit trail, which a refused change is recorded in
     * @param clock the time a refused change is recorded at
     */
    public ChangeVehicle(ChangeVehicleChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Changes the vehicle.
     *
     * @param actor the dispatcher
     * @param vehicle the vehicle
     * @param proposed its new name, plate, capacities and depots, as the request gave them
     * @param expected the register's version the caller last read (BR-76)
     * @return the register's version once saved, for the answer's {@code ETag}
     * @throws NotFound when no register is stored yet, once its refused record is stored
     * @throws RuleViolation once its refused record is stored: for a refused value, as {@link
     *     ProposedVehicle#toDetails} says; then with Fleet's {@code UnknownVehicle} when the
     *     register has no such vehicle, {@code VehicleNotActive} when it is retired, {@code
     *     UnknownDepot} when either depot is not active (BR-40), or {@code DuplicateVehicleName} or
     *     {@code DuplicatePlate} when another active vehicle has the name or the plate (BR-48)
     * @throws StaleVersion when the register is no longer at {@code expected}, or changed before the
     *     save (BR-76)
     */
    public Version change(Actor actor, VehicleId vehicle, ProposedVehicle proposed, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(vehicle)),
                () -> change.apply(actor, vehicle, proposed.toDetails(), expected));
    }
}
