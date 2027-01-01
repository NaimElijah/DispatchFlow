package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.VehicleId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * What each position of a daily request stands for, so the answer's indexes turn back into the
 * core's IDs: the contract refers to an order, a vehicle or a driver by its position in the
 * request's lists. An order's attempt is never sent, nor is the target of a pin whose vehicle or
 * driver the request leaves out, so both are kept here.
 *
 * @param orders each order by its position, with its attempt
 * @param vehicles each vehicle by its position
 * @param drivers each driver by its position
 * @param pins the request's pins by their order, so a pin sent as {@code TARGET_NOT_SENT} gets its
 *     target back
 */
record Positions(
        List<OrderAt> orders, List<VehicleId> vehicles, List<AccountId> drivers, Map<OrderId, PinTarget> pins) {

    /** Checks every part is present, and copies them. */
    Positions {
        orders = List.copyOf(orders);
        vehicles = List.copyOf(vehicles);
        drivers = List.copyOf(drivers);
        pins = Map.copyOf(pins);
    }

    /**
     * One order of the request, and the attempt it was on when the request was built.
     *
     * @param order the order
     * @param attempt its current attempt
     */
    record OrderAt(OrderId order, Attempt attempt) {

        /** Checks both parts are present. */
        OrderAt {
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(attempt, "attempt");
        }
    }

    /**
     * The order at a position.
     *
     * @param index the answer's {@code orderIndex}
     * @return the order with its attempt
     * @throws UnknownAnswer when the index is missing or outside the request's orders
     */
    OrderAt requireOrderAt(@Nullable Integer index) {
        return requireElementAt(orders, index, "orderIndex");
    }

    /**
     * The vehicle at a position.
     *
     * @param index the answer's {@code vehicleIndex}
     * @return the vehicle
     * @throws UnknownAnswer when the index is missing or outside the request's vehicles
     */
    VehicleId requireVehicleAt(@Nullable Integer index) {
        return requireElementAt(vehicles, index, "vehicleIndex");
    }

    /**
     * The driver at a position.
     *
     * @param index the answer's {@code driverIndex}
     * @return the driver's account
     * @throws UnknownAnswer when the index is missing or outside the request's drivers
     */
    AccountId requireDriverAt(@Nullable Integer index) {
        return requireElementAt(drivers, index, "driverIndex");
    }

    /**
     * The target of an order's pin, as the request held it.
     *
     * @param order the order
     * @return the target
     * @throws UnknownAnswer when the request held no pin for it
     */
    PinTarget requirePin(OrderId order) {
        PinTarget target = pins.get(order);
        if (target == null) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "pin");
        }
        return target;
    }

    private static <T> T requireElementAt(List<T> list, @Nullable Integer index, String field) {
        if (index == null) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, field);
        }
        if (index < 0 || index >= list.size()) {
            throw new UnknownAnswer(UnknownAnswer.INDEX_OUT_OF_RANGE, field);
        }
        return list.get(index);
    }
}
