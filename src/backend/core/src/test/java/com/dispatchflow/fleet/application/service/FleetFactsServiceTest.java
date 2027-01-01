package com.dispatchflow.fleet.application.service;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;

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
import com.dispatchflow.fleet.domain.PlanUses;
import com.dispatchflow.fleet.domain.register.Capacity;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.fleet.domain.register.Plate;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.register.VehicleName;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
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
    private static final DepotId NORTH = FleetRegisterBuilder.NORTH;
    private static final DepotId SOUTH = FleetRegisterBuilder.SOUTH;
    private static final GeoPoint NORTH_POINT = GeoPoint.of(31.2518, 34.7913);
    private static final DepotHours DAY_HOURS = DepotHours.of(LocalTime.of(6, 0), LocalTime.of(20, 0));
    private static final Weight KILOGRAMS = Weight.kilograms(new BigDecimal("812.50"));
    private static final Volume LITRES = Volume.litres(new BigDecimal("6000.25"));
    private static final Capacity CAPACITY = Capacity.of(KILOGRAMS, LITRES);
    private static final LocalDate RETIRED_ON = LocalDate.of(2027, 6, 1);
    private static final Instant RETIRED_AT = Instant.parse("2027-06-01T08:00:00Z");

    private final InMemoryFleetRegisterRepository registers = new InMemoryFleetRegisterRepository();
    private final InMemoryDayRosterRepository rosters = new InMemoryDayRosterRepository();
    private final InMemoryDriverRepository drivers = new InMemoryDriverRepository();
    private final FixedAccounts accounts = new FixedAccounts();
    private final FleetFactsService facts = new FleetFactsService(registers, rosters, drivers, accounts);

    @Test
    void GivenARetiredDriverOnTheRoster_WhenTheRosterIsRead_ThenTheyAreLeftOut() {
        drivers.addSaved(aDriver().withId(DANA).build());
        drivers.addSaved(aDriver().withId(OMER).retired().build());
        accounts.addActiveDriver(DANA, "dana@dispatchflow.test");
        rosters.addSaved(DayRosterBuilder.aRoster()
                .withDriverDriving(DANA, V1)
                .withDriverDriving(OMER, V2)
                .withUnavailableVehicle(V2)
                .build());

        RosterFacts roster = facts.getRosterOn(DATE);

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
    void GivenADriverWhoseAccountLostTheRoleAndOneWithNoRecord_WhenTheRosterIsRead_ThenBothAreLeftOut() {
        drivers.addSaved(aDriver().withId(DANA).build());
        accounts.addAccountWithoutDriverRole(DANA);
        rosters.addSaved(DayRosterBuilder.aRoster()
                .withDriver(DANA)
                .withUnavailableDriver(NOA)
                .build());

        assertThat(facts.getRosterOn(DATE).drivers()).isEmpty();
    }

    @Test
    void GivenADateNobodyRostered_WhenTheRosterIsRead_ThenItHasNoDriver() {
        RosterFacts roster = facts.getRosterOn(DATE);

        assertThat(roster.date()).isEqualTo(DATE);
        assertThat(roster.drivers()).isEmpty();
        assertThat(roster.unavailableVehicles()).isEmpty();
    }

    @Test
    void GivenARetiredDriverOnTheRoster_WhenTheRosteredDriverIsLookedUp_ThenTheirEntryIsGivenAsRetired() {
        drivers.addSaved(aDriver().withId(OMER).retired().build());
        rosters.addSaved(DayRosterBuilder.aRoster().withUnavailableDriver(OMER).build());

        assertThat(facts.findRosteredDriver(DATE, OMER)).hasValueSatisfying(driver -> {
            assertThat(driver.status()).isEqualTo(DriverStatusFact.RETIRED);
            assertThat(driver.isAvailable()).isFalse();
            assertThat(driver.vehicle()).isEmpty();
        });
    }

    /** An anonymized record gives its own status: with no account set up, asking Access fails. */
    @Test
    void GivenAnAnonymizedDriverOnTheRoster_WhenTheRosteredDriverIsLookedUp_ThenTheirEntryIsGivenAsAnonymized() {
        drivers.addSaved(aDriver().withId(NOA).anonymized().build());
        rosters.addSaved(DayRosterBuilder.aRoster().withUnavailableDriver(NOA).build());

        assertThat(facts.findRosteredDriver(DATE, NOA))
                .hasValueSatisfying(driver -> assertThat(driver.status()).isEqualTo(DriverStatusFact.ANONYMIZED));
    }

    @Test
    void GivenADriverNotOnTheRoster_WhenTheRosteredDriverIsLookedUp_ThenItIsEmpty() {
        rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());

        assertThat(facts.findRosteredDriver(DATE, OMER)).isEmpty();
    }

    /**
     * Each value is compared whole, with a vehicle that starts at one depot and ends at another and
     * capacities no other number has, so a swapped depot, a swapped opening and closing time, or a
     * wrong capacity fails here.
     */
    @Test
    void GivenARegister_WhenRegisterIsRead_ThenEachDepotAndVehicleIsTranslatedWhole() {
        FleetRegister register = FleetRegister.empty();
        register.addDepot(NORTH, DepotName.of("North"), Optional.of(NORTH_POINT), Optional.of(DAY_HOURS));
        register.addDepot(SOUTH, DepotName.of("South"), Optional.empty(), Optional.empty());
        register.addVehicle(
                V1, new VehicleDetails(VehicleName.of("Van 1"), Plate.of("1111111"), CAPACITY, NORTH, SOUTH));
        register.addVehicle(
                V2, new VehicleDetails(VehicleName.of("Van 2"), Plate.of("2222222"), CAPACITY, SOUTH, SOUTH));
        register.retireVehicle(V2, PlanUses.none(), RETIRED_ON, RETIRED_AT);
        registers.addSaved(saveInMemory(register));

        RegisterFacts facts = this.facts.getFleetRegister();

        assertThat(facts.depots())
                .containsExactly(
                        new DepotFact(
                                NORTH,
                                Optional.of(NORTH_POINT),
                                Optional.of(new DepotFact.OpeningHours(LocalTime.of(6, 0), LocalTime.of(20, 0)))),
                        new DepotFact(SOUTH, Optional.empty(), Optional.empty()));
        assertThat(facts.vehicles())
                .containsExactly(
                        new VehicleFact(
                                V1, PlainText.of(TextKind.NAME, "Van 1"), KILOGRAMS, LITRES, NORTH, SOUTH, true),
                        new VehicleFact(
                                V2, PlainText.of(TextKind.NAME, "Van 2"), KILOGRAMS, LITRES, SOUTH, SOUTH, false));
    }

    @Test
    void GivenNoRegister_WhenRegisterIsRead_ThenItHasNoDepotAndNoVehicle() {
        assertThat(facts.getFleetRegister()).isEqualTo(new RegisterFacts(List.of(), List.of()));
    }
}
