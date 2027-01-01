package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.shared.DomainError;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The {@code kind} a rostered driver's vehicle is written with (ADR-155 decision 2), read from the
 * JSON, as Planning's {@code ContractKindsTest} reads its own: Jackson writes it from the contract's
 * discriminator mapping, so only the JSON shows what a client gets. Each is its record's {@code
 * codeOf}.
 */
class RosterContractKindsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<RosterVehicle> VEHICLES = List.of(
            new RosterVehicle.NotSet(), new RosterVehicle.NoVehicle(), new RosterVehicle.Assigned(DayRosterBuilder.V1));

    static Stream<RosterVehicle> vehicles() {
        return VEHICLES.stream();
    }

    @ParameterizedTest
    @MethodSource("vehicles")
    void GivenEachRosterVehicle_WhenItsKindIsWritten_ThenItIsItsRecordsCodeOf(RosterVehicle vehicle) {
        String written = JSON.writeValueAsString(FleetRosterController.toVehicleDto(vehicle));

        assertThat(JSON.readTree(written).path("kind").asString()).isEqualTo(DomainError.codeOf(vehicle.getClass()));
    }

    @Test
    void GivenAnAssignedVehicle_WhenWritten_ThenItCarriesTheVehicleIdAndTheOthersCarryNone() {
        assertThat(JSON.readTree(JSON.writeValueAsString(
                                FleetRosterController.toVehicleDto(new RosterVehicle.Assigned(DayRosterBuilder.V1))))
                        .path("vehicleId")
                        .asString())
                .isEqualTo(DayRosterBuilder.V1.value().toString());
        assertThat(JSON.readTree(
                                JSON.writeValueAsString(FleetRosterController.toVehicleDto(new RosterVehicle.NotSet())))
                        .has("vehicleId"))
                .isFalse();
    }

    @Test
    void GivenTheRosterVehicles_WhenTheVariantsAboveAreCounted_ThenNoneIsLeftOut() {
        assertThat(VEHICLES.stream().<Class<?>>map(Object::getClass).toList())
                .containsExactlyInAnyOrder(RosterVehicle.class.getPermittedSubclasses());
    }
}
