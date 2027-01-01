package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.planning.application.port.out.plan.RouteShapeView;
import com.dispatchflow.planning.application.service.plan.route.RouteQueries;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.adapter.in.web.api.PlanningRoutesApi;
import com.dispatchflow.shared.adapter.in.web.model.GeoPointDto;
import com.dispatchflow.shared.adapter.in.web.model.RouteShapeDto;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves a route's line along the roads, for the map (FR-24, FR-148). It maps the contract's types to
 * the use case's and back, and decides nothing. {@link PlanningErrorHandler} answers for a road
 * network that can't be reached. The client headers go unused here, as in {@link PlanController}.
 */
@RestController
class RouteController implements PlanningRoutesApi {

    private final RouteQueries routeQueries;

    RouteController(RouteQueries routeQueries) {
        this.routeQueries = routeQueries;
    }

    @Override
    public ResponseEntity<RouteShapeDto> getRouteShape(
            UUID routeId, @Nullable String xApp, @Nullable String xAppVersion) {
        RouteShapeView route = routeQueries.getShape(CurrentActor.get(), RouteId.of(routeId));
        return ResponseEntity.ok(new RouteShapeDto(
                route.route().value(),
                route.index().value(),
                route.shape().line().stream()
                        .map(point -> new GeoPointDto(point.latitude(), point.longitude()))
                        .toList()));
    }
}
