package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link AddDepot}: it reads the register, or starts an empty one, checks the
 * version the caller saw, adds the depot, stores the register and writes the audit record of its
 * success, all in one transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 *
 * <p>An empty {@code expected} means the caller sent {@code If-None-Match: *}, so the register must
 * never have been stored; a present one is the register's {@code ETag}. When what was sent does not
 * match the stored register, {@code requireCurrent} throws {@code StaleVersion}, marked as
 * comparing the request's version, so the call is answered 412 and never retried (BR-76, ADR-057,
 * ADR-140).
 */
@Transactional
public class AddDepotChange {

    private static final String KIND = FleetRegister.class.getSimpleName();

    private final FleetRegisterRepository registers;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param registers where the fleet register is kept
     * @param ids the new depot's ID
     * @param clock the time, for the audit record
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public AddDepotChange(FleetRegisterRepository registers, IdGenerator ids, Clock clock, AuditLog auditLog) {
        this.registers = registers;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Adds the depot.
     *
     * @param actor the dispatcher
     * @param name the depot's name
     * @param location its location, if a point was placed
     * @param hours its opening hours, if it has any
     * @param expected the register's version the caller saw, or empty for {@code If-None-Match: *}
     * @return the new depot's ID, with the register's version its add stored
     * @throws StaleVersion when the register is not at {@code expected}, or another call stored it
     *     before this save (BR-76)
     */
    public AddedDepot apply(
            Actor actor,
            DepotName name,
            Optional<GeoPoint> location,
            Optional<DepotHours> hours,
            Optional<Version> expected) {
        FleetRegister register = registers.find().orElseGet(FleetRegister::empty);
        StaleVersion.requireCurrent(KIND, FleetRegister.KEY, register.savedVersion(), expected);
        DepotId depot = DepotId.of(ids.next());
        register.addDepot(depot, name, location, hours);
        if (register.savedVersion().isEmpty()) {
            registers.add(register);
        } else {
            registers.save(register);
        }
        auditLog.recordSuccess(actor.callContext(), clock.now(), List.of(AuditedRecord.of(depot)));
        return new AddedDepot(depot, register.version());
    }
}
