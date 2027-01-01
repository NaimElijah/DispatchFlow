package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link AddVehicle}: it reads the register, checks the version the caller saw,
 * adds the vehicle, saves the register and writes the audit record of its success, all in one
 * transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 *
 * <p>An empty {@code expected} means the caller sent {@code If-None-Match: *}, so the register must
 * never have been stored; a present one is the register's {@code ETag}. When what was sent does not
 * match the stored register, {@code requireCurrent} throws {@code StaleVersion}, marked as
 * comparing the request's version, so the call is answered 412 and never retried (BR-76, ADR-057,
 * ADR-140).
 *
 * <p>It never creates the register: one never stored has no depot, so the domain refuses the vehicle
 * (BR-40) before anything is saved.
 */
@Transactional
public class AddVehicleChange {

    private static final String KIND = FleetRegister.class.getSimpleName();

    private final FleetRegisterRepository registers;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param registers where the fleet register is kept
     * @param ids the new vehicle's ID
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public AddVehicleChange(FleetRegisterRepository registers, IdGenerator ids, Clock clock, AuditLog auditLog) {
        this.registers = registers;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Adds the vehicle.
     *
     * @param actor the dispatcher
     * @param details its name, plate, capacity and depots
     * @param expected the register's version the caller saw, or empty for {@code If-None-Match: *}
     * @return the new vehicle's ID, with the register's version its add stored
     * @throws RuleViolation with Fleet's {@code FleetFull} (BR-36), {@code UnknownDepot} (BR-40),
     *     {@code DuplicateVehicleName} or {@code DuplicatePlate} (BR-48)
     * @throws StaleVersion when the register is not at {@code expected}, or another call changed it
     *     before this save (BR-76)
     */
    public AddedVehicle apply(Actor actor, VehicleDetails details, Optional<Version> expected) {
        FleetRegister register = registers.find().orElseGet(FleetRegister::empty);
        StaleVersion.requireCurrent(KIND, FleetRegister.KEY, register.savedVersion(), expected);
        VehicleId vehicle = VehicleId.of(ids.next());
        register.addVehicle(vehicle, details);
        registers.save(register);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(vehicle)));
        return new AddedVehicle(vehicle, register.version());
    }
}
