package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.VehicleId;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * One broken rule, with what it concerns and by how much (BR-16, BR-57, DL §17). It mirrors the
 * Python {@code feasibility.Violation}; the adapter turns the optimizer's indices into these IDs.
 * Planning also makes one itself, for a broken lock or a result no plan could hold (FR-238,
 * ADR-112). While open on a plan it blocks publishing (BR-17).
 *
 * @param rule the rule broken
 * @param route the route it concerns, if one
 * @param order the order it concerns, if one
 * @param vehicle the vehicle it concerns, if one
 * @param driver the driver it concerns, if one
 * @param exceededBy by how much a time limit is passed, for a time rule
 * @param kilograms by how many kilograms the weight capacity is passed (BR-05)
 * @param litres by how many litres the volume capacity is passed (BR-05)
 */
public record Violation(
        RuleCode rule,
        Optional<RouteId> route,
        Optional<OrderId> order,
        Optional<VehicleId> vehicle,
        Optional<AccountId> driver,
        Optional<Duration> exceededBy,
        Optional<BigDecimal> kilograms,
        Optional<BigDecimal> litres) {

    /** Checks every part is present, possibly empty. */
    public Violation {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(exceededBy, "exceededBy");
        Objects.requireNonNull(kilograms, "kilograms");
        Objects.requireNonNull(litres, "litres");
    }

    /**
     * A violation of a rule that concerns one route.
     *
     * @param rule the rule broken
     * @param route the route
     * @return the violation, concerning nothing else
     */
    public static Violation onRoute(RuleCode rule, RouteId route) {
        return new Violation(
                rule,
                Optional.of(route),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /**
     * A violation of a rule that concerns one order, such as one served twice (BR-07).
     *
     * @param rule the rule broken
     * @param order the order
     * @return the violation, concerning nothing else
     */
    public static Violation onOrder(RuleCode rule, OrderId order) {
        return new Violation(
                rule,
                Optional.empty(),
                Optional.of(order),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /**
     * A violation of a rule that concerns one vehicle, such as one given two routes (BR-39).
     *
     * @param rule the rule broken
     * @param vehicle the vehicle
     * @return the violation, concerning nothing else
     */
    public static Violation onVehicle(RuleCode rule, VehicleId vehicle) {
        return new Violation(
                rule,
                Optional.empty(),
                Optional.empty(),
                Optional.of(vehicle),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /**
     * A violation of a rule that concerns one driver, such as one given two routes (BR-39).
     *
     * @param rule the rule broken
     * @param driver the driver's account
     * @return the violation, concerning nothing else
     */
    public static Violation onDriver(RuleCode rule, AccountId driver) {
        return new Violation(
                rule,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(driver),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /**
     * Whether this violation is of the given rule and concerns the given route.
     *
     * @param code the rule
     * @param routeId the route
     * @return {@code true} when both match
     */
    public boolean breaks(RuleCode code, RouteId routeId) {
        return rule.equals(code) && route.filter(routeId::equals).isPresent();
    }
}
