package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link ChangeDepot}: it loads the register, checks the version the caller saw,
 * changes the depot, saves the register and writes the audit record of its success, all in one
 * transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class ChangeDepotChange {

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
    public ChangeDepotChange(FleetRegisterRepository registers, Clock clock, AuditLog auditLog) {
        this.registers = registers;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Changes the depot.
     *
     * @param actor the dispatcher
     * @param depot the depot
     * @param name its new name
     * @param location its location, or empty to clear it
     * @param expected the register's version the caller saw (BR-76)
     * @return the register's version once saved
     * @throws NotFound when no register is stored yet
     * @throws RuleViolation with Fleet's {@code UnknownDepot} when no active depot has the ID
     * @throws StaleVersion when the register changed since {@code expected}
     */
    public Version apply(Actor actor, DepotId depot, DepotName name, Optional<GeoPoint> location, Version expected) {
        FleetRegister register = registers.find().orElseThrow(() -> new NotFound(KIND, FleetRegister.KEY));
        StaleVersion.requireCurrent(KIND, FleetRegister.KEY, register.version(), expected);
        register.changeDepot(depot, name, location);
        registers.save(register);
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(depot)));
        return register.version();
    }
}
