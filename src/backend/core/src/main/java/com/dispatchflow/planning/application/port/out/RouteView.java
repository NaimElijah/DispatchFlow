package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.plan.CheckState;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.planning.domain.plan.RouteLock;
import com.dispatchflow.planning.domain.reconciliation.LateOutcome;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.planning.domain.solution.Withdrawal;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.VehicleId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One route of a plan as the planning screens show it: its label and colour slot, its vehicle and
 * driver, its lock, its check state, and its stops with their planned times and legs (FR-24, FR-25,
 * FR-143, FR-148, FR-151, FR-232, FR-241, FR-395). {@link #travel()} sums its legs; its waiting time
 * follows from its stops' times (FR-232).
 *
 * <p>It holds Planning's data only. A stop's window, demand, door flag and location are Customers
 * &amp; Orders', and a vehicle's capacity and a driver's shift are Fleet's: the screen reads them
 * through those modules' queries.
 *
 * @param plan the plan that holds the route
 * @param date the plan's delivery date
 * @param planStatus the plan's state, which decides who may see the route (BR-41)
 * @param route the route
 * @param index its stable index from 1 to 30, its label and colour slot (FR-148, FR-240)
 * @param vehicle its vehicle
 * @param driver its driver
 * @param lock its lock, if it has one (FR-147)
 * @param checkState whether the validator checked it since its last change (FR-395)
 * @param withdrawal why it was withdrawn mid-route, if it was (FR-267)
 * @param times when it leaves and returns, and its last leg, when the validator timed it
 * @param confirmedReturn the return time a confirmed hand-over set, if one did (FR-394)
 * @param stops its stops, in planned order
 */
public record RouteView(
        PlanId plan,
        DeliveryDate date,
        Plan.Status planStatus,
        RouteId route,
        RouteIndex index,
        VehicleId vehicle,
        AccountId driver,
        Optional<RouteLock> lock,
        CheckState checkState,
        Optional<Withdrawal> withdrawal,
        Optional<RoutePlan> times,
        Optional<SolveTime> confirmedReturn,
        List<Stop> stops) {

    /** Checks every part is present, possibly empty, and copies the stops. */
    public RouteView {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(planStatus, "planStatus");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(index, "index");
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(lock, "lock");
        Objects.requireNonNull(checkState, "checkState");
        Objects.requireNonNull(withdrawal, "withdrawal");
        Objects.requireNonNull(times, "times");
        Objects.requireNonNull(confirmedReturn, "confirmedReturn");
        stops = List.copyOf(stops);
    }

    /**
     * The route's planned distance and driving time: every stop's leg in, and the leg to its end
     * (FR-17, FR-232).
     *
     * <p>There is a sum only for a route the validator judged as it is now, and timed whole. A route
     * that lost a stop since is not yet checked (FR-395): it keeps its other stops' old legs, which no
     * longer join up. So this takes a checked route's legs as joined up. {@code Plan}'s {@code
     * recordRouteCheck}, {@code handOver} and {@code reconcileLateOutcome}, which nothing calls
     * yet, would break that (#457).
     *
     * @return the sums, or empty when a leg is missing or may be out of date, and for a route with no
     *     stops, which isn't driven
     */
    public Optional<Travel> travel() {
        if (checkState != CheckState.CHECKED || times.isEmpty() || stops.isEmpty()) {
            return Optional.empty();
        }
        List<TravelLeg> legs = new ArrayList<>();
        for (Stop stop : stops) {
            if (stop.stopPlan().isEmpty()) {
                return Optional.empty();
            }
            legs.add(stop.stopPlan().get().legIn());
        }
        legs.add(times.get().legToEnd());
        return Optional.of(new Travel(
                legs.stream().mapToLong(TravelLeg::metres).sum(),
                legs.stream().map(TravelLeg::travel).reduce(Duration.ZERO, Duration::plus)));
    }

    /**
     * How far a route goes and how long it drives for, together, so neither shows without the other.
     *
     * @param metres its distance by road
     * @param driving its travel time with the plan's buffer, without waiting or service (FR-401)
     */
    public record Travel(long metres, Duration driving) {

        /** Checks the driving time is present. */
        public Travel {
            Objects.requireNonNull(driving, "driving");
        }
    }

    /**
     * One stop of the route (FR-241, FR-385).
     *
     * @param stop the stop
     * @param order its order
     * @param attempt its attempt
     * @param stopPlan its planned times and the leg into it, when the validator timed it (BR-14)
     * @param lateOutcome how a late fact put it here, if one did (DL §8)
     */
    public record Stop(
            StopId stop,
            OrderId order,
            Attempt attempt,
            Optional<StopPlan> stopPlan,
            Optional<LateOutcome> lateOutcome) {

        /** Checks every part is present, possibly empty. */
        public Stop {
            Objects.requireNonNull(stop, "stop");
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(attempt, "attempt");
            Objects.requireNonNull(stopPlan, "stopPlan");
            Objects.requireNonNull(lateOutcome, "lateOutcome");
        }
    }
}
