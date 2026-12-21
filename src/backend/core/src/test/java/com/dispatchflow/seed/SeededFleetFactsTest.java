package com.dispatchflow.seed;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.DepotFact.OpeningHours;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.TextKind;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SeededFleetFacts}: it reads the register from the seed file and places each roster's shifts
 * on the asked date (#113). The committed file's register loads whole, each read fact carries its
 * entry's values, and the methods the stand-in does not serve throw.
 */
class SeededFleetFactsTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final DepotId THE_DEPOT = DepotId.of(UUID.fromString("11111111-1111-1111-1111-111111111111"));

    private static SeededFleetFacts fromCommittedFile() {
        return new SeededFleetFacts(SeedDay.fromClasspath(MAPPER));
    }

    @Test
    void GivenTheSeedFile_WhenTheRegisterIsRead_ThenItHasTheSeededDepotAndVehicles() {
        RegisterFacts register = fromCommittedFile().register();

        assertThat(register.depots()).hasSize(1);
        assertThat(register.depots().getFirst().depot()).isEqualTo(THE_DEPOT);
        assertThat(register.depots().getFirst().location()).isPresent();
        assertThat(register.depots().getFirst().hours()).isPresent();
        assertThat(register.vehicles()).hasSize(5).allMatch(VehicleFact::active);
    }

    @Test
    void GivenAnyDate_WhenTheRosterIsRead_ThenTheSeededShiftsArePlacedOnThatDate() {
        RosterFacts roster = fromCommittedFile().rosterOn(A_DATE);

        assertThat(roster.date()).isEqualTo(A_DATE);
        assertThat(roster.unavailableVehicles()).isEmpty();
        assertThat(roster.drivers()).hasSize(5).allSatisfy(driver -> {
            assertThat(driver.shift().date()).isEqualTo(A_DATE);
            assertThat(driver.status()).isEqualTo(DriverStatusFact.ACTIVE);
            assertThat(driver.available()).isTrue();
            assertThat(driver.vehicle()).isPresent();
        });
    }

    @Test
    void GivenASeedDayWithOneOfEachEntry_WhenTheRegisterAndRosterAreRead_ThenEachFactCarriesItsEntrysValues() {
        String depot = "aaaaaaaa-0000-4000-8000-000000000001";
        String vehicleA = "bbbbbbbb-0000-4000-8000-00000000000a";
        String vehicleB = "bbbbbbbb-0000-4000-8000-00000000000b";
        String driverA = "cccccccc-0000-4000-8000-00000000000a";
        String driverB = "cccccccc-0000-4000-8000-00000000000b";
        String json = """
                {
                  "placedAt": "2026-01-05T06:00:00Z",
                  "lastChangedAt": "2026-01-07T09:30:00Z",
                  "depot": {"id": "%s", "latitude": 31.1, "longitude": 34.2, "opens": "07:15", "closes": "19:45"},
                  "vehicles": [
                    {"id": "%s", "name": "Alpha", "weightKg": 800, "volumeL": 4200, "startDepot": "%s", "endDepot": "%s"},
                    {"id": "%s", "name": "Beta", "weightKg": 1500, "volumeL": 9000, "startDepot": "%s", "endDepot": "%s"}
                  ],
                  "drivers": [
                    {"account": "%s", "shiftStart": "08:05", "shiftEnd": "16:25", "vehicle": "%s"},
                    {"account": "%s", "shiftStart": "09:10", "shiftEnd": "17:35", "vehicle": "%s"}
                  ],
                  "orders": []
                }
                """.formatted(
                        depot, vehicleA, depot, depot, vehicleB, depot, depot, driverA, vehicleA, driverB, vehicleB);

        SeededFleetFacts standIn = new SeededFleetFacts(SeedDay.read(MAPPER, json.getBytes(UTF_8), "test"));

        DepotId depotId = DepotId.of(UUID.fromString(depot));
        assertThat(standIn.register().depots())
                .containsExactly(new DepotFact(
                        depotId,
                        Optional.of(GeoPoint.of(31.1, 34.2)),
                        Optional.of(new OpeningHours(LocalTime.of(7, 15), LocalTime.of(19, 45)))));
        assertThat(standIn.register().vehicles())
                .containsExactly(
                        new VehicleFact(
                                VehicleId.of(UUID.fromString(vehicleA)),
                                PlainText.of(TextKind.NAME, "Alpha"),
                                Weight.kilograms(new BigDecimal("800")),
                                Volume.litres(new BigDecimal("4200")),
                                depotId,
                                depotId,
                                true),
                        new VehicleFact(
                                VehicleId.of(UUID.fromString(vehicleB)),
                                PlainText.of(TextKind.NAME, "Beta"),
                                Weight.kilograms(new BigDecimal("1500")),
                                Volume.litres(new BigDecimal("9000")),
                                depotId,
                                depotId,
                                true));
        assertThat(standIn.rosterOn(A_DATE).drivers())
                .containsExactly(
                        new RosteredDriver(
                                AccountId.of(UUID.fromString(driverA)),
                                TimeWindow.on(A_DATE, LocalTime.of(8, 5), LocalTime.of(16, 25)),
                                Optional.of(VehicleId.of(UUID.fromString(vehicleA))),
                                true,
                                DriverStatusFact.ACTIVE),
                        new RosteredDriver(
                                AccountId.of(UUID.fromString(driverB)),
                                TimeWindow.on(A_DATE, LocalTime.of(9, 10), LocalTime.of(17, 35)),
                                Optional.of(VehicleId.of(UUID.fromString(vehicleB))),
                                true,
                                DriverStatusFact.ACTIVE));
    }

    @Test
    void GivenTheSeedFile_WhenTheRosterIsRead_ThenItsDriversAreTheSeededDriverAccounts() {
        List<AccountId> rostered = fromCommittedFile().rosterOn(A_DATE).drivers().stream()
                .map(RosteredDriver::driver)
                .toList();

        assertThat(rostered)
                .containsExactly(
                        TestActors.of("driver").account(),
                        TestActors.of("driver-2").account(),
                        TestActors.of("driver-3").account(),
                        TestActors.of("driver-4").account(),
                        TestActors.of("driver-5").account());
    }

    @Test
    void GivenTheSeedStandIn_WhenAMethodItDoesNotServeIsCalled_ThenItThrowsUnsupported() {
        SeededFleetFacts standIn = fromCommittedFile();
        AccountId driver = AccountId.of(UUID.fromString("0198c3a0-5d1e-7a01-8a00-00000000e001"));
        VehicleId vehicle = VehicleId.of(UUID.fromString("22222222-2222-2222-2222-222222220001"));
        String message = "The seed stand-in serves only register() and rosterOn(date).";

        assertThatThrownBy(() -> standIn.driverOn(A_DATE, driver))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage(message);
        assertThatThrownBy(() -> standIn.assignability(A_DATE, vehicle, driver))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage(message);
        assertThatThrownBy(() -> standIn.changesSince(A_DATE, Instant.EPOCH))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage(message);
    }
}
