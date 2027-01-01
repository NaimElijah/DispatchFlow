package com.dispatchflow.fleet.application.service.register;

import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.EAST;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.NORTH;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.SOUTH;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.retiredVehicle;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.vehicleId;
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
import com.dispatchflow.fleet.domain.FleetError.BlankVehicleName;
import com.dispatchflow.fleet.domain.FleetError.DuplicatePlate;
import com.dispatchflow.fleet.domain.FleetError.DuplicateVehicleName;
import com.dispatchflow.fleet.domain.FleetError.UnknownDepot;
import com.dispatchflow.fleet.domain.FleetError.UnknownVehicle;
import com.dispatchflow.fleet.domain.FleetError.VehicleNotActive;
import com.dispatchflow.fleet.domain.register.Capacity;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.Plate;
import com.dispatchflow.fleet.domain.register.VehicleDescription;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.register.VehicleName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Changing a vehicle (FR-05, FR-56, BR-40, BR-48), against an in-memory fake of Fleet's register
 * repository and the real audit log over an in-memory store: a change replaces every detail and is
 * saved at the next version, and a rule's refusal is recorded under the vehicle and leaves no
 * change. With no register, the {@code NotFound} thrown names the register instead.
 */
class ChangeVehicleTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final VehicleId FIRST = vehicleId(1);
    private static final VehicleId SECOND = vehicleId(2);

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private ChangeVehicle changeVehicle() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new ChangeVehicle(new ChangeVehicleChange(registers, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAnActiveVehicle_WhenChanged_ThenEveryDetailIsSavedAtTheNextVersion() {
        registers.addSaved(aRegister().withActiveVehicles(1).build());

        Version after = changeVehicle()
                .change(
                        dispatcher,
                        FIRST,
                        new ProposedVehicle(
                                "Renamed", "76-543-21", new BigDecimal("450.75"), new BigDecimal("3000"), SOUTH, NORTH),
                        Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(registers.storedVersion()).contains(Version.of(1));
        assertThat(storedVehicles())
                .containsExactly(new VehicleDescription(
                        FIRST,
                        new VehicleDetails(
                                VehicleName.of("Renamed"),
                                Plate.of("7654321"),
                                Capacity.of(
                                        Weight.kilograms(new BigDecimal("450.75")),
                                        Volume.litres(new BigDecimal("3000"))),
                                SOUTH,
                                NORTH),
                        Optional.empty()));
        assertRecorded(AuditOutcome.succeeded(), FIRST);
    }

    @Test
    void GivenAnActiveVehicle_WhenChangedWithItsOwnNameAndPlate_ThenItIsSaved() {
        registers.addSaved(aRegister().withActiveVehicles(2).build());

        Version after = changeVehicle()
                .change(dispatcher, FIRST, proposedVehicle("Vehicle 1", "P1", SOUTH, SOUTH), Version.of(0));

        assertThat(after).isEqualTo(Version.of(1));
        assertThat(storedVehicles().getFirst().details().startDepot()).isEqualTo(SOUTH);
    }

    @Test
    void GivenAnActiveVehicleWithAName_WhenAnotherIsRenamedToIt_ThenDuplicateVehicleName() {
        registers.addSaved(aRegister().withActiveVehicles(2).build());

        assertChangeRefused(SECOND, proposedVehicle("Vehicle 1", "P2", NORTH, NORTH), new DuplicateVehicleName(FIRST));
    }

    @Test
    void GivenAnActiveVehicleWithAPlate_WhenAnotherIsGivenItHyphenated_ThenDuplicatePlate() {
        registers.addSaved(aRegister().withActiveVehicles(2).build());

        assertChangeRefused(SECOND, proposedVehicle("Vehicle 2", "p-1", NORTH, NORTH), new DuplicatePlate(FIRST));
    }

    @Test
    void GivenAnUnknownVehicle_WhenChanged_ThenUnknownVehicle() {
        registers.addSaved(aRegister().withActiveVehicles(1).build());

        assertChangeRefused(SECOND, proposedVehicle("Renamed", "NEW1", NORTH, NORTH), new UnknownVehicle(SECOND));
    }

    @Test
    void GivenARetiredVehicle_WhenChanged_ThenVehicleNotActive() {
        registers.addSaved(aRegister().withVehicle(retiredVehicle(1)).build());

        assertChangeRefused(FIRST, proposedVehicle("Renamed", "NEW1", NORTH, NORTH), new VehicleNotActive(FIRST));
    }

    @Test
    void GivenARetiredDepot_WhenAVehicleIsMovedThere_ThenUnknownDepot() {
        registers.addSaved(
                aRegister().withRetiredDepot(EAST, "East").withActiveVehicles(1).build());

        assertChangeRefused(FIRST, proposedVehicle("Vehicle 1", "P1", NORTH, EAST), new UnknownDepot(EAST));
    }

    @Test
    void GivenABlankName_WhenChanged_ThenBlankVehicleName() {
        registers.addSaved(aRegister().withActiveVehicles(1).build());

        assertChangeRefused(FIRST, proposedVehicle("   ", "P1", NORTH, NORTH), new BlankVehicleName());
    }

    @Test
    void GivenAStaleVersion_WhenAVehicleIsChanged_ThenStaleVersion() {
        registers.addSaved(aRegister().withActiveVehicles(1).build());
        List<VehicleDescription> before = storedVehicles();

        assertThatThrownBy(() -> changeVehicle()
                        .change(dispatcher, FIRST, proposedVehicle("Renamed", "P1", NORTH, NORTH), Version.of(5)))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.id()).isEqualTo(FleetRegister.KEY);
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });
        assertThat(storedVehicles()).isEqualTo(before);
    }

    @Test
    void GivenNoRegister_WhenAVehicleIsChanged_ThenNotFoundNamesTheRegister() {
        assertThatThrownBy(() -> changeVehicle()
                        .change(dispatcher, FIRST, proposedVehicle("Renamed", "P1", NORTH, NORTH), Version.of(0)))
                .isInstanceOfSatisfying(NotFound.class, missing -> {
                    assertThat(missing.kind()).isEqualTo("FleetRegister");
                    assertThat(missing.id()).isEqualTo(FleetRegister.KEY);
                });
        assertThat(appended.onlyRecord().records()).isEqualTo(List.of(NamedRecord.of(FIRST)));
    }

    private static ProposedVehicle proposedVehicle(String name, String plate, DepotId start, DepotId end) {
        return new ProposedVehicle(name, plate, new BigDecimal("800"), new BigDecimal("6000"), start, end);
    }

    private void assertChangeRefused(VehicleId vehicle, ProposedVehicle proposed, DomainError error) {
        List<VehicleDescription> before = storedVehicles();

        assertRefused(() -> changeVehicle().change(dispatcher, vehicle, proposed, Version.of(0)), error);

        assertThat(storedVehicles()).isEqualTo(before);
        assertThat(registers.storedVersion()).contains(Version.of(0));
        assertRecorded(AuditOutcome.refused(error), vehicle);
    }

    private List<VehicleDescription> storedVehicles() {
        return registers.find().orElseThrow().vehicles().stream()
                .map(VehicleDescription::of)
                .toList();
    }

    private void assertRecorded(AuditOutcome outcome, VehicleId vehicle) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(vehicle)));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
