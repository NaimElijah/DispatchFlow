package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.FleetError.BlankDepotName;
import com.dispatchflow.fleet.domain.FleetError.UnknownDepot;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Changing a depot (FR-04, FR-130, FR-197), against an in-memory fake of Fleet's register repository
 * and the real audit log over an in-memory store: a successful change is saved at the next version
 * and recorded, and a rule's refusal is recorded under the depot and leaves no change.
 */
class ChangeDepotTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final DepotId DEPOT = DepotId.of(new UUID(0x0190a5e2_6465_706fL, 1));
    private static final DepotId UNKNOWN = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000ff"));
    private static final GeoPoint POINT = GeoPoint.of(31.1, 34.2);

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeDepot changeDepot() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new ChangeDepot(new ChangeDepotChange(registers, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAnActiveDepot_WhenChanged_ThenItsNameAndLocationAreSavedAtTheNextVersion() {
        saveDepotNamed("North");

        Version after = changeDepot().change(dispatcher, DEPOT, "North Renamed", Optional.of(POINT), Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(registers.storedVersion()).contains(Version.of(1));
        var depot = registers.find().orElseThrow().depots().getFirst();
        assertThat(depot.name()).isEqualTo(DepotName.of("North Renamed"));
        assertThat(depot.location()).contains(POINT);
        assertRecorded(AuditOutcome.succeeded(), List.of(NamedRecord.of(DEPOT)));
    }

    @Test
    void GivenAStaleVersion_WhenChanged_ThenStaleVersionNamesTheRegisterAndMarksTheRequest() {
        saveDepotNamed("North");

        assertThatThrownBy(() -> changeDepot().change(dispatcher, DEPOT, "Renamed", Optional.empty(), Version.of(5)))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });
        assertThat(registers.find().orElseThrow().depots().getFirst().name()).isEqualTo(DepotName.of("North"));
    }

    @Test
    void GivenNoActiveDepotWithTheId_WhenChanged_ThenUnknownDepotAndItsRefusalIsRecorded() {
        saveDepotNamed("North");

        assertRefused(
                () -> changeDepot().change(dispatcher, UNKNOWN, "Renamed", Optional.empty(), Version.of(0)),
                new UnknownDepot(UNKNOWN));
        assertRecorded(AuditOutcome.refused(new UnknownDepot(UNKNOWN)), List.of(NamedRecord.of(UNKNOWN)));
    }

    @Test
    void GivenADepotWithALocation_WhenChangedWithNoLocation_ThenItIsCleared() {
        FleetRegister register = FleetRegister.empty();
        register.addDepot(DEPOT, DepotName.of("North"), Optional.of(POINT), Optional.empty());
        registers.addSaved(saveInMemory(register));

        Version after = changeDepot().change(dispatcher, DEPOT, "North", Optional.empty(), Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(registers.find().orElseThrow().depots().getFirst().location())
                .isEmpty();
        assertRecorded(AuditOutcome.succeeded(), List.of(NamedRecord.of(DEPOT)));
    }

    @Test
    void GivenABlankName_WhenChanged_ThenBlankDepotNameAndTheRecordNamesTheDepot() {
        saveDepotNamed("North");

        assertRefused(
                () -> changeDepot().change(dispatcher, DEPOT, "   ", Optional.empty(), Version.of(0)),
                new BlankDepotName());
        assertRecorded(AuditOutcome.refused(new BlankDepotName()), List.of(NamedRecord.of(DEPOT)));
        assertThat(registers.find().orElseThrow().depots().getFirst().name()).isEqualTo(DepotName.of("North"));
    }

    private void saveDepotNamed(String name) {
        FleetRegister register = FleetRegister.empty();
        register.addDepot(DEPOT, DepotName.of(name), Optional.empty(), Optional.empty());
        registers.addSaved(saveInMemory(register));
    }

    private void assertRecorded(AuditOutcome outcome, List<NamedRecord> named) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(named);
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
