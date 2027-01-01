package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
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
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Adding a depot (FR-04, FR-129, FR-197), against an in-memory fake of Fleet's register repository
 * and the real audit log over an in-memory store: the change starts the register from empty or adds
 * to a stored one, adds the depot, stores it and records the success naming the new depot; an add a
 * rule refuses leaves no change and a record that names no depot, since none was made.
 */
class AddDepotTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final long ID_PREFIX = 0x0193a4b27c1d7e00L;
    private static final DepotId FIRST_NEW_DEPOT = DepotId.of(SequentialIds.nth(ID_PREFIX, 1));
    private static final DepotId EXISTING_DEPOT = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-000000000099"));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private AddDepot addDepot() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        AddDepotChange change = new AddDepotChange(registers, new SequentialIds(ID_PREFIX), clock, auditLog);
        return new AddDepot(change, auditLog, clock);
    }

    @Test
    void GivenNoRegister_WhenADepotIsAdded_ThenTheRegisterIsStoredWithItAndTheSuccessNamesTheDepot() {
        AddedDepot added =
                addDepot().add(dispatcher, "North Depot", Optional.empty(), Optional.empty(), Optional.empty());

        assertThat(added.depot()).isEqualTo(FIRST_NEW_DEPOT);
        assertThat(registers.find())
                .hasValueSatisfying(register -> assertThat(register.depots())
                        .singleElement()
                        .satisfies(depot -> {
                            assertThat(depot.id()).isEqualTo(FIRST_NEW_DEPOT);
                            assertThat(depot.name()).isEqualTo(DepotName.of("North Depot"));
                        }));
        assertThat(added.version()).isEqualTo(Version.of(0));
        assertThat(registers.storedVersion()).contains(Version.of(0));
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(FIRST_NEW_DEPOT)));
    }

    @Test
    void GivenAStoredRegister_WhenADepotIsAddedWithTheCurrentVersion_ThenItIsSavedAtTheNextVersion() {
        FleetRegister register = FleetRegister.empty();
        register.addDepot(EXISTING_DEPOT, DepotName.of("East"), Optional.empty(), Optional.empty());
        registers.addSaved(saveInMemory(register));

        AddedDepot added = addDepot()
                .add(dispatcher, "North Depot", Optional.empty(), Optional.empty(), Optional.of(Version.of(0)));

        assertThat(added.depot()).isEqualTo(FIRST_NEW_DEPOT);
        assertThat(added.version()).isEqualTo(Version.of(1));
        assertThat(registers.storedVersion()).contains(Version.of(1));
        assertThat(registers.find().orElseThrow().depots()).hasSize(2);
    }

    @Test
    void GivenABlankName_WhenAdded_ThenBlankDepotNameAndTheRecordNamesNoDepot() {
        assertRefused(
                () -> addDepot().add(dispatcher, "   ", Optional.empty(), Optional.empty(), Optional.empty()),
                new BlankDepotName());

        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.refused(new BlankDepotName()));
        assertThat(record.records()).isEqualTo(List.of());
        assertThat(registers.find()).isEmpty();
    }

    @Test
    void GivenNoRegister_WhenAddedWithAVersion_ThenStaleVersionMarksTheRequest() {
        assertThatThrownBy(() -> addDepot()
                        .add(dispatcher, "North Depot", Optional.empty(), Optional.empty(), Optional.of(Version.of(0))))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.id()).isEqualTo(FleetRegister.KEY);
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });

        assertThat(registers.find()).isEmpty();
    }

    @Test
    void GivenARegisterAtVersion2_WhenAddedWithVersion1_ThenStaleVersion() {
        FleetRegister register = aRegister().build();
        saveInMemory(register);
        saveInMemory(register);
        registers.addSaved(register);

        assertThatThrownBy(() -> addDepot()
                        .add(dispatcher, "West Depot", Optional.empty(), Optional.empty(), Optional.of(Version.of(1))))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.id()).isEqualTo(FleetRegister.KEY);
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });
    }
}
