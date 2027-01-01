package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.application.port.out.InMemoryDayRosterRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryDriverRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.time.Instant;
import java.time.LocalDate;

/**
 * The in-memory ports that the tests of the roster changes build their use cases over, with the
 * real audit log over an in-memory store, so a test reads what was stored and what was recorded.
 */
final class RosterFixtures {

    /** Today on the fixed clock. A test reaches a past date only by counting back from it. */
    static final LocalDate TODAY = DayRosterBuilder.TODAY;

    static final Instant NOW = Instant.parse("2027-03-01T05:00:00.123456Z");
    static final long ID_PREFIX = 0x0210L;

    final Actor dispatcher = TestActors.dispatcher();
    final InMemoryDayRosterRepository rosters = new InMemoryDayRosterRepository();
    final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    final FixedAccounts accounts = new FixedAccounts();
    final AppendedAuditRecords appended = new AppendedAuditRecords();
    final Clock clock;
    final AuditLogService auditLog = new AuditLogService(appended);
    final SequentialIds ids = new SequentialIds(ID_PREFIX);

    /** Fixtures whose clock stands at {@link #NOW}. */
    RosterFixtures() {
        this(new FixedClock(NOW, TODAY));
    }

    /** Fixtures on a clock of the test's own. */
    RosterFixtures(Clock clock) {
        this.clock = clock;
    }

    /** The date's stored roster, as an audit record names it. */
    NamedRecord storedRosterOn(DeliveryDate date) {
        return NamedRecord.of(rosters.find(date).orElseThrow().id());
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
