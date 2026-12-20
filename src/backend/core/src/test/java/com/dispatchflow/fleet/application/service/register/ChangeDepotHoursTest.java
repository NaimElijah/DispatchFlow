package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.shared.AsSaved.asSaved;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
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
    private static final DepotId DEPOT = DepotId.of(new UUID(0x0190a5e2_686f_7572L, 1));
    private static final DepotId SOME_DEPOT = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000ff"));
    private static final ProposedDepotHours DAY = new ProposedDepotHours(LocalTime.of(6, 0), LocalTime.of(20, 0));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeDepotHours changeDepotHours() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new ChangeDepotHours(new ChangeDepotHoursChange(registers, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAnActiveDepot_WhenHoursAreChanged_ThenTheyAreSavedAtTheNextVersion() {
        FleetRegister register = FleetRegister.empty();
        register.addDepot(DEPOT, DepotName.of("North"), Optional.empty(), Optional.empty());
        registers.holding(asSaved(register));

        Version after = changeDepotHours().change(dispatcher, DEPOT, Optional.of(DAY), Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(registers.storedVersion()).contains(Version.of(1));
        assertThat(registers.get().orElseThrow().depots().getFirst().hours())
                .contains(DepotHours.of(LocalTime.of(6, 0), LocalTime.of(20, 0)));
        var record = appended.only();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(DEPOT)));
    }

    @Test
    void GivenNoRegister_WhenHoursAreChanged_ThenNotFoundNamesTheRegister() {
        assertThatThrownBy(() -> changeDepotHours().change(dispatcher, SOME_DEPOT, Optional.empty(), Version.of(0)))
                .isInstanceOfSatisfying(NotFound.class, missing -> {
                    assertThat(missing.kind()).isEqualTo("FleetRegister");
                    assertThat(missing.id()).isEqualTo(FleetRegister.KEY);
                });
    }
}
