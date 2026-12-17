package com.dispatchflow.fleet.application.service.register;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Changing a depot's opening hours (FR-129, BR-46), against an in-memory fake of Fleet's register
 * repository and the real audit log over an in-memory store.
 */
class ChangeDepotHoursTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final DepotId SOME_DEPOT = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000ff"));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeDepotHours changeDepotHours() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        ChangeDepotHoursChange change = new ChangeDepotHoursChange(registers, clock, auditLog);
        return new ChangeDepotHours(change, auditLog, clock);
    }

    @Test
    void GivenNoRegister_WhenHoursAreChanged_ThenNotFound() {
        assertThatThrownBy(() -> changeDepotHours().change(dispatcher, SOME_DEPOT, Optional.empty(), Version.of(0)))
                .isInstanceOf(NotFound.class);
    }
}
