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
import com.dispatchflow.fleet.domain.FleetError.DuplicatePlate;
import com.dispatchflow.fleet.domain.FleetError.FleetFull;
import com.dispatchflow.fleet.domain.FleetError.InvalidPlate;
import com.dispatchflow.fleet.domain.FleetError.UnknownDepot;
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
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Registering a vehicle (FR-05, FR-131, BR-36, BR-40, BR-48), against an in-memory fake of Fleet's
 * register repository and the real audit log over an in-memory store: a vehicle is saved at the
 * register's next version and recorded, and an add a rule refuses leaves no change and a record
 * that names no vehicle, since none was made. An add against a stale version adds nothing either;
 * the call wrapper records that one, not the use case.
 */
class AddVehicleTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final long ID_PREFIX = 0x0193a4b27c1d7e00L;
    private static final VehicleId NEW_VEHICLE = VehicleId.of(SequentialIds.nth(ID_PREFIX, 1));
    private static final Optional<Version> CURRENT = Optional.of(Version.of(0));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private AddVehicle addVehicle() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        AddVehicleChange change = new AddVehicleChange(registers, new SequentialIds(ID_PREFIX), clock, auditLog);
        return new AddVehicle(change, auditLog, clock);
    }

    @Test
    void GivenARegisterWithADepot_WhenAVehicleIsAdded_ThenItIsActiveWithItsCapacity() {
        registers.addSaved(aRegister().build());

        AddedVehicle added = addVehicle()
                .add(
                        dispatcher,
                        new ProposedVehicle(
                                "Vehicle A",
                                "12-345-67",
                                new BigDecimal("800.50"),
                                new BigDecimal("6000.25"),
                                NORTH,
                                SOUTH),
                        CURRENT);

        assertThat(added).isEqualTo(new AddedVehicle(NEW_VEHICLE, Version.of(1)));
        assertThat(registers.storedVersion()).contains(Version.of(1));
        assertThat(storedVehicles())
                .containsExactly(new VehicleDescription(
                        NEW_VEHICLE,
                        new VehicleDetails(
                                VehicleName.of("Vehicle A"),
                                Plate.of("1234567"),
                                Capacity.of(
                                        Weight.kilograms(new BigDecimal("800.5")),
                                        Volume.litres(new BigDecimal("6000.25"))),
                                NORTH,
                                SOUTH),
                        Optional.empty()));
        assertRecorded(AuditOutcome.succeeded(), List.of(NamedRecord.of(NEW_VEHICLE)));
    }

    @Test
    void GivenFifteenActiveVehicles_WhenASixteenthIsAdded_ThenFleetFull() {
        registers.addSaved(aRegister().withActiveVehicles(15).build());

        assertAddRefused(proposedVehicle("New", "NEW1", NORTH, NORTH), new FleetFull(15));
    }

    @Test
    void GivenFourteenActiveVehiclesAndOneRetired_WhenAVehicleIsAdded_ThenItIsAdded() {
        registers.addSaved(aRegister()
                .withActiveVehicles(14)
                .withVehicle(retiredVehicle(15))
                .build());

        addVehicle().add(dispatcher, proposedVehicle("New", "NEW1", NORTH, NORTH), CURRENT);

        assertThat(registers.find().orElseThrow().activeVehicleIds())
                .hasSize(15)
                .contains(NEW_VEHICLE);
    }

    @Test
    void GivenAnActiveVehicleWithAPlate_WhenAnotherIsAddedWithTheSamePlateHyphenated_ThenDuplicatePlate() {
        registers.addSaved(aRegister().withActiveVehicles(1).build());

        assertAddRefused(proposedVehicle("New", "p-1", NORTH, NORTH), new DuplicatePlate(vehicleId(1)));
    }

    @Test
    void GivenARetiredDepot_WhenAVehicleStartsThere_ThenUnknownDepot() {
        registers.addSaved(aRegister().withRetiredDepot(EAST, "East").build());

        assertAddRefused(proposedVehicle("New", "NEW1", EAST, NORTH), new UnknownDepot(EAST));
    }

    @Test
    void GivenARetiredDepot_WhenAVehicleEndsThere_ThenUnknownDepot() {
        registers.addSaved(aRegister().withRetiredDepot(EAST, "East").build());

        assertAddRefused(proposedVehicle("New", "NEW1", NORTH, EAST), new UnknownDepot(EAST));
    }

    @Test
    void GivenAPlateTheDomainRefuses_WhenAdded_ThenInvalidPlate() {
        registers.addSaved(aRegister().build());

        assertAddRefused(proposedVehicle("New", "12345678901", NORTH, NORTH), new InvalidPlate());
    }

    @Test
    void GivenNoRegister_WhenAVehicleIsAddedWithNoVersion_ThenUnknownDepot() {
        assertRefused(
                () -> addVehicle().add(dispatcher, proposedVehicle("New", "NEW1", NORTH, NORTH), Optional.empty()),
                new UnknownDepot(NORTH));

        assertThat(registers.find()).isEmpty();
        assertRecorded(AuditOutcome.refused(new UnknownDepot(NORTH)), List.of());
    }

    @Test
    void GivenNoRegister_WhenAVehicleIsAddedWithAVersion_ThenStaleVersionMarksTheRequest() {
        assertStaleAnswer(CURRENT);

        assertThat(registers.find()).isEmpty();
    }

    @Test
    void GivenAStoredRegister_WhenAVehicleIsAddedWithNoVersion_ThenStaleVersionMarksTheRequest() {
        registers.addSaved(aRegister().build());

        assertStaleAndNothingAdded(Optional.empty());
    }

    @Test
    void GivenAStaleVersion_WhenAVehicleIsAdded_ThenStaleVersionMarksTheRequest() {
        registers.addSaved(aRegister().build());

        assertStaleAndNothingAdded(Optional.of(Version.of(5)));
    }

    private static ProposedVehicle proposedVehicle(String name, String plate, DepotId start, DepotId end) {
        return new ProposedVehicle(name, plate, new BigDecimal("800"), new BigDecimal("6000"), start, end);
    }

    private void assertAddRefused(ProposedVehicle vehicle, DomainError error) {
        List<VehicleDescription> before = storedVehicles();

        assertRefused(() -> addVehicle().add(dispatcher, vehicle, CURRENT), error);

        assertThat(storedVehicles()).isEqualTo(before);
        assertThat(registers.storedVersion()).isEqualTo(CURRENT);
        assertRecorded(AuditOutcome.refused(error), List.of());
    }

    private void assertStaleAndNothingAdded(Optional<Version> expected) {
        assertStaleAnswer(expected);

        assertThat(storedVehicles()).isEmpty();
    }

    private void assertStaleAnswer(Optional<Version> expected) {
        assertThatThrownBy(() -> addVehicle().add(dispatcher, proposedVehicle("New", "NEW1", NORTH, NORTH), expected))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("FleetRegister");
                    assertThat(stale.id()).isEqualTo(FleetRegister.KEY);
                    assertThat(stale.comparedTheRequestsVersion()).isTrue();
                });
    }

    private List<VehicleDescription> storedVehicles() {
        return registers.find().orElseThrow().vehicles().stream()
                .map(VehicleDescription::of)
                .toList();
    }

    private void assertRecorded(AuditOutcome outcome, List<NamedRecord> named) {
        var record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(named);
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
