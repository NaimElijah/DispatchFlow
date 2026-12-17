package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.FleetError.UnknownDepot;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Changing a depot (FR-04, FR-130, FR-197), against an in-memory fake of Fleet's register repository
 * and the real audit log over an in-memory store.
 */
class ChangeDepotTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final DepotId UNKNOWN = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000ff"));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeDepot changeDepot() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        ChangeDepotChange change = new ChangeDepotChange(registers, clock, auditLog);
        return new ChangeDepot(change, auditLog, clock);
    }

    @Test
    void GivenNoActiveDepotWithTheId_WhenChanged_ThenUnknownDepot() {
        registers.holding(aRegister().build());

        assertRefused(
                () -> changeDepot().change(dispatcher, UNKNOWN, "Renamed", Optional.empty(), Version.of(0)),
                new UnknownDepot(UNKNOWN));
    }
}
