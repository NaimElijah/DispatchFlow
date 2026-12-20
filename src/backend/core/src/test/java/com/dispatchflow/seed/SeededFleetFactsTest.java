package com.dispatchflow.seed;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.TimeWindow;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SeededFleetFacts}: it reads the register from the seed file and places each roster's shifts
 * on the asked date, and a bad entry fails loading, naming it (#113).
 */
class SeededFleetFactsTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final DepotId THE_DEPOT = DepotId.of(UUID.fromString("11111111-1111-1111-1111-111111111111"));

    private static SeededFleetFacts standIn() {
        return new SeededFleetFacts(SeedDay.fromClasspath(MAPPER));
    }

    @Test
    void GivenTheSeedFile_WhenTheRegisterIsRead_ThenItHasTheSeededDepotAndVehicles() {
        RegisterFacts register = standIn().register();

        assertThat(register.depots()).hasSize(1);
        assertThat(register.depots().getFirst().depot()).isEqualTo(THE_DEPOT);
        assertThat(register.depots().getFirst().location()).isPresent();
        assertThat(register.depots().getFirst().hours()).isPresent();
        assertThat(register.vehicles()).hasSize(5).allMatch(VehicleFact::active);
    }

    @Test
    void GivenAnyDate_WhenTheRosterIsRead_ThenTheSeededShiftsArePlacedOnThatDate() {
        RosterFacts roster = standIn().rosterOn(A_DATE);

        assertThat(roster.date()).isEqualTo(A_DATE);
        assertThat(roster.unavailableVehicles()).isEmpty();
        assertThat(roster.drivers()).hasSize(5).allSatisfy(driver -> {
            assertThat(driver.shift().date()).isEqualTo(A_DATE);
            assertThat(driver.status()).isEqualTo(DriverStatusFact.ACTIVE);
            assertThat(driver.available()).isTrue();
            assertThat(driver.vehicle()).isPresent();
        });
        assertThat(roster.drivers().getFirst().shift())
                .isEqualTo(TimeWindow.on(A_DATE, LocalTime.of(8, 0), LocalTime.of(16, 0)));
    }

    @Test
    void GivenASeedVehicleWhoseDepotIsMissing_WhenLoaded_ThenLoadingFails() {
        String json = """
                {
                  "placedAt": "2026-01-05T06:00:00Z",
                  "lastChangedAt": "2026-01-05T06:00:00Z",
                  "depot": {"id": "11111111-1111-1111-1111-111111111111", "latitude": 31.25, "longitude": 34.79, "opens": "08:00", "closes": "18:00"},
                  "vehicles": [
                    {"id": "22222222-2222-2222-2222-222222220001", "name": "Van", "weightKg": 1000, "volumeL": 5000, "startDepot": "99999999-9999-9999-9999-999999999999", "endDepot": "11111111-1111-1111-1111-111111111111"}
                  ],
                  "drivers": [],
                  "orders": []
                }
                """;

        assertThatThrownBy(() -> SeedDay.read(MAPPER, json.getBytes(UTF_8), "test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("22222222-2222-2222-2222-222222220001")
                .hasMessageContaining("depot");
    }
}
