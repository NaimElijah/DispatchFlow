package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.shared.GeoPoint;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link TravelTimes} that answers a fixed made-up matrix and keeps each list of points it was asked
 * for, in order, for a test to read. It can be told the road network is down.
 */
public final class RecordedTravelTimes implements TravelTimes {

    /** The base seconds between two neighbouring points of a list; further apart costs more. */
    public static final int SECONDS_PER_STEP = 60;

    /** The road metres between two neighbouring points of a list. */
    public static final int METRES_PER_STEP = 1_000;

    private final List<List<GeoPoint>> asked = new ArrayList<>();
    private boolean down;
    private Runnable meanwhile = () -> {};

    /**
     * The matrix this fake answers for a list of points: 0 on the diagonal, and otherwise {@link
     * #SECONDS_PER_STEP} and {@link #METRES_PER_STEP} times how far apart the two are in the list.
     *
     * @param points the points, in order
     * @return the matrix over them
     */
    public static TravelMatrix matrixOver(List<GeoPoint> points) {
        List<Integer> seconds = new ArrayList<>();
        List<Integer> metres = new ArrayList<>();
        for (int from = 0; from < points.size(); from++) {
            for (int to = 0; to < points.size(); to++) {
                int steps = Math.abs(from - to);
                seconds.add(steps * SECONDS_PER_STEP);
                metres.add(steps * METRES_PER_STEP);
            }
        }
        return new TravelMatrix(points, seconds, metres);
    }

    /**
     * Runs an action during every later call, while its matrix is built, as another transaction
     * might commit meanwhile.
     *
     * @param action what happens meanwhile
     */
    public void runDuringEachCall(Runnable action) {
        this.meanwhile = action;
    }

    /** From now on, every call fails as the road network being unreachable. */
    public void goDown() {
        down = true;
    }

    /**
     * Each list of points {@link #between} was asked for.
     *
     * @return the lists, in the order asked
     */
    public List<List<GeoPoint>> asked() {
        return List.copyOf(asked);
    }

    @Override
    public TravelMatrix between(List<GeoPoint> points) {
        asked.add(List.copyOf(points));
        meanwhile.run();
        if (down) {
            throw new RoadNetworkUnavailable("the test's road network is down");
        }
        return matrixOver(points);
    }

    /**
     * Not needed by any daily solve.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public TravelRows from(List<GeoPoint> sources, List<GeoPoint> targets) {
        throw new UnsupportedOperationException("no test asks for a re-optimization's position rows yet");
    }
}
