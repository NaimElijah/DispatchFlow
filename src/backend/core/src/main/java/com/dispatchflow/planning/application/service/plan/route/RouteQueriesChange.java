package com.dispatchflow.planning.application.service.plan.route;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.ActorRole;
import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.orders.application.api.StopOrders;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.RouteChangesView;
import com.dispatchflow.planning.application.port.out.RouteView;
import com.dispatchflow.planning.application.port.out.plan.LoadingListView;
import com.dispatchflow.planning.application.port.out.plan.PrintableRouteView;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.application.NotFound;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only transactions of {@link RouteQueries}: each screen's reads of Planning's views and
 * of the stops' and depots' details, with the data scope of BR-02 and BR-41, and the points a
 * route's line runs through, which {@link RouteQueries} sends to the road network (TS §6.2,
 * ADR-129).
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RouteQueriesChange {

    private static final String KIND = "Route";

    /** The fewest points a line joins. */
    private static final int LINE_ENDS = 2;

    private final PlanningViews views;
    private final OrdersForDate ordersForDate;
    private final StopOrders stopOrders;
    private final FleetFacts fleetFacts;

    /**
     * Creates the transactions.
     *
     * @param views Planning's read side
     * @param ordersForDate the date's orders, for each stop's location, weight and volume
     * @param stopOrders each stop's address, phones and notes, as a driver sees them, read for all
     *     the route's orders in one call (FR-86, FR-87)
     * @param fleetFacts Fleet's register, for the depots' locations
     */
    public RouteQueriesChange(
            PlanningViews views, OrdersForDate ordersForDate, StopOrders stopOrders, FleetFacts fleetFacts) {
        this.views = views;
        this.ordersForDate = ordersForDate;
        this.stopOrders = stopOrders;
        this.fleetFacts = fleetFacts;
    }

    /**
     * The points the route's line runs through, from its start depot through its stops to its end
     * depot, for the road network before the line is drawn (FR-24). The plan's routes and stops
     * hold none of these places, so each is the one its module knows now. A place that module
     * doesn't know is left out, and the line joins the others: a cancelled order's, one put back to
     * another date, or a customer's whose new address isn't placed yet.
     *
     * @param actor the dispatcher, or the route's driver for a plan in force (BR-02, BR-41)
     * @param route the route
     * @return the route, its index for its colour and label (FR-148), and its points in driving order;
     *     no points for a route with no stops, which isn't driven, or with fewer than two known places
     * @throws NotFound when no plan holds the route, or the actor may not see it
     */
    public Waypoints getWaypoints(Actor actor, RouteId route) {
        RouteView found = views.findRoute(route)
                .filter(candidate -> maySee(actor, candidate))
                .orElseThrow(() -> new NotFound(KIND, route.value()));
        List<GeoPoint> points = found.stops().isEmpty() ? List.of() : listPoints(found);
        return new Waypoints(route, found.index(), points.size() < LINE_ENDS ? List.of() : points);
    }

    /** A dispatcher sees every route; a driver only their own, once its plan is in force. */
    private static boolean maySee(Actor actor, RouteView route) {
        boolean inForce = route.planStatus() instanceof Plan.Status.Published
                || route.planStatus() instanceof Plan.Status.Completed;
        boolean theirOwn =
                actor.roles().contains(ActorRole.DRIVER) && route.driver().equals(actor.account());
        return actor.isAdminOrDispatcher() || (inForce && theirOwn);
    }

    private List<GeoPoint> listPoints(RouteView route) {
        RegisterFacts register = fleetFacts.getFleetRegister();
        Optional<VehicleFact> vehicle = register.vehicles().stream()
                .filter(candidate -> candidate.vehicle().equals(route.vehicle()))
                .findFirst();
        Map<OrderId, GeoPoint> placeOfOrder = new HashMap<>();
        ordersForDate
                .listUncancelledOn(route.date())
                .forEach(order -> order.location().ifPresent(place -> placeOfOrder.put(order.order(), place)));
        List<Optional<GeoPoint>> places = new ArrayList<>();
        places.add(vehicle.flatMap(driven -> findPlace(register, driven.startDepot())));
        route.stops().forEach(stop -> places.add(Optional.ofNullable(placeOfOrder.get(stop.order()))));
        places.add(vehicle.flatMap(driven -> findPlace(register, driven.endDepot())));
        return places.stream().flatMap(Optional::stream).toList();
    }

    private static Optional<GeoPoint> findPlace(RegisterFacts register, DepotId depot) {
        return register.depots().stream()
                .filter(candidate -> candidate.depot().equals(depot))
                .findFirst()
                .flatMap(DepotFact::location);
    }

    /**
     * The route to print or export (FR-72).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher, or the route's driver for a plan in force (BR-02, BR-41)
     * @param route the route
     * @return its stops in order, with their addresses, phones, notes, weight and volume
     * @throws NotFound when no plan holds the route, or the actor may not see it
     */
    public PrintableRouteView getPrintableRoute(Actor actor, RouteId route) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * The route's loading list, the last stop first (FR-153).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher, or the route's driver for a plan in force (BR-02, BR-41)
     * @param route the route
     * @return its orders in reverse stop order, with their weight and volume
     * @throws NotFound when no plan holds the route, or the actor may not see it
     */
    public LoadingListView getLoadingList(Actor actor, RouteId route) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * What changed on the route since a revision the driver saw (FR-249, FR-97).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher, or the route's driver (BR-02, BR-41)
     * @param route the route
     * @param revision the revision compared from, 1 or more
     * @return the stops added, removed and reordered since then
     * @throws NotFound when no published plan holds the route at that revision, or the actor may not
     *     see it
     */
    public RouteChangesView changesSince(Actor actor, RouteId route, int revision) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * A route's points, which the road network's line runs through. They are customers' places, so
     * they print redacted.
     *
     * @param route the route
     * @param index the route's index, for its colour and label (FR-148)
     * @param points the start depot, the stops and the end depot, in driving order, or none when the
     *     route has no line
     */
    public record Waypoints(RouteId route, RouteIndex index, List<GeoPoint> points) implements PersonalData {

        /** Checks every part is present, and copies the points. */
        public Waypoints {
            Objects.requireNonNull(route, "route");
            Objects.requireNonNull(index, "index");
            points = List.copyOf(points);
        }

        /**
         * A form that hides the points.
         *
         * @return {@code Waypoints[redacted]}
         */
        @Override
        public String toString() {
            return "Waypoints[redacted]";
        }
    }
}
