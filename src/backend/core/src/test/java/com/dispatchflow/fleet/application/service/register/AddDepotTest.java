package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static com.dispatchflow.shared.AsSaved.asSaved;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Adding a depot (FR-04, FR-129, FR-197), against an in-memory fake of Fleet's register repository
 * and the real audit log over an in-memory store: the change starts the register from empty, adds
 * the depot and stores it.
 */
class AddDepotTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final long ID_PREFIX = 0x0193a4b27c1d7e00L;
    private static final DepotId FIRST_NEW_DEPOT = DepotId.of(SequentialIds.nth(ID_PREFIX, 1));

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
    void GivenNoRegister_WhenADepotIsAdded_ThenTheRegisterIsStoredWithIt() {
        AddedDepot added =
                addDepot().add(dispatcher, "North Depot", Optional.empty(), Optional.empty(), Optional.empty());

        assertThat(added.depot()).isEqualTo(FIRST_NEW_DEPOT);
        assertThat(registers.get())
                .hasValueSatisfying(register -> assertThat(register.depots())
                        .singleElement()
                        .satisfies(depot -> {
                            assertThat(depot.id()).isEqualTo(FIRST_NEW_DEPOT);
                            assertThat(depot.name()).isEqualTo(DepotName.of("North Depot"));
                        }));
        assertThat(added.version()).isEqualTo(Version.of(0));
        assertThat(registers.storedVersion()).contains(Version.of(0));
    }

    @Test
    void GivenNoRegister_WhenAddedWithAVersion_ThenStaleVersionMarksTheRequest() {
        assertThatThrownBy(() -> addDepot()
                        .add(dispatcher, "North Depot", Optional.empty(), Optional.empty(), Optional.of(Version.of(0))))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });

        assertThat(registers.get()).isEmpty();
    }

    @Test
    void GivenARegisterAtVersion2_WhenAddedWithVersion1_ThenStaleVersion() {
        FleetRegister register = aRegister().build();
        asSaved(register);
        asSaved(register);
        registers.holding(register);

        assertThatThrownBy(() -> addDepot()
                        .add(dispatcher, "West Depot", Optional.empty(), Optional.empty(), Optional.of(Version.of(1))))
                .isInstanceOf(StaleVersion.class);
    }
}
