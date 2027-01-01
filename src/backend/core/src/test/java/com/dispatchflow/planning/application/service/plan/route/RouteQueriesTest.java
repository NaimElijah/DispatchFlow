package com.dispatchflow.planning.application.service.plan.route;

import static com.dispatchflow.planning.application.service.DayToSolve.DEPOT;
import static com.dispatchflow.planning.application.service.DayToSolve.DEPOT_AT;
import static com.dispatchflow.planning.application.service.DayToSolve.FIRST_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.FOURTH_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.SECOND_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.order;
import static com.dispatchflow.planning.application.service.DayToSolve.orderAt;
import static com.dispatchflow.planning.application.service.ReadPlans.ROUTE;
import static com.dispatchflow.planning.application.service.ReadPlans.workspace;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.StopOrders;
import com.dispatchflow.planning.application.port.out.InMemoryPlanningViews;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShape;
import com.dispatchflow.planning.application.port.out.plan.RouteShapeView;
import com.dispatchflow.planning.application.port.out.plan.RouteShapes;
import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.basis.SolveBasis;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A route's line along the roads (FR-24, FR-148): the points it runs through, from the fleet's
 * depots and the date's orders, what happens when the road network is down, and who may see it: the
 * dispatcher every route, a driver only their own once its plan is in force (BR-02, BR-41).
 */
class RouteQueriesTest {

    private static final Plan.Status READY = new Plan.Status.Ready();
    private static final Plan.Status PUBLISHED = new Plan.Status.Published(RevisionNo.FIRST);
    private static final Instant WHEN = Instant.parse("2027-06-14T12:00:00Z");
    private static final DepotId END_DEPOT = DepotId.of(PlanningFixtures.uuid(402));
    private static final GeoPoint END_DEPOT_AT = GeoPoint.of(31.3000, 34.8400);
    private static final List<GeoPoint> ROAD = List.of(DEPOT_AT, GeoPoint.of(31.2555, 34.7955), END_DEPOT_AT);

    private final Actor dispatcher = TestActors.dispatcher();
    private final Actor driver = TestActors.driver();
    private final InMemoryPlanningViews views = new InMemoryPlanningViews();
    private final RecordedRouteShapes roads = new RecordedRouteShapes();
    private RegisterFacts register = registerEndingAt(Optional.of(END_DEPOT_AT));
    private List<OrderFact> orders = List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE), order(O3, FOURTH_PLACE));

    // --- the points and the line

    @Test
    void GivenARoute_WhenTheShapeIsRead_ThenTheWaypointsRunStartDepotStopsEndDepot() {
        addPlanToViews(READY, O2, O1);

        RouteShapeView shape = queries().getShape(dispatcher, ROUTE);

        assertThat(roads.asked).containsExactly(List.of(DEPOT_AT, SECOND_PLACE, FIRST_PLACE, END_DEPOT_AT));
        assertThat(shape).isEqualTo(new RouteShapeView(ROUTE, RouteIndex.of(3), new RouteShape(ROAD)));
    }

    @Test
    void GivenARouteWithNoStops_WhenTheShapeIsRead_ThenTheLineIsEmptyAndTheRoadNetworkIsNotAsked() {
        addPlanToViews(READY);

        RouteShapeView shape = queries().getShape(dispatcher, ROUTE);

        assertThat(shape.shape().line()).isEmpty();
        assertThat(roads.asked).isEmpty();
    }

    @Test
    void GivenAStopWhoseOrderIsCancelledOrHasNoPlace_WhenTheShapeIsRead_ThenTheLineJoinsTheOtherPoints() {
        orders = List.of(order(O1, FIRST_PLACE), orderAt(O2, Optional.empty()));
        addPlanToViews(READY, O3, O1, O2);

        queries().getShape(dispatcher, ROUTE);

        assertThat(roads.asked).containsExactly(List.of(DEPOT_AT, FIRST_PLACE, END_DEPOT_AT));
    }

    @Test
    void GivenAnEndDepotWithNoPlace_WhenTheShapeIsRead_ThenTheLineEndsAtTheLastStop() {
        register = registerEndingAt(Optional.empty());
        addPlanToViews(READY, O1);

        queries().getShape(dispatcher, ROUTE);

        assertThat(roads.asked).containsExactly(List.of(DEPOT_AT, FIRST_PLACE));
    }

    @Test
    void GivenOnlyOnePlaceIsKnown_WhenTheShapeIsRead_ThenTheLineIsEmptyAndTheRoadNetworkIsNotAsked() {
        register = new RegisterFacts(List.of(), register.vehicles());
        addPlanToViews(READY, O1);

        assertThat(queries().getShape(dispatcher, ROUTE).shape().line()).isEmpty();
        assertThat(roads.asked).isEmpty();
    }

    @Test
    void GivenTheRoadNetworkIsDown_WhenTheShapeIsRead_ThenRoadNetworkUnavailable() {
        addPlanToViews(READY, O1);
        roads.down = true;

        assertThatThrownBy(() -> queries().getShape(dispatcher, ROUTE)).isInstanceOf(RoadNetworkUnavailable.class);
    }

    @Test
    void GivenAnUnknownRoute_WhenTheShapeIsRead_ThenNotFound() {
        assertNotFound(dispatcher);
    }

    // --- who sees it (BR-02, BR-41)

    @Test
    void GivenADriverOnlyAndAnUnpublishedPlansRoute_WhenTheShapeIsRead_ThenNotFound() {
        addPlanToViews(READY, O1);

        assertNotFound(driver);
    }

    static Stream<Plan.Status> notInForce() {
        return Stream.of(
                new Plan.Status.Draft(),
                new Plan.Status.Solving(new SolveBasis(JobId.of(PlanningFixtures.uuid(1_003)), WHEN)),
                new Plan.Status.Abandoned(),
                new Plan.Status.Cancelled(RevisionNo.FIRST, WHEN));
    }

    @ParameterizedTest
    @MethodSource("notInForce")
    void GivenADriversOwnRouteOfAPlanNotInForce_WhenTheShapeIsRead_ThenNotFound(Plan.Status status) {
        addPlanToViews(status, O1);

        assertNotFound(driver);
    }

    static Stream<Plan.Status> inForce() {
        return Stream.of(PUBLISHED, new Plan.Status.Completed(RevisionNo.FIRST));
    }

    @ParameterizedTest
    @MethodSource("inForce")
    void GivenADriversOwnRouteOfAPlanInForce_WhenTheShapeIsRead_ThenTheySeeTheLine(Plan.Status status) {
        addPlanToViews(status, O1);

        assertThat(queries().getShape(driver, ROUTE).shape().line()).isEqualTo(ROAD);
    }

    /** A published route keeps its driver after they lose the role (ADR-062), but they no longer see it. */
    @Test
    void GivenAnAccountWithNoRoleAndItsOwnPublishedRoute_WhenTheShapeIsRead_ThenNotFound() {
        addPlanToViews(PUBLISHED, O1);

        assertNotFound(new Actor(driver.account(), Set.of(), driver.callContext()));
    }

    @Test
    void GivenAnotherDriversPublishedRoute_WhenTheShapeIsRead_ThenNotFound() {
        addPlanToViews(PUBLISHED, O1);

        assertNotFound(TestActors.of("driver-2"));
    }

    // --- helpers

    private RouteQueries queries() {
        StopOrders unread = asked -> {
            throw new AssertionError("a line needs no stop's details");
        };
        return new RouteQueries(
                roads,
                new RouteQueriesChange(
                        views,
                        new FixedOrdersForDate(orders),
                        unread,
                        new FixedFleetFacts(register, DayToSolve.roster())));
    }

    private void addPlanToViews(Plan.Status status, OrderId... stops) {
        views.add(workspace(status, driver.account(), stops), WHEN);
    }

    private void assertNotFound(Actor actor) {
        assertThatThrownBy(() -> queries().getShape(actor, ROUTE)).isInstanceOfSatisfying(NotFound.class, missing -> {
            assertThat(missing.kind()).isEqualTo("Route");
            assertThat(missing.id()).isEqualTo(ROUTE.value());
        });
        assertThat(roads.asked).isEmpty();
    }

    /** The register with {@code V1} starting at the usual depot and ending at another. */
    private static RegisterFacts registerEndingAt(Optional<GeoPoint> endsAt) {
        VehicleFact usual = DayToSolve.vehicle(V1);
        VehicleFact oneWay = new VehicleFact(
                V1, usual.name(), usual.weightCapacity(), usual.volumeCapacity(), DEPOT, END_DEPOT, true);
        return new RegisterFacts(
                List.of(
                        new DepotFact(END_DEPOT, endsAt, Optional.empty()),
                        new DepotFact(DEPOT, Optional.of(DEPOT_AT), Optional.empty())),
                List.of(oneWay));
    }

    /** {@link RouteShapes} that answers one road line, and keeps the points it was asked for. */
    private static final class RecordedRouteShapes implements RouteShapes {

        private final List<List<GeoPoint>> asked = new ArrayList<>();
        private boolean down;

        @Override
        public RouteShape along(List<GeoPoint> waypoints) {
            if (down) {
                throw new RoadNetworkUnavailable("the test's road network is down");
            }
            asked.add(waypoints);
            return new RouteShape(ROAD);
        }
    }
}
