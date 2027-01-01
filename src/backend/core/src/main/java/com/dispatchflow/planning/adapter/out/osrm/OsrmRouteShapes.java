package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShape;
import com.dispatchflow.planning.application.port.out.plan.RouteShapes;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PersonalData;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Planning's {@link RouteShapes} over OSRM's {@code route} service (TS §6.4, FR-24): one call per
 * route, through its waypoints in order, whose line {@link PolylineDecoder} reads (TS §9).
 *
 * <p>Whatever keeps the line from coming is {@link RoadNetworkUnavailable}, as {@link OsrmClient}
 * says, naming no point (NFR-19). That includes OSRM's {@code NoRoute} and {@code NoSegment}, which
 * waiting doesn't clear, though the API's {@code getRouteShape} answers them like an OSRM that is
 * down, with a 503 and a time to ask again. Nothing is cached: each call asks OSRM, since no
 * document decides a cache for shapes.
 */
@Component
final class OsrmRouteShapes implements RouteShapes {

    /** The reason when the answer holds no line this can read. */
    static final String UNREADABLE = "OSRM's route can't be read";

    /**
     * The fewest waypoints a line can be asked for. For a route with fewer, {@code
     * RouteQueries.getShape} answers an empty line itself.
     */
    static final int FEWEST_WAYPOINTS = 2;

    /** The fewest points a map can draw as a line. OSRM repeats the point of two equal waypoints. */
    private static final int FEWEST_POINTS = 2;

    /**
     * The call to OSRM's {@code route} service. It asks for the whole line, at six decimal places,
     * with no turn-by-turn steps, and skips OSRM's list of waypoints, which would send back each
     * place and its street's name. The line may turn back at a stop, because the travel times'
     * table counts each leg that way: a line forbidden to turn back would run further than the
     * plan's own distance.
     */
    static final OsrmClient.Call<Answer> ROUTE = new OsrmClient.Call<>(
            "route",
            Map.of(
                    "overview",
                    "full",
                    "geometries",
                    "polyline6",
                    "steps",
                    false,
                    "skip_waypoints",
                    true,
                    "continue_straight",
                    false),
            Answer.class,
            UNREADABLE);

    private final OsrmClient osrm;

    /**
     * Creates the adapter.
     *
     * @param osrm the client of OSRM's services
     */
    OsrmRouteShapes(OsrmClient osrm) {
        this.osrm = osrm;
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalArgumentException when there are fewer than two waypoints, a caller's mistake
     * @throws IllegalStateException when the thread's interrupt cut the call short
     */
    @Override
    public RouteShape along(List<GeoPoint> waypoints) {
        if (waypoints.size() < FEWEST_WAYPOINTS) {
            throw new IllegalArgumentException(
                    "a route's line needs at least " + FEWEST_WAYPOINTS + " waypoints, but got " + waypoints.size());
        }
        String geometry = geometryOf(osrm.ask(ROUTE, waypoints));
        if (geometry == null) {
            throw OsrmClient.logUnreadableAnswer(ROUTE, UNREADABLE, null);
        }
        List<GeoPoint> line;
        try {
            line = PolylineDecoder.decode(geometry);
        } catch (IllegalArgumentException unreadable) {
            throw OsrmClient.logUnreadableAnswer(ROUTE, UNREADABLE, unreadable);
        }
        if (line.size() < FEWEST_POINTS) {
            throw OsrmClient.logUnreadableAnswer(ROUTE, UNREADABLE, null);
        }
        return new RouteShape(line);
    }

    /** The best route's line as OSRM wrote it, or none when the answer holds no such route. */
    private static @Nullable String geometryOf(Answer answer) {
        if (answer.routes() == null || answer.routes().isEmpty()) {
            return null;
        }
        Route best = answer.routes().getFirst();
        return best == null ? null : best.geometry();
    }

    /**
     * OSRM's answer to a {@code route} call.
     *
     * @param code {@code Ok}, or why there is no route, such as {@code NoRoute}
     * @param routes the routes it found, the best first; absent from a refusal
     */
    record Answer(@Nullable String code, @Nullable List<@Nullable Route> routes) implements OsrmClient.Answer {}

    /**
     * One route of the answer. Its line passes through customers' places, so it prints redacted.
     *
     * @param geometry its line, as {@code polyline6}
     */
    record Route(@Nullable String geometry) implements PersonalData {

        /**
         * A form that hides the line.
         *
         * @return {@code Route[redacted]}
         */
        @Override
        public String toString() {
            return "Route[redacted]";
        }
    }
}
