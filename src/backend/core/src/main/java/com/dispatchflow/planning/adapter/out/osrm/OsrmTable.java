package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The two tables of OSRM's {@code table} answer, one row per source and one value per target, in the
 * order the points were sent. A null value is a pair of points that no road joins. OSRM's shape
 * goes no further than this adapter: {@link #toMatrix} checks it and maps it to a {@link
 * TravelMatrix} (TS §2.1).
 *
 * @param durations the seconds between each pair, with fractions; null when the answer has none
 * @param distances the metres between each pair, with fractions; null when the answer has none
 */
record OsrmTable(
        @Nullable List<@Nullable List<@Nullable Double>> durations,
        @Nullable List<@Nullable List<@Nullable Double>> distances) {

    /**
     * The reason when OSRM's tables are refused, for their shape or for a value in them. It names
     * no value and no point (NFR-19).
     */
    static final String UNREADABLE = "OSRM's table can't be read";

    /**
     * Maps the tables to the port's matrix, row-major in the order of the points, with a zero
     * diagonal. A pair with no route in either table holds {@link TravelMatrix#NO_ROUTE} in both
     * lists (FR-66).
     *
     * <p>Every fraction is rounded up, so no leg is planned shorter than OSRM says.
     *
     * @param points the points the tables were asked for, in the order sent
     * @return the matrix over the points
     * @throws RoadNetworkUnavailable when a table is missing or isn't square over the points, or
     *     when a value is negative, not a number or past an {@code int}. The values of a point to
     *     itself, and of a pair with no route, aren't checked
     */
    TravelMatrix toMatrix(List<GeoPoint> points) {
        int size = points.size();
        List<Integer> seconds = new ArrayList<>(size * size);
        List<Integer> metres = new ArrayList<>(size * size);
        for (int from = 0; from < size; from++) {
            List<@Nullable Double> durationRow = requireRow(durations, from, size);
            List<@Nullable Double> distanceRow = requireRow(distances, from, size);
            for (int to = 0; to < size; to++) {
                Double duration = durationRow.get(to);
                Double distance = distanceRow.get(to);
                if (from == to) {
                    seconds.add(0);
                    metres.add(0);
                } else if (duration == null || distance == null) {
                    seconds.add(TravelMatrix.NO_ROUTE);
                    metres.add(TravelMatrix.NO_ROUTE);
                } else {
                    seconds.add(roundedUp(duration));
                    metres.add(roundedUp(distance));
                }
            }
        }
        return new TravelMatrix(points, seconds, metres);
    }

    private static List<@Nullable Double> requireRow(
            @Nullable List<@Nullable List<@Nullable Double>> table, int from, int size) {
        if (table == null || table.size() != size) {
            throw new RoadNetworkUnavailable(UNREADABLE);
        }
        List<@Nullable Double> row = table.get(from);
        if (row == null || row.size() != size) {
            throw new RoadNetworkUnavailable(UNREADABLE);
        }
        return row;
    }

    private static int roundedUp(double value) {
        double whole = Math.ceil(value);
        // Every comparison with NaN is false, so the negated range check refuses NaN too.
        if (!(value >= 0 && whole <= Integer.MAX_VALUE)) {
            throw new RoadNetworkUnavailable(UNREADABLE);
        }
        return (int) whole;
    }
}
