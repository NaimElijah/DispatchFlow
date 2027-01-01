package com.dispatchflow.planning.domain;

import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.domain.PlanningError.InvalidRouteTimes;
import com.dispatchflow.planning.domain.PlanningError.InvalidSolverName;
import com.dispatchflow.planning.domain.PlanningError.InvalidStopTimes;
import com.dispatchflow.planning.domain.PlanningError.InvalidTravelLeg;
import com.dispatchflow.planning.domain.PlanningError.MalformedRuleCode;
import com.dispatchflow.planning.domain.PlanningError.SeedOutOfRange;
import com.dispatchflow.planning.domain.PlanningError.SolveLimitOutOfRange;
import com.dispatchflow.planning.domain.PlanningError.TimeBeforeTheDay;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlanningValuesTest {

    private static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2027, 6, 15));
    private static final DeliveryDate NEXT_DATE = DeliveryDate.of(LocalDate.of(2027, 6, 16));
    private static final TravelLeg LEG = TravelLeg.of(Duration.ofSeconds(600), 5_000);

    @Test
    void GivenTheFirstRevision_WhenTheNextIsTaken_ThenItIsTwo() {
        assertThat(RevisionNo.FIRST.next()).isEqualTo(RevisionNo.of(2));
    }

    @Test
    void GivenAStoredRevisionBelowOne_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> RevisionNo.of(0)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 15, 30})
    void GivenAnIndexFromOneToThirty_WhenBuilt_ThenItIsKept(int index) {
        assertThat(RouteIndex.of(index).value()).isEqualTo(index);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 31, -1})
    void GivenAStoredIndexOutsideOneToThirty_WhenRebuilt_ThenStoredStateInvalid(int index) {
        assertThatThrownBy(() -> RouteIndex.of(index)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BR-03", "FR-91", "NFR-168", "BR-1000"})
    void GivenARequirementRowId_WhenARuleCodeIsBuilt_ThenItIsKeptAsGiven(String code) {
        assertThat(RuleCode.of(code).value()).isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "br-03", "BR03", "BR-", "B-03", "BR-03 ", "BR-12345", "ABCD-1"})
    void GivenTextThatIsNotARowId_WhenARuleCodeIsBuilt_ThenMalformedRuleCode(String code) {
        assertRefused(() -> RuleCode.of(code), new MalformedRuleCode());
    }

    @Test
    void GivenTheShiftRule_WhenItsCodeIsRead_ThenItIsBr06() {
        assertThat(RuleCode.SHIFTS).isEqualTo(RuleCode.of("BR-06"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ortools", "alns", "nearest_neighbour", "a"})
    void GivenALowerCaseName_WhenASolverNameIsBuilt_ThenItIsKept(String name) {
        assertThat(SolverName.of(name).value()).isEqualTo(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "OR-Tools", "1solver", "or tools", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void GivenTextThatIsNotASolverName_WhenBuilt_ThenInvalidSolverName(String name) {
        assertRefused(() -> SolverName.of(name), new InvalidSolverName());
    }

    @Test
    void GivenNoChoice_WhenTheDefaultSolverIsRead_ThenItIsOrTools() {
        assertThat(SolverName.OR_TOOLS).isEqualTo(SolverName.of("ortools"));
    }

    @ParameterizedTest
    @ValueSource(longs = {5, 45, 60})
    void GivenFiveToSixtySeconds_WhenADailyLimitIsBuilt_ThenItIsKept(long seconds) {
        assertThat(SolveLimit.daily(Duration.ofSeconds(seconds)).duration()).isEqualTo(Duration.ofSeconds(seconds));
    }

    @ParameterizedTest
    @ValueSource(longs = {4, 61, 0, -5})
    void GivenSecondsOutsideFiveToSixty_WhenADailyLimitIsBuilt_ThenSolveLimitOutOfRange(long seconds) {
        assertRefused(() -> SolveLimit.daily(Duration.ofSeconds(seconds)), new SolveLimitOutOfRange(seconds));
    }

    @Test
    void GivenAFractionOfASecond_WhenADailyLimitIsBuilt_ThenSolveLimitOutOfRange() {
        assertRefused(() -> SolveLimit.daily(Duration.ofMillis(10_500)), new SolveLimitOutOfRange(10));
    }

    @Test
    void GivenTheRequirements_WhenTheNamedLimitsAreRead_ThenTheyAreSixtyAndTwenty() {
        assertThat(SolveLimit.DEFAULT_DAILY.duration()).isEqualTo(Duration.ofSeconds(60));
        assertThat(SolveLimit.REOPTIMIZATION.duration()).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    void GivenTimesInOrder_WhenStopTimesAreBuilt_ThenTheyAreKept() {
        StopTimes times = StopTimes.of(solveTime(100), solveTime(100), solveTime(400));

        assertThat(times.start()).isEqualTo(solveTime(100));
    }

    @Test
    void GivenAStartBeforeTheArrival_WhenStopTimesAreBuilt_ThenInvalidStopTimes() {
        assertRefused(() -> StopTimes.of(solveTime(200), solveTime(100), solveTime(400)), new InvalidStopTimes());
    }

    @Test
    void GivenADepartureBeforeTheStart_WhenStopTimesAreBuilt_ThenInvalidStopTimes() {
        assertRefused(() -> StopTimes.of(solveTime(100), solveTime(300), solveTime(200)), new InvalidStopTimes());
    }

    @Test
    void GivenTimesOnTwoDates_WhenStopTimesAreBuilt_ThenInvalidStopTimes() {
        assertRefused(
                () -> StopTimes.of(solveTime(100), solveTime(100), SolveTime.of(NEXT_DATE, 200)),
                new InvalidStopTimes());
    }

    @Test
    void GivenTimesPastTheDaysEnd_WhenStopTimesAreBuilt_ThenTheyAreKept() {
        StopTimes times = StopTimes.of(solveTime(86_000), solveTime(86_400), solveTime(87_000));

        assertThat(times.departure()).isEqualTo(solveTime(87_000));
    }

    @Test
    void GivenAReturnBeforeTheDeparture_WhenARoutePlanIsBuilt_ThenInvalidRouteTimes() {
        assertRefused(() -> new RoutePlan(solveTime(30_000), solveTime(29_999), LEG), new InvalidRouteTimes());
    }

    @Test
    void GivenTimesFromTwoDates_WhenARoutePlanIsBuilt_ThenInvalidRouteTimes() {
        assertRefused(
                () -> new RoutePlan(solveTime(30_000), SolveTime.of(NEXT_DATE, 40_000), LEG), new InvalidRouteTimes());
    }

    @ParameterizedTest
    @ValueSource(longs = {30_000, 30_001, 88_200})
    void GivenAReturnAtOrAfterTheDeparture_WhenARoutePlanIsBuilt_ThenItIsKept(long returnsAt) {
        assertThat(new RoutePlan(solveTime(30_000), solveTime(returnsAt), LEG).returnsAt())
                .isEqualTo(solveTime(returnsAt));
    }

    @Test
    void GivenSecondsBelowZero_WhenASolveTimeIsBuilt_ThenTimeBeforeTheDay() {
        assertRefused(() -> SolveTime.of(DATE, -1), new TimeBeforeTheDay(DATE, -1));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 43_200, 86_400})
    void GivenSecondsWithinTheDay_WhenASolveTimeIsAsked_ThenItIsNotPastTheDay(long seconds) {
        assertThat(SolveTime.of(DATE, seconds).isPastTheDay()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {86_401, 90_000})
    void GivenSecondsPastTheDatesLength_WhenASolveTimeIsAsked_ThenItIsPastTheDay(long seconds) {
        assertThat(SolveTime.of(DATE, seconds).isPastTheDay()).isTrue();
    }

    @Test
    void GivenAFallBackDateOf25Hours_WhenATimeAfter24HoursIsAsked_ThenItIsNotPastTheDay() {
        DeliveryDate fallBack = DeliveryDate.of(LocalDate.of(2027, 10, 31));

        assertThat(SolveTime.of(fallBack, 90_000).isPastTheDay()).isFalse();
        assertThat(SolveTime.of(fallBack, 90_001).isPastTheDay()).isTrue();
    }

    @Test
    void GivenASpringForwardDateOf23Hours_WhenTimesAroundItsEndAreAsked_ThenOnlyOnePastItsLengthIsPastTheDay() {
        DeliveryDate springForward = DeliveryDate.of(LocalDate.of(2027, 3, 26));

        assertThat(SolveTime.of(springForward, 82_799).isPastTheDay()).isFalse();
        assertThat(SolveTime.of(springForward, 82_800).isPastTheDay()).isFalse();
        assertThat(SolveTime.of(springForward, 82_801).isPastTheDay()).isTrue();
        assertThat(SolveTime.of(springForward, 86_400).isPastTheDay()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 2_147_483_647})
    void GivenASeedFromZeroToTheLargestInt_WhenBuilt_ThenItIsKept(long value) {
        assertThat(Seed.of(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 2_147_483_648L, Long.MAX_VALUE})
    void GivenASeedOutsideZeroToTheLargestInt_WhenBuilt_ThenSeedOutOfRange(long value) {
        assertRefused(() -> Seed.of(value), new SeedOutOfRange());
    }

    @Test
    void GivenZeroSecondsAndMetres_WhenALegIsBuilt_ThenItIsKept() {
        assertThat(TravelLeg.of(Duration.ZERO, 0).metres()).isZero();
    }

    @Test
    void GivenNegativeSeconds_WhenALegIsBuilt_ThenInvalidTravelLeg() {
        assertRefused(() -> TravelLeg.of(Duration.ofSeconds(-1), 10), new InvalidTravelLeg());
    }

    @Test
    void GivenNegativeMetres_WhenALegIsBuilt_ThenInvalidTravelLeg() {
        assertRefused(() -> TravelLeg.of(Duration.ofSeconds(1), -10), new InvalidTravelLeg());
    }

    private static SolveTime solveTime(long seconds) {
        return SolveTime.of(DATE, seconds);
    }
}
