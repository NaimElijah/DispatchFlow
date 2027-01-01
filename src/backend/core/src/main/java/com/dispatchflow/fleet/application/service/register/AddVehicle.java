package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher registers a vehicle with its capacities, its start and end depots, a display name
 * and a plate (FR-05, FR-131, FR-198). The register holds at most 15 active vehicles (BR-36), and
 * their names and plates are unique (BR-48).
 *
 * <p>{@link AddVehicleChange} holds the transaction, which adds the vehicle, stores the register and
 * writes the audit record of its success (ADR-129). A refused add rolls the change back, and the use
 * case then records the refusal in a transaction of its own, through {@link Refusals} (NFR-23,
 * ADR-110, ADR-149, ADR-150). The record names no vehicle, since none was made.
 * A stale version's refusal is instead recorded by the call wrapper, which names no vehicle either.
 *
 * <p>The details go in as plain values, a {@link ProposedVehicle}, and become the domain's inside the
 * recorded attempt, so a value the domain refuses leaves an audit record (ADR-160).
 */
public final class AddVehicle {

    private final AddVehicleChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the add's transaction
     * @param auditLog the audit trail, which a refused add is recorded in
     * @param clock the time a refused add is recorded at
     */
    public AddVehicle(AddVehicleChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Registers the vehicle.
     *
     * @param actor the dispatcher
     * @param vehicle its name, plate, capacities and depots, as the request gave them
     * @param expected the register's version the caller last read, or empty before the register is
     *     first stored, which sends {@code If-None-Match: *} (BR-76)
     * @return the new vehicle's ID, with the register's version its add stored, for the answer's
     *     {@code ETag}
     * @throws RuleViolation once its refused record is stored: for a refused value, as {@link
     *     ProposedVehicle#toDetails} says; then with Fleet's {@code FleetFull} when 15 vehicles are
     *     active (BR-36), {@code UnknownDepot} when the register has no active depot with the start
     *     or the end depot's ID (BR-40), so always before the register is first stored, or {@code
     *     DuplicateVehicleName} or {@code DuplicatePlate} when an active vehicle has the name or
     *     the plate (BR-48)
     * @throws StaleVersion when the register is not at {@code expected}, or changed before the save
     *     (BR-76)
     */
    public AddedVehicle add(Actor actor, ProposedVehicle vehicle, Optional<Version> expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(),
                () -> change.apply(actor, vehicle.toDetails(), expected));
    }
}
