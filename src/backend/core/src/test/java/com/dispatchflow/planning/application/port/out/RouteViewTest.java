package com.dispatchflow.planning.application.port.out;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solveTime;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.domain.plan.CheckState;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A route's planned distance and driving time, summed from its legs (FR-232), and when there is no
 * sum to give. The first test's legs each have their own length and time, so one left out or read
 * twice shows.
 */
class RouteViewTest {

    private static final long LEAVES = 25_200;

    private static final RouteView.Stop FIRST = stop(1, O1, Optional.of(arrivingAt(25_800, leg(600, 5_000))));
    private static final RouteView.Stop SECOND = stop(2, O2, Optional.of(arrivingAt(26_900, leg(800, 7_300))));
    private static final Optional<RoutePlan> TIMES =
            Optional.of(new RoutePlan(solveTime(LEAVES), solveTime(28_000), leg(1_100, 11_450)));

    @Test
    void GivenARouteWithTwoStops_WhenItsDistanceIsSummed_ThenTheLegToTheEndDepotCounts() {
        assertThat(route(CheckState.CHECKED, TIMES, FIRST, SECOND).travel())
                .contains(new RouteView.Travel(5_000 + 7_300 + 11_450, Duration.ofSeconds(600 + 800 + 1_100)));
    }

    /** It arrives at 07:10, waits until 09:00, and serves for 5 minutes. */
    @Test
    void GivenARouteThatWaitsBeforeAWindow_WhenItsDrivingTimeIsSummed_ThenTheWaitIsNotCounted() {
        StopPlan waits =
                new StopPlan(StopTimes.of(solveTime(25_800), solveTime(32_400), solveTime(32_700)), leg(600, 5_000));
        Optional<RoutePlan> times = Optional.of(new RoutePlan(solveTime(LEAVES), solveTime(33_300), leg(600, 5_000)));

        assertThat(route(CheckState.CHECKED, times, stop(1, O1, Optional.of(waits)))
                        .travel())
                .contains(new RouteView.Travel(10_000, Duration.ofSeconds(1_200)));
    }

    @Test
    void GivenARouteTheValidatorHasNotTimed_WhenItsTravelIsSummed_ThenThereIsNone() {
        assertThat(route(CheckState.CHECKED, Optional.empty(), stop(1, O1, Optional.empty()))
                        .travel())
                .isEmpty();
    }

    /** A stop served late joins a route without times of its own; the route keeps its times. */
    @Test
    void GivenATimedRouteWithAnUntimedStop_WhenItsTravelIsSummed_ThenThereIsNone() {
        assertThat(route(CheckState.CHECKED, TIMES, FIRST, stop(2, O2, Optional.empty()))
                        .travel())
                .isEmpty();
    }

    /**
     * Taking a stop off leaves the others' legs as they were timed, so the next one still starts from
     * the place the route no longer visits: the sum would be of a way nobody drives.
     */
    @Test
    void GivenARouteChangedSinceItsCheck_WhenItsTravelIsSummed_ThenThereIsNone() {
        assertThat(route(CheckState.NOT_YET_CHECKED, TIMES, SECOND).travel()).isEmpty();
    }

    /** A route whose last stop was taken off keeps the times it had, and nobody drives it. */
    @Test
    void GivenARouteWithNoStops_WhenItsTravelIsSummed_ThenThereIsNone() {
        assertThat(route(CheckState.CHECKED, Optional.empty()).travel()).isEmpty();
        assertThat(route(CheckState.CHECKED, TIMES).travel()).isEmpty();
    }

    private static RouteView route(CheckState check, Optional<RoutePlan> times, RouteView.Stop... stops) {
        return new RouteView(
                PlanId.of(uuid(1)),
                DayToSolve.DATE,
                new Plan.Status.Ready(),
                RouteId.of(uuid(2)),
                RouteIndex.of(1),
                V1,
                D1,
                Optional.empty(),
                check,
                Optional.empty(),
                times,
                Optional.empty(),
                List.of(stops));
    }

    private static RouteView.Stop stop(long n, OrderId order, Optional<StopPlan> plan) {
        return new RouteView.Stop(StopId.of(uuid(100 + n)), order, Attempt.FIRST, plan, Optional.empty());
    }

    private static StopPlan arrivingAt(long seconds, TravelLeg legIn) {
        return new StopPlan(StopTimes.of(solveTime(seconds), solveTime(seconds), solveTime(seconds + 300)), legIn);
    }

    private static TravelLeg leg(long seconds, long metres) {
        return TravelLeg.of(Duration.ofSeconds(seconds), metres);
    }
}
