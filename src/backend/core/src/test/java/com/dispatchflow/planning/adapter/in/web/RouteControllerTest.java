package com.dispatchflow.planning.adapter.in.web;

import static com.dispatchflow.planning.application.service.ReadPlans.ROUTE;
import static com.dispatchflow.planning.application.service.ReadPlans.workspace;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.planning.application.port.out.InMemoryPlanningViews;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShape;
import com.dispatchflow.planning.application.port.out.plan.RouteShapes;
import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.application.service.plan.route.RouteQueries;
import com.dispatchflow.planning.application.service.plan.route.RouteQueriesChange;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.shared.GeoPoint;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Reading a route's line over HTTP (FR-24), with the real controller, use case and error handler over
 * fakes of the road network, the fleet and the date's orders. It starts no Spring context, because
 * replacing Fleet's and Customers &amp; Orders' unbuilt services there would start a second one, with a
 * second database, for this class alone; {@code PlanReadsIT} covers the wiring.
 */
class RouteControllerTest {

    private static final GeoPoint ON_THE_ROAD = GeoPoint.of(31.2555, 34.7955);
    private static final String DOWN = "the test's road network is down";

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(PlanningErrorHandler.class);

    private final InMemoryPlanningViews views = new InMemoryPlanningViews();
    private final Actor dispatcher = TestActors.dispatcher();

    @BeforeEach
    void storeARouteWithOneStop() {
        views.add(workspace(new Plan.Status.Ready(), TestActors.driver().account(), O1), Instant.EPOCH);
    }

    @Test
    void GivenARouteAndAFakeRouteShapes_WhenGetRouteShape_ThenItsIndexAndLineComeBack() {
        MvcTestResult answer = getRouteShape(
                waypoints -> new RouteShape(List.of(waypoints.getFirst(), ON_THE_ROAD, waypoints.getLast())));

        assertThat(answer).hasStatusOk();
        assertThat(answer).bodyJson().isStrictlyEqualTo("""
                        {
                          "routeId": "%s",
                          "index": 3,
                          "line": [
                            {"latitude": 31.252, "longitude": 34.7915},
                            {"latitude": 31.2555, "longitude": 34.7955},
                            {"latitude": 31.252, "longitude": 34.7915}
                          ]
                        }
                        """.formatted(ROUTE.value()));
    }

    @Test
    void GivenTheRoadNetworkIsDown_WhenGetRouteShape_Then503WithRetryAfterAndEmptyParams() {
        MvcTestResult answer = getRouteShape(waypoints -> {
            throw new RoadNetworkUnavailable(DOWN);
        });

        assertThat(answer).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(answer).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(answer).headers().hasValue(HttpHeaders.RETRY_AFTER, "30");
        assertThat(answer).bodyJson().extractingPath("$.code").isEqualTo("ROAD_NETWORK_UNAVAILABLE");
        assertThat(answer).bodyJson().extractingPath("$.params").asMap().isEmpty();
        assertThat(answer).bodyText().doesNotContain(DOWN);
        assertThat(logs.events()).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(CapturedLogs.keyValues(event))
                    .containsEntry("code", "ROAD_NETWORK_UNAVAILABLE")
                    .containsEntry("reason", DOWN);
        });
    }

    private MvcTestResult getRouteShape(RouteShapes roads) {
        RouteQueries queries = new RouteQueries(
                roads,
                new RouteQueriesChange(
                        views,
                        new FixedOrdersForDate(DayToSolve.orders()),
                        orders -> List.of(),
                        new FixedFleetFacts(DayToSolve.register(), DayToSolve.roster())));
        MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders.standaloneSetup(new RouteController(queries))
                .setControllerAdvice(new PlanningErrorHandler())
                .build());
        return CurrentActor.callWith(
                dispatcher,
                () -> mvc.get().uri("/routes/" + ROUTE.value() + "/shape").exchange());
    }
}
