package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.TravelRows;
import com.dispatchflow.planning.application.port.out.TravelTimes;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Planning's {@link TravelTimes} over OSRM's {@code table} service (TS §6.4, ADR-052): one call
 * answers every pair of a solve's locations, and {@link OsrmTable} maps the answer. The travel
 * times are base durations: the optimizer applies the factors and the buffer (FR-321, FR-322).
 *
 * <p>Whatever keeps the matrix from coming is {@link RoadNetworkUnavailable}, as {@link OsrmClient}
 * says, naming no point (NFR-19). It is never retried here: the solve fails, and the dispatcher asks
 * again.
 */
@Component
final class OsrmTravelTimes implements TravelTimes {

    /**
     * The call to OSRM's {@code table} service. It asks for both tables, seconds and metres, and
     * skips OSRM's list of waypoints, which would send back each place and its street's name.
     */
    static final OsrmClient.Call<Answer> TABLE = new OsrmClient.Call<>(
            "table",
            Map.of("annotations", List.of("duration", "distance"), "skip_waypoints", true),
            Answer.class,
            OsrmTable.UNREADABLE);

    private final OsrmClient osrm;

    /**
     * Creates the adapter.
     *
     * @param osrm the client of OSRM's services
     */
    OsrmTravelTimes(OsrmClient osrm) {
        this.osrm = osrm;
    }

    /**
     * {@inheritDoc}
     *
     * <p>No point and one point need no call: their matrix is empty, or one zero.
     *
     * @throws IllegalStateException when the thread's interrupt cut the call short
     */
    @Override
    public TravelMatrix between(List<GeoPoint> points) {
        if (points.size() <= 1) {
            List<Integer> zeros = points.stream().map(point -> 0).toList();
            return new TravelMatrix(points, zeros, zeros);
        }
        Answer answer = osrm.ask(TABLE, points);
        try {
            return new OsrmTable(answer.durations(), answer.distances()).toMatrix(points);
        } catch (RoadNetworkUnavailable unreadable) {
            throw OsrmClient.logUnreadableAnswer(TABLE, OsrmTable.UNREADABLE, unreadable);
        }
    }

    /**
     * To Be Implemented.
     *
     * @param sources the points the rows start from
     * @param targets the points the rows reach
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public TravelRows from(List<GeoPoint> sources, List<GeoPoint> targets) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * OSRM's answer to a {@code table} call.
     *
     * @param code {@code Ok}, or why there is no table
     * @param durations the seconds between each pair; absent from a refusal
     * @param distances the metres between each pair; absent from a refusal
     */
    record Answer(
            @Nullable String code,
            @Nullable List<@Nullable List<@Nullable Double>> durations,
            @Nullable List<@Nullable List<@Nullable Double>> distances)
            implements OsrmClient.Answer {}
}
