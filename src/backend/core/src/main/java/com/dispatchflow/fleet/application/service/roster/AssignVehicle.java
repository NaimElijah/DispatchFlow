package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher gives a rostered driver a vehicle for a date (FR-54). On the date a driver drives at
 * most one vehicle and a vehicle has at most one driver, and the driver and the vehicle must both
 * be active when it is given (DL §4.2). Giving the vehicle they already drive changes nothing in
 * the roster but its version, which still moves (BR-76). A date with no roster yet has nobody on
 * it, so the assignment is refused and no roster is stored.
 *
 * <p>{@link AssignVehicleChange} holds the transaction, which stores the roster and writes the
 * audit record of its success (ADR-129). A refused assignment rolls back, and the use case then
 * records the refusal in a transaction of its own, through {@link Refusals} (NFR-23, ADR-110,
 * ADR-149, ADR-150). A success names the roster, the driver and the vehicle. A rule's refusal names
 * the driver and the vehicle, and a stale version's, which the call wrapper records, names the
 * roster (ADR-220).
 */
public final class AssignVehicle {

    private final AssignVehicleChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the assignment's transaction
     * @param auditLog the audit trail, which a refused assignment is recorded in
     * @param clock the time a refused assignment is recorded at
     */
    public AssignVehicle(AssignVehicleChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Assigns the vehicle.
     *
     * @param actor the signed-in user acting
     * @param date the roster's date
     * @param driver the driver's account
     * @param vehicle the vehicle
     * @param expected the version of the date's roster the caller last read, or empty for a date
     *     with none yet, which sends {@code If-None-Match: *} (BR-76)
     * @return the roster's version once stored
     * @throws RuleViolation once its refused record is stored: with the kernel's {@code
     *     DateOutOfRange} for a date the calendar can't hold; with Fleet's {@code DateInPast} for a
     *     past date (BR-142); {@code NotAnActiveDriver} or {@code VehicleNotActive} when either is
     *     not active; {@code DriverNotRostered} when the driver has no shift that date; {@code
     *     VehicleAlreadyAssigned} when another driver drives the vehicle; {@code
     *     DriverAlreadyHasVehicle} when the driver drives another vehicle
     * @throws NotFound when no account has the driver's ID, once its refused record is stored
     * @throws StaleVersion when the roster is no longer at {@code expected}, or changed before the
     *     save (BR-76)
     */
    public Version assign(
            Actor actor, LocalDate date, AccountId driver, VehicleId vehicle, Optional<Version> expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(driver), AuditedRecord.of(vehicle)),
                () -> change.apply(actor, DeliveryDate.of(date), driver, vehicle, expected));
    }
}
