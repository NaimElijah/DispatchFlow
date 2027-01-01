package com.dispatchflow.fleet.domain.roster;

import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.DANA;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.DAY_SHIFT;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.FALL_BACK;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.NOA;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.OMER;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.ORDINARY_DAY;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.ROSTER_ID;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.SPRING_FORWARD;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.TODAY;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.V1;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.V2;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.V3;
import static com.dispatchflow.fleet.domain.roster.DayRosterBuilder.aRoster;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.DriverAlreadyHasVehicle;
import com.dispatchflow.fleet.domain.FleetError.DriverMarkedUnavailable;
import com.dispatchflow.fleet.domain.FleetError.DriverNotRostered;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.FleetError.VehicleAlreadyAssigned;
import com.dispatchflow.fleet.domain.FleetError.VehicleNotActive;
import com.dispatchflow.fleet.domain.RosterDefault;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverBuilder;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.VehicleId;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * One date's roster (DL §4.2): who works, when, and with which vehicle (FR-54, FR-190), its
 * defaults (FR-79, FR-189, ADR-103), availability (FR-07, FR-82, FR-300) and hand-over (FR-191,
 * FR-302).
 */
class DayRosterTest {

    private static final ShiftHours EARLY = ShiftHours.of(LocalTime.of(6, 0), LocalTime.of(14, 0));
    private static final ShiftHours LATE = ShiftHours.of(LocalTime.of(10, 0), LocalTime.of(18, 0));
    private static final List<VehicleId> ALL_ACTIVE = List.of(V1, V2, V3);

    private static void assertRefusedUnchanged(DayRoster roster, ThrowingCallable call, DomainError expected) {
        RosterDescription before = RosterDescription.of(roster);

        assertRefused(call, expected);

        assertThat(RosterDescription.of(roster)).isEqualTo(before);
        assertThat(roster.pendingEvents()).isEmpty();
    }

    private static RosterEntry entry(
            AccountId driver, ShiftHours hours, RosterVehicle vehicle, Availability availability) {
        return new RosterEntry(driver, Shift.on(ORDINARY_DAY, hours), vehicle, availability);
    }

    private static RosterDefault activeDefault(AccountId driver, ShiftHours hours, VehicleId vehicle) {
        return RosterDefault.forWorkday(driver, hours, vehicle, ActiveState.ACTIVE);
    }

    private static RosterVehicle assigned(VehicleId vehicle) {
        return new RosterVehicle.Assigned(vehicle);
    }

    private static RosterVehicle vehicleOf(DayRoster roster, AccountId driver) {
        return roster.entryOf(driver).orElseThrow().vehicle();
    }

    // --- a past date (BR-142)

    /** A dispatcher's command, run on a day of the test's choice. */
    interface DatedCommand {
        void run(DayRoster roster, LocalDate today);
    }

    private static Arguments datedCommand(String name, DatedCommand command) {
        return Arguments.of(name, command);
    }

    /** Every command a dispatcher gives. Each changes {@link #aRosterEachCommandChanges}. */
    static Stream<Arguments> dispatchersCommands() {
        return Stream.of(
                datedCommand(
                        "fill",
                        (roster, today) -> roster.fill(List.of(activeDefault(NOA, DAY_SHIFT, V2)), ALL_ACTIVE, today)),
                datedCommand(
                        "change a shift", (roster, today) -> roster.changeShift(DANA, LATE, ActiveState.ACTIVE, today)),
                datedCommand(
                        "assign",
                        (roster, today) ->
                                roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, today)),
                datedCommand("unassign", (roster, today) -> roster.unassignVehicle(DANA, today)),
                datedCommand("mark a driver unavailable", (roster, today) -> roster.markDriverUnavailable(DANA, today)),
                datedCommand("mark a driver available", (roster, today) -> roster.markDriverAvailable(OMER, today)),
                datedCommand(
                        "mark a vehicle unavailable",
                        (roster, today) -> roster.markVehicleUnavailable(V1, ActiveState.ACTIVE, today)),
                datedCommand("mark a vehicle available", (roster, today) -> roster.markVehicleAvailable(V3, today)));
    }

    private static DayRoster aRosterEachCommandChanges() {
        return aRoster()
                .withDriver(DANA)
                .withUnavailableDriver(OMER)
                .withUnavailableVehicle(V3)
                .build();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispatchersCommands")
    void GivenYesterdaysRoster_WhenADispatcherChangesIt_ThenDateInPast(String name, DatedCommand command) {
        DayRoster roster = aRosterEachCommandChanges();
        LocalDate dayAfter = ORDINARY_DAY.value().plusDays(1);

        assertRefusedUnchanged(roster, () -> command.run(roster, dayAfter), new DateInPast(ORDINARY_DAY));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispatchersCommands")
    void GivenTodaysRoster_WhenADispatcherChangesIt_ThenItChanges(String name, DatedCommand command) {
        DayRoster roster = aRosterEachCommandChanges();
        RosterDescription before = RosterDescription.of(roster);

        command.run(roster, ORDINARY_DAY.value());

        assertThat(RosterDescription.of(roster)).isNotEqualTo(before);
    }

    /**
     * The dispatcher's commands that have a rule besides the past date, each called so that it
     * breaks that rule too: it names NOA, who has no shift, or says that the driver or the vehicle
     * is not active.
     */
    static Stream<Arguments> commandsBreakingAnotherRule() {
        ActiveState inactive = ActiveState.NOT_ACTIVE;
        return Stream.of(
                datedCommand("change a shift", (roster, today) -> roster.changeShift(DANA, LATE, inactive, today)),
                datedCommand("assign", (roster, today) -> roster.assignVehicle(DANA, V1, inactive, inactive, today)),
                datedCommand("unassign", (roster, today) -> roster.unassignVehicle(NOA, today)),
                datedCommand("mark a driver unavailable", (roster, today) -> roster.markDriverUnavailable(NOA, today)),
                datedCommand("mark a driver available", (roster, today) -> roster.markDriverAvailable(NOA, today)),
                datedCommand(
                        "mark a vehicle unavailable",
                        (roster, today) -> roster.markVehicleUnavailable(V1, inactive, today)));
    }

    /**
     * A past date is refused before the roster's other rules, the order the contract lists for
     * setting a shift and for giving or taking a vehicle. Marking availability, which the contract
     * doesn't have yet, follows the same order.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("commandsBreakingAnotherRule")
    void GivenYesterdaysRosterAndAnotherRuleBroken_WhenADispatcherChangesIt_ThenDateInPast(
            String name, DatedCommand command) {
        DayRoster roster = aRosterEachCommandChanges();
        LocalDate dayAfter = ORDINARY_DAY.value().plusDays(1);

        assertRefusedUnchanged(roster, () -> command.run(roster, dayAfter), new DateInPast(ORDINARY_DAY));
    }

    // --- opening and filling (FR-79, FR-189, ADR-103)

    @Test
    void GivenADate_WhenItsRosterIsOpened_ThenItIsNewAndEmpty() {
        DayRoster roster = DayRoster.open(ROSTER_ID, ORDINARY_DAY);

        assertThat(roster.date()).isEqualTo(ORDINARY_DAY);
        assertThat(roster.savedVersion()).isEmpty();
        assertThat(RosterDescription.of(roster)).isEqualTo(new RosterDescription(ORDINARY_DAY, List.of(), List.of()));
        assertThat(roster.pendingEvents()).isEmpty();
    }

    @Test
    void GivenDefaults_WhenAnEmptyRosterIsFilled_ThenEachDriverGetsTheirShiftAndVehicle() {
        DayRoster roster = aRoster().build();

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, DAY_SHIFT, V1), activeDefault(OMER, EARLY, V2)), ALL_ACTIVE, TODAY);

        assertThat(roster.entries())
                .containsExactly(
                        entry(DANA, DAY_SHIFT, assigned(V1), Availability.AVAILABLE),
                        entry(OMER, EARLY, assigned(V2), Availability.AVAILABLE));
        assertThat(fill).isEqualTo(new RosterFill(List.of(DANA, OMER), List.of()));
    }

    @Test
    void GivenADispatcherSetADriversShift_WhenTheRosterIsFilled_ThenTheyGetTheDefaultVehicleAndKeepTheirShift() {
        DayRoster roster = DayRoster.open(ROSTER_ID, ORDINARY_DAY);
        roster.changeShift(DANA, LATE, ActiveState.ACTIVE, TODAY);

        RosterFill fill = roster.fill(List.of(activeDefault(DANA, DAY_SHIFT, V1)), ALL_ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA)).contains(entry(DANA, LATE, assigned(V1), Availability.AVAILABLE));
        assertThat(fill.filledDrivers()).containsExactly(DANA);
    }

    @Test
    void GivenAMondayOnlyTemplateAndATuesdayShiftSetByHand_WhenTheRosterIsFilled_ThenTheDriverGetsTheDefaultVehicle() {
        Driver dana = DriverBuilder.aDriver()
                .withWeeklyShifts(WeeklyShifts.of(Map.of(DayOfWeek.MONDAY, EARLY)))
                .build();
        DayRoster tuesday = DayRoster.open(ROSTER_ID, ORDINARY_DAY);
        tuesday.changeShift(DANA, LATE, ActiveState.ACTIVE, TODAY);

        RosterFill fill = tuesday.fill(
                dana.rosterDefaultOn(ORDINARY_DAY, ActiveState.ACTIVE).stream().toList(), ALL_ACTIVE, TODAY);

        assertThat(tuesday.entryOf(DANA))
                .contains(entry(DANA, LATE, assigned(DriverBuilder.DEFAULT_VEHICLE), Availability.AVAILABLE));
        assertThat(fill).isEqualTo(new RosterFill(List.of(DANA), List.of()));
    }

    @Test
    void GivenADayOffDefaultForADriverNotOnTheRoster_WhenTheRosterIsFilled_ThenTheyAreNotAddedAndNothingIsReported() {
        DayRoster roster = aRoster().build();

        RosterFill fill = roster.fill(
                List.of(
                        RosterDefault.forDayOff(DANA, V1, ActiveState.ACTIVE),
                        RosterDefault.forDayOff(OMER, V2, ActiveState.NOT_ACTIVE)),
                ALL_ACTIVE,
                TODAY);

        assertThat(roster.entries()).isEmpty();
        assertThat(fill).isEqualTo(new RosterFill(List.of(), List.of()));
    }

    @Test
    void GivenADispatcherChoseNoVehicleForADriver_WhenTheRosterIsFilled_ThenTheyStayWithoutOne() {
        DayRoster roster = aRoster().withDriverWithoutVehicle(DANA).build();

        RosterFill fill = roster.fill(List.of(activeDefault(DANA, EARLY, V1)), ALL_ACTIVE, TODAY);

        assertThat(RosterDescription.of(roster))
                .isEqualTo(aRoster().withDriverWithoutVehicle(DANA).description());
        assertThat(fill).isEqualTo(new RosterFill(List.of(), List.of()));
    }

    @Test
    void GivenADispatcherGaveADriverAVehicle_WhenTheRosterIsFilled_ThenTheyKeepIt() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V2).build();

        roster.fill(List.of(activeDefault(DANA, EARLY, V1)), ALL_ACTIVE, TODAY);

        assertThat(RosterDescription.of(roster))
                .isEqualTo(aRoster().withDriverDriving(DANA, V2).description());
    }

    @Test
    void
            GivenAnUnavailableDriverWithNoVehicleSet_WhenTheRosterIsFilled_ThenTheyGetTheDefaultVehicleAndStayUnavailable() {
        DayRoster roster = aRoster().withUnavailableDriver(DANA).build();

        roster.fill(List.of(activeDefault(DANA, EARLY, V1)), ALL_ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA)).contains(entry(DANA, DAY_SHIFT, assigned(V1), Availability.UNAVAILABLE));
    }

    @Test
    void GivenAFilledRoster_WhenFilledAgain_ThenNothingChangesAndNothingIsReported() {
        DayRoster roster = aRoster().build();
        List<RosterDefault> defaults = List.of(activeDefault(DANA, DAY_SHIFT, V1));
        roster.fill(defaults, ALL_ACTIVE, TODAY);
        RosterDescription once = RosterDescription.of(roster);

        RosterFill again = roster.fill(defaults, ALL_ACTIVE, TODAY);

        assertThat(RosterDescription.of(roster)).isEqualTo(once);
        assertThat(again).isEqualTo(new RosterFill(List.of(), List.of()));
    }

    @Test
    void GivenTwoDefaultsForOneDriver_WhenTheRosterIsFilled_ThenTheFirstIsKept() {
        DayRoster roster = aRoster().build();

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, DAY_SHIFT, V1), activeDefault(DANA, EARLY, V2)), ALL_ACTIVE, TODAY);

        assertThat(roster.entries()).containsExactly(entry(DANA, DAY_SHIFT, assigned(V1), Availability.AVAILABLE));
        assertThat(fill).isEqualTo(new RosterFill(List.of(DANA), List.of()));
    }

    @Test
    void GivenTwoDefaultsForOneVehicle_WhenTheRosterIsFilled_ThenTheSecondDriverIsSkippedWithVehicleAlreadyAssigned() {
        DayRoster roster = aRoster().build();

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, DAY_SHIFT, V1), activeDefault(OMER, EARLY, V1)), ALL_ACTIVE, TODAY);

        assertThat(roster.entries()).containsExactly(entry(DANA, DAY_SHIFT, assigned(V1), Availability.AVAILABLE));
        assertThat(fill)
                .isEqualTo(new RosterFill(
                        List.of(DANA), List.of(new SkippedDriver(OMER, new VehicleAlreadyAssigned(V1, DANA)))));
    }

    @Test
    void GivenADefaultVehicleSomeoneAlreadyDrives_WhenTheRosterIsFilled_ThenThatDriverIsSkippedAndTheOthersFilled() {
        DayRoster roster = aRoster().withDriverDriving(NOA, V1).build();

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, DAY_SHIFT, V1), activeDefault(OMER, EARLY, V2)), ALL_ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA)).isEmpty();
        assertThat(vehicleOf(roster, OMER)).isEqualTo(assigned(V2));
        assertThat(fill.skippedDrivers()).containsExactly(new SkippedDriver(DANA, new VehicleAlreadyAssigned(V1, NOA)));
    }

    @Test
    void GivenADriverWhoseShiftIsSetAndWhoseDefaultVehicleIsTaken_WhenTheRosterIsFilled_ThenTheirEntryStaysAsItWas() {
        DayRoster roster = aRoster().withDriverDriving(NOA, V1).withDriver(DANA).build();

        RosterFill fill = roster.fill(List.of(activeDefault(DANA, EARLY, V1)), ALL_ACTIVE, TODAY);

        assertThat(RosterDescription.of(roster))
                .isEqualTo(aRoster().withDriverDriving(NOA, V1).withDriver(DANA).description());
        assertThat(fill.skippedDrivers()).containsExactly(new SkippedDriver(DANA, new VehicleAlreadyAssigned(V1, NOA)));
    }

    @Test
    void GivenARetiredOrUnknownDefaultVehicle_WhenTheRosterIsFilled_ThenThatDriverIsSkippedWithVehicleNotActive() {
        DayRoster roster = aRoster().build();

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, DAY_SHIFT, V1), activeDefault(OMER, EARLY, V2)), List.of(V2), TODAY);

        assertThat(roster.entryOf(DANA)).isEmpty();
        assertThat(fill)
                .isEqualTo(new RosterFill(List.of(OMER), List.of(new SkippedDriver(DANA, new VehicleNotActive(V1)))));
    }

    @Test
    void
            GivenADefaultShiftInTheSkippedHour_WhenTheSpringForwardRosterIsFilled_ThenThatDriverIsSkippedWithNonexistentLocalTime() {
        DayRoster roster = aRoster().on(SPRING_FORWARD).build();
        ShiftHours twoThirty = ShiftHours.of(LocalTime.of(2, 30), LocalTime.of(10, 0));

        RosterFill fill = roster.fill(
                List.of(activeDefault(DANA, twoThirty, V1), activeDefault(OMER, DAY_SHIFT, V2)), ALL_ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA)).isEmpty();
        assertThat(fill)
                .isEqualTo(new RosterFill(
                        List.of(OMER),
                        List.of(new SkippedDriver(
                                DANA,
                                new NonexistentLocalTime(SPRING_FORWARD.value().atTime(2, 30))))));
    }

    @Test
    void GivenADriverWhoseAccountIsNotAnActiveDriver_WhenTheRosterIsFilled_ThenTheyAreSkippedWithNotAnActiveDriver() {
        DayRoster roster = aRoster().withDriver(DANA).build();
        List<RosterDefault> defaults = List.of(
                RosterDefault.forWorkday(DANA, DAY_SHIFT, V1, ActiveState.NOT_ACTIVE),
                RosterDefault.forWorkday(OMER, EARLY, V2, ActiveState.NOT_ACTIVE),
                activeDefault(NOA, EARLY, V3));

        RosterFill fill = roster.fill(defaults, ALL_ACTIVE, TODAY);

        assertThat(vehicleOf(roster, DANA)).isEqualTo(new RosterVehicle.NotSet());
        assertThat(roster.entryOf(OMER)).isEmpty();
        assertThat(fill)
                .isEqualTo(new RosterFill(
                        List.of(NOA),
                        List.of(
                                new SkippedDriver(DANA, new NotAnActiveDriver(DANA)),
                                new SkippedDriver(OMER, new NotAnActiveDriver(OMER)))));
    }

    // --- shifts (FR-54, FR-190)

    @Test
    void GivenAnActiveDriverNotYetRostered_WhenTheirShiftIsSet_ThenTheyWorkThatShiftWithTheirVehicleNotSet() {
        DayRoster roster = aRoster().build();

        roster.changeShift(DANA, EARLY, ActiveState.ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA))
                .contains(entry(DANA, EARLY, new RosterVehicle.NotSet(), Availability.AVAILABLE));
        assertThat(roster.entryOf(OMER)).isEmpty();
    }

    @Test
    void GivenARosteredDriver_WhenTheirShiftChanges_ThenTheyKeepTheirVehicle() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        roster.changeShift(DANA, EARLY, ActiveState.ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA)).contains(entry(DANA, EARLY, assigned(V1), Availability.AVAILABLE));
    }

    @Test
    void GivenAnUnavailableDriver_WhenTheirShiftChanges_ThenTheyStayUnavailable() {
        DayRoster roster = aRoster().withUnavailableDriver(DANA).build();

        roster.changeShift(DANA, EARLY, ActiveState.ACTIVE, TODAY);

        assertThat(roster.entryOf(DANA))
                .contains(entry(DANA, EARLY, new RosterVehicle.NotSet(), Availability.UNAVAILABLE));
    }

    @Test
    void GivenADriverWhoIsNotActive_WhenTheirShiftIsSet_ThenNotAnActiveDriver() {
        DayRoster roster = aRoster().build();

        assertRefusedUnchanged(
                roster,
                () -> roster.changeShift(DANA, EARLY, ActiveState.NOT_ACTIVE, TODAY),
                new NotAnActiveDriver(DANA));
    }

    @Test
    void GivenAShiftStartingInTheSkippedHour_WhenSetOn26March2027_ThenNonexistentLocalTime() {
        DayRoster roster = aRoster().on(SPRING_FORWARD).withDriver(DANA).build();

        assertRefusedUnchanged(
                roster,
                () -> roster.changeShift(
                        DANA, ShiftHours.of(LocalTime.of(2, 0), LocalTime.of(9, 0)), ActiveState.ACTIVE, TODAY),
                new NonexistentLocalTime(SPRING_FORWARD.value().atTime(2, 0)));
    }

    @Test
    void GivenAShiftStartingInTheRepeatedHour_WhenSetOn31October2027_ThenItStartsAtTheFirstOccurrence() {
        DayRoster roster = aRoster().on(FALL_BACK).build();

        roster.changeShift(DANA, ShiftHours.of(LocalTime.of(1, 30), LocalTime.of(9, 0)), ActiveState.ACTIVE, TODAY);

        Shift shift = roster.entryOf(DANA).orElseThrow().shift();
        assertThat(shift.date()).isEqualTo(FALL_BACK);
        assertThat(shift.startSinceMidnight().seconds()).isEqualTo(5_400);
        assertThat(shift.endSinceMidnight().seconds()).isEqualTo(36_000);
    }

    // --- vehicles (DL §4.2)

    @Test
    void GivenARosteredDriverAndAFreeVehicle_WhenAssigned_ThenTheDriverDrivesIt() {
        DayRoster roster = aRoster().withDriver(DANA).build();

        roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY);

        assertThat(vehicleOf(roster, DANA)).isEqualTo(assigned(V1));
    }

    @Test
    void GivenAVehicleAnotherDriverDrives_WhenAssigned_ThenVehicleAlreadyAssigned() {
        DayRoster roster =
                aRoster().withDriverDriving(OMER, V1).withDriver(DANA).build();

        assertRefusedUnchanged(
                roster,
                () -> roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY),
                new VehicleAlreadyAssigned(V1, OMER));
    }

    @Test
    void GivenADriverWhoDrivesAnotherVehicle_WhenAssigned_ThenDriverAlreadyHasVehicle() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V2).build();

        assertRefusedUnchanged(
                roster,
                () -> roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY),
                new DriverAlreadyHasVehicle(DANA, V2));
    }

    @Test
    void GivenADriverAlreadyDrivingTheVehicle_WhenAssignedItAgain_ThenNothingChanges() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY);

        assertThat(RosterDescription.of(roster))
                .isEqualTo(aRoster().withDriverDriving(DANA, V1).description());
    }

    @Test
    void GivenARetiredVehicle_WhenAssigned_ThenVehicleNotActive() {
        DayRoster roster = aRoster().withDriver(DANA).build();

        assertRefusedUnchanged(
                roster,
                () -> roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.NOT_ACTIVE, TODAY),
                new VehicleNotActive(V1));
    }

    @Test
    void GivenADriverWhoIsNoLongerActive_WhenAssigned_ThenNotAnActiveDriver() {
        DayRoster roster = aRoster().withDriver(DANA).build();

        assertRefusedUnchanged(
                roster,
                () -> roster.assignVehicle(DANA, V1, ActiveState.NOT_ACTIVE, ActiveState.ACTIVE, TODAY),
                new NotAnActiveDriver(DANA));
    }

    interface Command {
        void run(DayRoster roster);
    }

    static Stream<Arguments> commandsNeedingARosteredDriver() {
        return Stream.of(
                Arguments.of("assign", (Command)
                        roster -> roster.assignVehicle(DANA, V1, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY)),
                Arguments.of("unassign", (Command) roster -> roster.unassignVehicle(DANA, TODAY)),
                Arguments.of("mark unavailable", (Command) roster -> roster.markDriverUnavailable(DANA, TODAY)),
                Arguments.of("mark available", (Command) roster -> roster.markDriverAvailable(DANA, TODAY)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("commandsNeedingARosteredDriver")
    void GivenADriverWithNoShiftOnTheDate_WhenACommandNeedsTheirEntry_ThenDriverNotRostered(
            String name, Command command) {
        DayRoster roster = aRoster().build();

        assertRefusedUnchanged(roster, () -> command.run(roster), new DriverNotRostered(DANA));
    }

    @Test
    void GivenADriverWithAVehicle_WhenUnassigned_ThenTheyWorkWithNoVehicleAsAChoiceMade() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        roster.unassignVehicle(DANA, TODAY);

        assertThat(roster.entryOf(DANA))
                .contains(entry(DANA, DAY_SHIFT, new RosterVehicle.NoVehicle(), Availability.AVAILABLE));
    }

    // --- availability (FR-07, FR-82, FR-300, FR-301)

    @Test
    void GivenAnAvailableDriverWithAVehicle_WhenMarkedUnavailable_ThenTheyAreUnavailableAndKeepTheVehicle() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        roster.markDriverUnavailable(DANA, TODAY);

        assertThat(roster.entryOf(DANA)).contains(entry(DANA, DAY_SHIFT, assigned(V1), Availability.UNAVAILABLE));
    }

    @Test
    void GivenAnUnavailableDriver_WhenMarkedAvailableAgain_ThenTheyAreAvailable() {
        DayRoster roster = aRoster().withUnavailableDriver(DANA).build();

        roster.markDriverAvailable(DANA, TODAY);

        assertThat(roster.entryOf(DANA).orElseThrow().availability()).isEqualTo(Availability.AVAILABLE);
    }

    @Test
    void GivenActiveVehicles_WhenMarkedUnavailableOnceOrTwice_ThenEachIsListedOnceAndKeepsItsDriver() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        roster.markVehicleUnavailable(V1, ActiveState.ACTIVE, TODAY);
        roster.markVehicleUnavailable(V3, ActiveState.ACTIVE, TODAY);
        roster.markVehicleUnavailable(V1, ActiveState.ACTIVE, TODAY);

        assertThat(roster.unavailableVehicles()).containsExactly(V1, V3);
        assertThat(roster.isUnavailable(V1)).isTrue();
        assertThat(vehicleOf(roster, DANA)).isEqualTo(assigned(V1));
    }

    @Test
    void GivenAnUnavailableVehicle_WhenMarkedAvailableAgain_ThenItIsNoLongerListed() {
        DayRoster roster =
                aRoster().withUnavailableVehicle(V1).withUnavailableVehicle(V3).build();

        roster.markVehicleAvailable(V1, TODAY);

        assertThat(roster.unavailableVehicles()).containsExactly(V3);
        assertThat(roster.isUnavailable(V1)).isFalse();
    }

    @Test
    void GivenNoVehicle_WhenMarkedAvailableOrAskedAbout_ThenTheMissingArgumentIsNamed() {
        DayRoster roster = aRoster().withUnavailableVehicle(V1).build();

        assertThatThrownBy(() -> roster.markVehicleAvailable(null, TODAY))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("vehicle");
        assertThatThrownBy(() -> roster.isUnavailable(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("vehicle");
        assertThat(RosterDescription.of(roster))
                .isEqualTo(aRoster().withUnavailableVehicle(V1).description());
    }

    @Test
    void GivenAVehicleTheRegisterDoesNotHoldAsActive_WhenMarkedUnavailable_ThenVehicleNotActive() {
        DayRoster roster = aRoster().build();

        assertRefusedUnchanged(
                roster,
                () -> roster.markVehicleUnavailable(V1, ActiveState.NOT_ACTIVE, TODAY),
                new VehicleNotActive(V1));
    }

    // --- hand-over (FR-191, FR-302)

    @Test
    void GivenAFreeAvailableDriver_WhenAskedIfTheyCanTakeAVehicle_ThenTheyCanWithTheirShift() {
        DayRoster roster =
                aRoster().withDriverDriving(DANA, V1).withDriver(OMER).build();

        Assignability answer = roster.checkAssignable(V1, OMER, ActiveState.ACTIVE);

        assertThat(answer).isEqualTo(new Assignability.Assignable(Shift.on(ORDINARY_DAY, DAY_SHIFT)));
        assertThat(answer.requireShift()).isEqualTo(Shift.on(ORDINARY_DAY, DAY_SHIFT));
    }

    @Test
    void GivenTheDriverWhoAlreadyDrivesTheVehicle_WhenAskedIfTheyCanTakeIt_ThenTheyCan() {
        DayRoster roster = aRoster().withDriverDriving(OMER, V1).build();

        assertThat(roster.checkAssignable(V1, OMER, ActiveState.ACTIVE))
                .isEqualTo(new Assignability.Assignable(Shift.on(ORDINARY_DAY, DAY_SHIFT)));
    }

    @Test
    void GivenADriverMarkedUnavailable_WhenAskedIfTheyCanTakeAVehicle_ThenDriverMarkedUnavailable() {
        DayRoster roster = aRoster()
                .withDriverDriving(DANA, V1)
                .withUnavailableDriver(OMER)
                .build();

        Assignability answer = roster.checkAssignable(V1, OMER, ActiveState.ACTIVE);

        assertThat(answer).isEqualTo(new Assignability.NotAssignable(new DriverMarkedUnavailable(OMER)));
        assertRefusedUnchanged(roster, answer::requireShift, new DriverMarkedUnavailable(OMER));
    }

    @Test
    void GivenARetiredDriverStillOnAFilledRoster_WhenAskedIfTheyCanTakeAVehicle_ThenNotAnActiveDriver() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();
        roster.fill(List.of(activeDefault(OMER, DAY_SHIFT, V2)), ALL_ACTIVE, TODAY);

        assertRefused(
                () -> roster.checkAssignable(V1, OMER, ActiveState.NOT_ACTIVE).requireShift(),
                new NotAnActiveDriver(OMER));
    }

    @Test
    void GivenADriverNotOnTheRoster_WhenAskedIfTheyCanTakeAVehicle_ThenDriverNotRostered() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        assertRefused(
                () -> roster.checkAssignable(V1, OMER, ActiveState.ACTIVE).requireShift(), new DriverNotRostered(OMER));
    }

    @Test
    void GivenADriverWhoDrivesAnotherVehicle_WhenAskedIfTheyCanTakeOne_ThenDriverAlreadyHasVehicle() {
        DayRoster roster = aRoster()
                .withDriverDriving(DANA, V1)
                .withDriverDriving(OMER, V2)
                .build();

        assertRefused(
                () -> roster.checkAssignable(V1, OMER, ActiveState.ACTIVE).requireShift(),
                new DriverAlreadyHasVehicle(OMER, V2));
    }

    @Test
    void GivenAHandedOverRoute_WhenItsVehicleMovesWithIt_ThenTheNewDriverDrivesItAndTheOldOneHasNone() {
        DayRoster roster =
                aRoster().withDriverDriving(DANA, V1).withDriver(OMER).build();

        roster.moveVehicleWithRoute(V1, DANA, OMER);

        assertThat(vehicleOf(roster, DANA)).isEqualTo(new RosterVehicle.NoVehicle());
        assertThat(vehicleOf(roster, OMER)).isEqualTo(assigned(V1));
        assertThat(roster.pendingEvents()).isEmpty();
    }

    @Test
    void GivenTheVehicleMovedAwayWithARoute_WhenTheRosterIsFilled_ThenTheOldDriverIsNotGivenItBack() {
        DayRoster roster =
                aRoster().withDriverDriving(DANA, V1).withDriver(OMER).build();
        roster.moveVehicleWithRoute(V1, DANA, OMER);

        RosterFill fill = roster.fill(List.of(activeDefault(DANA, DAY_SHIFT, V1)), ALL_ACTIVE, TODAY);

        assertThat(vehicleOf(roster, DANA)).isEqualTo(new RosterVehicle.NoVehicle());
        assertThat(fill).isEqualTo(new RosterFill(List.of(), List.of()));
    }

    @Test
    void GivenTheMoveAlreadyMade_WhenTheSameEventIsDeliveredAgain_ThenNothingChanges() {
        DayRoster roster =
                aRoster().withDriver(DANA).withDriverDriving(OMER, V1).build();

        roster.moveVehicleWithRoute(V1, DANA, OMER);

        assertThat(RosterDescription.of(roster))
                .isEqualTo(
                        aRoster().withDriver(DANA).withDriverDriving(OMER, V1).description());
    }

    @Test
    void GivenAVehicleNoOneDrivesOnTheDate_WhenItMovesWithARoute_ThenTheNewDriverDrivesIt() {
        DayRoster roster = aRoster().withDriver(DANA).withDriver(OMER).build();

        roster.moveVehicleWithRoute(V1, DANA, OMER);

        assertThat(vehicleOf(roster, OMER)).isEqualTo(assigned(V1));
        assertThat(vehicleOf(roster, DANA)).isEqualTo(new RosterVehicle.NotSet());
    }

    @Test
    void GivenTheNewDriverMarkedUnavailableSinceTheHandOver_WhenTheVehicleMoves_ThenTheRosterStillFollowsThePlan() {
        DayRoster roster = aRoster()
                .withDriverDriving(DANA, V1)
                .withUnavailableDriver(OMER)
                .build();

        roster.moveVehicleWithRoute(V1, DANA, OMER);

        assertThat(vehicleOf(roster, OMER)).isEqualTo(assigned(V1));
    }

    @Test
    void GivenAThirdDriverNowDrivesTheVehicle_WhenItMovesWithARoute_ThenVehicleAlreadyAssigned() {
        DayRoster roster = aRoster()
                .withDriver(DANA)
                .withDriverDriving(NOA, V1)
                .withDriver(OMER)
                .build();

        assertRefusedUnchanged(
                roster, () -> roster.moveVehicleWithRoute(V1, DANA, OMER), new VehicleAlreadyAssigned(V1, NOA));
    }

    @Test
    void GivenTheNewDriverDrivesAnotherVehicle_WhenAVehicleMovesToThem_ThenDriverAlreadyHasVehicle() {
        DayRoster roster = aRoster()
                .withDriverDriving(DANA, V1)
                .withDriverDriving(OMER, V2)
                .build();

        assertRefusedUnchanged(
                roster, () -> roster.moveVehicleWithRoute(V1, DANA, OMER), new DriverAlreadyHasVehicle(OMER, V2));
    }

    @Test
    void GivenTheNewDriverNotOnTheRoster_WhenAVehicleMovesToThem_ThenDriverNotRostered() {
        DayRoster roster = aRoster().withDriverDriving(DANA, V1).build();

        assertRefusedUnchanged(roster, () -> roster.moveVehicleWithRoute(V1, DANA, OMER), new DriverNotRostered(OMER));
    }

    @Test
    void GivenAMissingArgument_WhenAVehicleMovesWithARouteOrAnEntryIsAskedFor_ThenTheMissingArgumentIsNamed() {
        DayRoster roster =
                aRoster().withDriverDriving(DANA, V1).withDriver(OMER).build();

        assertThatThrownBy(() -> roster.moveVehicleWithRoute(null, DANA, OMER))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("vehicle");
        assertThatThrownBy(() -> roster.moveVehicleWithRoute(V1, null, OMER))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("from");
        assertThatThrownBy(() -> roster.moveVehicleWithRoute(V1, DANA, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("to");
        assertThatThrownBy(() -> roster.entryOf(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("driver");
        assertThat(RosterDescription.of(roster))
                .isEqualTo(
                        aRoster().withDriverDriving(DANA, V1).withDriver(OMER).description());
    }

    // --- the lifecycle of one driver's entry

    enum EntryState {
        NOT_ROSTERED,
        AVAILABLE_WITHOUT_VEHICLE,
        AVAILABLE_WITH_VEHICLE,
        UNAVAILABLE
    }

    /** The allowed result of a command, as a check on the roster, or the named error. */
    record Expected(
            @Nullable Consumer<DayRoster> check, @Nullable DomainError error) {

        static Expected accepted(Consumer<DayRoster> check) {
            return new Expected(check, null);
        }

        static Expected refused(DomainError error) {
            return new Expected(null, error);
        }
    }

    private static DayRoster rosterWithOmerIn(EntryState state) {
        DayRosterBuilder builder = aRoster().withDriverDriving(DANA, V1);
        return switch (state) {
            case NOT_ROSTERED -> builder.build();
            case AVAILABLE_WITHOUT_VEHICLE -> builder.withDriver(OMER).build();
            case AVAILABLE_WITH_VEHICLE -> builder.withDriverDriving(OMER, V2).build();
            case UNAVAILABLE -> builder.withUnavailableDriver(OMER).build();
        };
    }

    private static Consumer<DayRoster> omerIs(ShiftHours hours, RosterVehicle vehicle, Availability availability) {
        return roster -> assertThat(roster.entryOf(OMER)).contains(entry(OMER, hours, vehicle, availability));
    }

    static Stream<Arguments> lifecycle() {
        Command changeShift = roster -> roster.changeShift(OMER, EARLY, ActiveState.ACTIVE, TODAY);
        Command assign = roster -> roster.assignVehicle(OMER, V3, ActiveState.ACTIVE, ActiveState.ACTIVE, TODAY);
        Command unassign = roster -> roster.unassignVehicle(OMER, TODAY);
        Command unavailable = roster -> roster.markDriverUnavailable(OMER, TODAY);
        Command available = roster -> roster.markDriverAvailable(OMER, TODAY);
        Command handOver = roster -> roster.moveVehicleWithRoute(V1, DANA, OMER);
        Command check =
                roster -> roster.checkAssignable(V1, OMER, ActiveState.ACTIVE).requireShift();
        RosterVehicle notSet = new RosterVehicle.NotSet();
        RosterVehicle none = new RosterVehicle.NoVehicle();
        Availability up = Availability.AVAILABLE;
        Availability down = Availability.UNAVAILABLE;
        Expected notRostered = Expected.refused(new DriverNotRostered(OMER));
        Expected hasV2 = Expected.refused(new DriverAlreadyHasVehicle(OMER, V2));
        Expected unchangedFree = Expected.accepted(omerIs(DAY_SHIFT, notSet, up));
        return Stream.of(
                Arguments.of(
                        EntryState.NOT_ROSTERED,
                        "change shift",
                        changeShift,
                        Expected.accepted(omerIs(EARLY, notSet, up))),
                Arguments.of(EntryState.NOT_ROSTERED, "assign", assign, notRostered),
                Arguments.of(EntryState.NOT_ROSTERED, "unassign", unassign, notRostered),
                Arguments.of(EntryState.NOT_ROSTERED, "mark unavailable", unavailable, notRostered),
                Arguments.of(EntryState.NOT_ROSTERED, "mark available", available, notRostered),
                Arguments.of(EntryState.NOT_ROSTERED, "hand over", handOver, notRostered),
                Arguments.of(EntryState.NOT_ROSTERED, "check assignable", check, notRostered),
                Arguments.of(
                        EntryState.AVAILABLE_WITHOUT_VEHICLE,
                        "change shift",
                        changeShift,
                        Expected.accepted(omerIs(EARLY, notSet, up))),
                Arguments.of(
                        EntryState.AVAILABLE_WITHOUT_VEHICLE,
                        "assign",
                        assign,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V3), up))),
                Arguments.of(
                        EntryState.AVAILABLE_WITHOUT_VEHICLE,
                        "unassign",
                        unassign,
                        Expected.accepted(omerIs(DAY_SHIFT, none, up))),
                Arguments.of(
                        EntryState.AVAILABLE_WITHOUT_VEHICLE,
                        "mark unavailable",
                        unavailable,
                        Expected.accepted(omerIs(DAY_SHIFT, notSet, down))),
                Arguments.of(EntryState.AVAILABLE_WITHOUT_VEHICLE, "mark available", available, unchangedFree),
                Arguments.of(
                        EntryState.AVAILABLE_WITHOUT_VEHICLE,
                        "hand over",
                        handOver,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V1), up))),
                Arguments.of(EntryState.AVAILABLE_WITHOUT_VEHICLE, "check assignable", check, unchangedFree),
                Arguments.of(
                        EntryState.AVAILABLE_WITH_VEHICLE,
                        "change shift",
                        changeShift,
                        Expected.accepted(omerIs(EARLY, assigned(V2), up))),
                Arguments.of(EntryState.AVAILABLE_WITH_VEHICLE, "assign", assign, hasV2),
                Arguments.of(
                        EntryState.AVAILABLE_WITH_VEHICLE,
                        "unassign",
                        unassign,
                        Expected.accepted(omerIs(DAY_SHIFT, none, up))),
                Arguments.of(
                        EntryState.AVAILABLE_WITH_VEHICLE,
                        "mark unavailable",
                        unavailable,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V2), down))),
                Arguments.of(
                        EntryState.AVAILABLE_WITH_VEHICLE,
                        "mark available",
                        available,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V2), up))),
                Arguments.of(EntryState.AVAILABLE_WITH_VEHICLE, "hand over", handOver, hasV2),
                Arguments.of(EntryState.AVAILABLE_WITH_VEHICLE, "check assignable", check, hasV2),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "change shift",
                        changeShift,
                        Expected.accepted(omerIs(EARLY, notSet, down))),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "assign",
                        assign,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V3), down))),
                Arguments.of(
                        EntryState.UNAVAILABLE, "unassign", unassign, Expected.accepted(omerIs(DAY_SHIFT, none, down))),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "mark unavailable",
                        unavailable,
                        Expected.accepted(omerIs(DAY_SHIFT, notSet, down))),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "mark available",
                        available,
                        Expected.accepted(omerIs(DAY_SHIFT, notSet, up))),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "hand over",
                        handOver,
                        Expected.accepted(omerIs(DAY_SHIFT, assigned(V1), down))),
                Arguments.of(
                        EntryState.UNAVAILABLE,
                        "check assignable",
                        check,
                        Expected.refused(new DriverMarkedUnavailable(OMER))));
    }

    @ParameterizedTest(name = "{0}, {1}")
    @MethodSource("lifecycle")
    void GivenADriversEntryInEachState_WhenEachCommandRuns_ThenItReachesTheAllowedResultOrRefusesWithTheNamedError(
            EntryState state, String name, Command command, Expected expected) {
        DayRoster roster = rosterWithOmerIn(state);

        if (expected.error() != null) {
            assertRefusedUnchanged(roster, () -> command.run(roster), expected.error());
        } else {
            command.run(roster);
            Objects.requireNonNull(expected.check()).accept(roster);
            assertThat(roster.pendingEvents()).isEmpty();
        }
    }
}
