package com.dispatchflow.planning.application.service;

import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TextKind;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * A day to solve, as Fleet and Customers &amp; Orders answer it: one depot, three vehicles with a
 * driver each, and orders at places of their own, on the date of {@code PlanningFixtures.aPlan()}'s
 * plans. Its places are made up.
 */
public final class DayToSolve {

    /** The date, the one {@code aPlan()} opens its plans on. */
    public static final LocalDate TODAY = LocalDate.of(2027, 6, 15);

    /** The date as a delivery date. */
    public static final DeliveryDate DATE = DeliveryDate.of(TODAY);

    /** When each order was placed and last changed. */
    public static final Instant CHANGED = Instant.parse("2027-06-14T12:00:00Z");

    /** The one depot. */
    public static final DepotId DEPOT = DepotId.of(PlanningFixtures.uuid(401));

    /** Where the depot is. */
    public static final GeoPoint DEPOT_AT = GeoPoint.of(31.2520, 34.7915);

    /** The third vehicle's driver, whom the standard roster marks unavailable. */
    public static final AccountId D3 = AccountId.of(PlanningFixtures.uuid(203));

    /** A fourth order. */
    public static final OrderId O4 = OrderId.of(PlanningFixtures.uuid(304));

    /** The first order's place in the standard day. */
    public static final GeoPoint FIRST_PLACE = GeoPoint.of(31.2600, 34.8000);

    /** The second order's place. */
    public static final GeoPoint SECOND_PLACE = GeoPoint.of(31.2700, 34.8100);

    /** The third order's place. */
    public static final GeoPoint THIRD_PLACE = GeoPoint.of(31.2800, 34.8200);

    /** A fourth place. */
    public static final GeoPoint FOURTH_PLACE = GeoPoint.of(31.2900, 34.8300);

    private DayToSolve() {}

    /**
     * Returns the register: the depot, and the three vehicles, all active and based there.
     *
     * @return the register
     */
    public static RegisterFacts register() {
        return registerWith(vehicle(PlanningFixtures.V1), vehicle(PlanningFixtures.V2), vehicle(PlanningFixtures.V3));
    }

    /**
     * Returns a register of the depot and the given vehicles.
     *
     * @param vehicles the vehicles
     * @return the register
     */
    public static RegisterFacts registerWith(VehicleFact... vehicles) {
        DepotFact depot = new DepotFact(
                DEPOT,
                Optional.of(DEPOT_AT),
                Optional.of(new DepotFact.OpeningHours(LocalTime.of(6, 0), LocalTime.of(20, 0))));
        return new RegisterFacts(List.of(depot), List.of(vehicles));
    }

    /**
     * Returns an active vehicle of 500 kilograms and 2,000 litres, based at the depot.
     *
     * @param vehicle the vehicle
     * @return its fact
     */
    public static VehicleFact vehicle(VehicleId vehicle) {
        return new VehicleFact(
                vehicle,
                PlainText.of(TextKind.NAME, "Van " + vehicle.value().getLeastSignificantBits()),
                Weight.kilograms(BigDecimal.valueOf(500)),
                Volume.litres(BigDecimal.valueOf(2_000)),
                DEPOT,
                DEPOT,
                true);
    }

    /**
     * Returns the roster: D1 on V1 and D2 on V2, both available, and D3 on V3, unavailable.
     *
     * @return the roster
     */
    public static RosterFacts roster() {
        return rosterWith(
                List.of(),
                rostered(PlanningFixtures.D1, PlanningFixtures.V1, true),
                rostered(PlanningFixtures.D2, PlanningFixtures.V2, true),
                rostered(D3, PlanningFixtures.V3, false));
    }

    /**
     * Returns a roster of the given drivers, with vehicles marked unavailable.
     *
     * @param unavailableVehicles the vehicles marked unavailable on the date
     * @param drivers the rostered drivers
     * @return the roster
     */
    public static RosterFacts rosterWith(List<VehicleId> unavailableVehicles, RosteredDriver... drivers) {
        return new RosterFacts(DATE, List.of(drivers), unavailableVehicles);
    }

    /**
     * Returns an active driver on a 07:00 to 15:00 shift.
     *
     * @param driver the driver
     * @param vehicle the vehicle they drive
     * @param available whether they work as planned
     * @return the rostered driver
     */
    public static RosteredDriver rostered(AccountId driver, VehicleId vehicle, boolean available) {
        return new RosteredDriver(
                driver,
                TimeWindow.on(DATE, LocalTime.of(7, 0), LocalTime.of(15, 0)),
                Optional.of(vehicle),
                available,
                DriverStatusFact.ACTIVE);
    }

    /**
     * Returns the standard day's orders: O1, O2 and O3 at the first three places.
     *
     * @return the orders
     */
    public static List<OrderFact> orders() {
        return List.of(
                order(PlanningFixtures.O1, FIRST_PLACE),
                order(PlanningFixtures.O2, SECOND_PLACE),
                order(PlanningFixtures.O3, THIRD_PLACE));
    }

    /**
     * Returns an order at its first attempt, of 20 kilograms and 50 litres, due between 08:00 and
     * 12:00.
     *
     * @param order the order
     * @param at its customer's place
     * @return its fact
     */
    public static OrderFact order(OrderId order, GeoPoint at) {
        return orderAt(order, Optional.of(at));
    }

    /**
     * Returns an order whose customer's place may be unknown.
     *
     * @param order the order
     * @param at its customer's place, or empty
     * @return its fact
     */
    public static OrderFact orderAt(OrderId order, Optional<GeoPoint> at) {
        return new OrderFact(
                order,
                Attempt.FIRST,
                at,
                false,
                TimeWindow.on(DATE, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                Weight.kilograms(BigDecimal.valueOf(20)),
                Volume.litres(BigDecimal.valueOf(50)),
                Duration.ofMinutes(4),
                Priority.of(3),
                false,
                CHANGED,
                CHANGED);
    }
}
