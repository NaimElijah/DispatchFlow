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
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link ChangeVehicle}: it loads the register, checks the version the caller
 * saw, changes the vehicle, saves the register and writes the audit record of its success, all in
 * one transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class ChangeVehicleChange {

    private static final String KIND = FleetRegister.class.getSimpleName();

    private final FleetRegisterRepository registers;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param registers where the fleet register is kept
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public ChangeVehicleChange(FleetRegisterRepository registers, Clock clock, AuditLog auditLog) {
        this.registers = registers;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Changes the vehicle.
     *
     * @param actor the dispatcher
     * @param vehicle the vehicle
     * @param details its new name, plate, capacity and depots
     * @param expected the register's version the caller saw (BR-76)
     * @return the register's version once saved
     * @throws NotFound when no register is stored yet
     * @throws RuleViolation with Fleet's {@code UnknownVehicle}, {@code VehicleNotActive}, {@code
     *     UnknownDepot} (BR-40), {@code DuplicateVehicleName} or {@code DuplicatePlate} (BR-48)
     * @throws StaleVersion when the register changed since {@code expected}
     */
    public Version apply(Actor actor, VehicleId vehicle, VehicleDetails details, Version expected) {
        FleetRegister register = registers.find().orElseThrow(() -> new NotFound(KIND, FleetRegister.KEY));
        StaleVersion.requireCurrent(KIND, FleetRegister.KEY, register.version(), expected);
        register.changeVehicle(vehicle, details);
        registers.save(register);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(vehicle)));
        return register.version();
    }
}
