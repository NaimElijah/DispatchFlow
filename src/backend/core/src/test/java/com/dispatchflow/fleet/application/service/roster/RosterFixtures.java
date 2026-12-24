package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.port.out.InMemoryDayRosterRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryDriverRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The in-memory ports every roster use case's test builds its use case over, with the real audit log
 * over an in-memory store, so a test reads what was stored and what was recorded.
 */
final class RosterFixtures {

    static final LocalDate TODAY = LocalDate.of(2027, 6, 1);
    static final Instant NOW = Instant.parse("2027-06-01T05:00:00.123456Z");
    static final long ID_PREFIX = 0x0210L;

    final Actor dispatcher = TestActors.dispatcher();
    final InMemoryDayRosterRepository rosters = new InMemoryDayRosterRepository();
    final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    final FixedAccounts accounts = new FixedAccounts();
    final AppendedAuditRecords appended = new AppendedAuditRecords();
    final FixedClock clock = new FixedClock(NOW, TODAY);
    final AuditLogService auditLog = new AuditLogService(appended);
    final SequentialIds ids = new SequentialIds(ID_PREFIX);

    /** The key the first roster a use case opens takes. */
    static UUID firstRosterId() {
        return SequentialIds.nth(ID_PREFIX, 1);
    }

    FillDayRoster fillDayRoster() {
        return new FillDayRoster(
                new FillDayRosterChange(rosters, drivers, registers, accounts, ids, clock, auditLog), auditLog, clock);
    }

    ChangeShift changeShift() {
        return new ChangeShift(
                new ChangeShiftChange(rosters, drivers, accounts, ids, clock, auditLog), auditLog, clock);
    }

    AssignVehicle assignVehicle() {
        return new AssignVehicle(
                new AssignVehicleChange(rosters, drivers, registers, accounts, ids, clock, auditLog), auditLog, clock);
    }

    UnassignVehicle unassignVehicle() {
        return new UnassignVehicle(new UnassignVehicleChange(rosters, ids, clock, auditLog), auditLog, clock);
    }
}
