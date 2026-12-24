package com.dispatchflow.fleet.application.service;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.fleet.application.port.out.InMemoryDayRosterRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryDriverRepository;
import com.dispatchflow.fleet.application.port.out.InMemoryFleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Fleet's {@code FleetFacts} as Planning and Live Operations read it (DL §2.2, ADR-062), against
 * in-memory fakes of Fleet's repositories and fixed accounts: the register's depots and vehicles,
 * a date's roster keeping only its active drivers, and one driver's entry whatever their status.
 */
class FleetFactsServiceTest {

    private static final DeliveryDate DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final AccountId OMER = DayRosterBuilder.OMER;
    private static final AccountId NOA = DayRosterBuilder.NOA;
    private static final VehicleId V1 = DayRosterBuilder.V1;
    private static final VehicleId V2 = DayRosterBuilder.V2;

    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final InMemoryDayRosterRepository rosters = new InMemoryDayRosterRepository();
    private final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    private final FixedAccounts accounts = new FixedAccounts();
    private final FleetFactsService facts = new FleetFactsService(registers, rosters, drivers, accounts);

    @Test
    void GivenARetiredDriverOnTheRoster_WhenRosterOnIsRead_ThenTheyAreLeftOut() {
        drivers.holding(aDriver().withId(DANA).build());
        drivers.holding(aDriver().withId(OMER).retired().build());
        accounts.withActiveDriver(DANA, "dana@dispatchflow.test");
        rosters.holding(DayRosterBuilder.aRoster()
                .withDriverDriving(DANA, V1)
                .withDriverDriving(OMER, V2)
                .withUnavailableVehicle(V2)
                .build());

        RosterFacts roster = facts.rosterOn(DATE);

        assertThat(roster.drivers())
                .containsExactly(new RosteredDriver(
                        DANA,
                        TimeWindow.on(DATE, LocalTime.of(8, 0), LocalTime.of(16, 0)),
                        Optional.of(V1),
                        true,
                        DriverStatusFact.ACTIVE));
        assertThat(roster.unavailableVehicles()).containsExactly(V2);
    }

    @Test
    void GivenADriverWhoseAccountLostTheRoleAndOneWithNoRecord_WhenRosterOnIsRead_ThenBothAreLeftOut() {
        drivers.holding(aDriver().withId(DANA).build());
        accounts.withoutTheDriverRole(DANA);
        rosters.holding(DayRosterBuilder.aRoster()
                .withDriver(DANA)
                .withUnavailableDriver(NOA)
                .build());

        assertThat(facts.rosterOn(DATE).drivers()).isEmpty();
    }

    @Test
    void GivenADateNobodyRostered_WhenRosterOnIsRead_ThenItHasNoDriver() {
        RosterFacts roster = facts.rosterOn(DATE);

        assertThat(roster.date()).isEqualTo(DATE);
        assertThat(roster.drivers()).isEmpty();
        assertThat(roster.unavailableVehicles()).isEmpty();
    }

    @Test
    void GivenARetiredDriverOnTheRoster_WhenDriverOnIsRead_ThenTheirEntryIsGivenAsRetired() {
        drivers.holding(aDriver().withId(OMER).retired().build());
        rosters.holding(DayRosterBuilder.aRoster().withUnavailableDriver(OMER).build());

        assertThat(facts.driverOn(DATE, OMER)).hasValueSatisfying(driver -> {
            assertThat(driver.status()).isEqualTo(DriverStatusFact.RETIRED);
            assertThat(driver.available()).isFalse();
            assertThat(driver.vehicle()).isEmpty();
        });
    }

    @Test
    void GivenADriverNotOnTheRoster_WhenDriverOnIsRead_ThenItIsEmpty() {
        rosters.holding(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertThat(facts.driverOn(DATE, OMER)).isEmpty();
    }

    @Test
    void GivenARegister_WhenRegisterIsRead_ThenItsDepotsAndVehiclesAreTranslated() {
        registers.holding(aRegister()
                .withActiveVehicles(1)
                .withVehicle(FleetRegisterBuilder.retiredVehicle(2))
                .build());

        RegisterFacts register = facts.register();

        assertThat(register.depots())
                .extracting(DepotFact::depot)
                .containsExactly(FleetRegisterBuilder.NORTH, FleetRegisterBuilder.SOUTH);
        assertThat(register.depots().getFirst().location()).isPresent();
        assertThat(register.depots().getFirst().hours()).isPresent();
        assertThat(register.vehicles())
                .extracting(VehicleFact::vehicle, VehicleFact::active)
                .containsExactly(tuple(V1, true), tuple(V2, false));
        VehicleFact first = register.vehicles().getFirst();
        assertThat(first.name().text()).isEqualTo("Vehicle 1");
        assertThat(first.startDepot()).isEqualTo(FleetRegisterBuilder.NORTH);
        assertThat(first.endDepot()).isEqualTo(FleetRegisterBuilder.NORTH);
    }

    @Test
    void GivenNoRegister_WhenRegisterIsRead_ThenItHasNoDepotAndNoVehicle() {
        assertThat(facts.register()).isEqualTo(new RegisterFacts(List.of(), List.of()));
    }
}
