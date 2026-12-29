package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.shared.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Travel times for the tests and {@code just core-run}, from the straight line between two points at
 * a fixed speed, so a solve there gets a matrix without OSRM (#197's decision of 23 November). It
 * lives in test code only: main code's {@code OsrmTravelTimes} asks the road network, and this
 * one takes its place wherever {@link TravelTimesTestConfiguration} is imported.
 * Its times are made up, so no test of a route's real duration reads them. It keeps each list of
 * points it was asked for, so a test can count its calls without a context of its own.
 */
public final class StraightLineTravelTimes implements TravelTimes {

    /** The Earth's mean radius, in metres. */
    static final double EARTH_RADIUS_METRES = 6_371_000;

    /** The made-up speed between any two points: 30 km/h, a city's pace, in metres per second. */
    static final double METRES_PER_SECOND = 30_000.0 / 3_600;

    private final List<List<GeoPoint>> asked = new CopyOnWriteArrayList<>();

    /**
     * Each list of points {@link #between} was asked for, by every test that shares the context.
     *
     * @return the lists, in the order asked
     */
    public List<List<GeoPoint>> asked() {
        return List.copyOf(asked);
    }

    @Override
    public TravelMatrix between(List<GeoPoint> points) {
        asked.add(List.copyOf(points));
        List<Integer> seconds = new ArrayList<>();
        List<Integer> metres = new ArrayList<>();
        for (GeoPoint from : points) {
            for (GeoPoint to : points) {
                long distance = Math.round(metresBetween(from, to));
                metres.add(Math.toIntExact(distance));
                seconds.add(Math.toIntExact(Math.round(distance / METRES_PER_SECOND)));
            }
        }
        return new TravelMatrix(points, seconds, metres);
    }

    /**
     * Not needed until a re-optimization runs.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public TravelRows from(List<GeoPoint> sources, List<GeoPoint> targets) {
        throw new UnsupportedOperationException("no test runs a re-optimization's position rows yet");
    }

    /** The great-circle distance between two points, by the haversine formula. */
    static double metresBetween(GeoPoint from, GeoPoint to) {
        double latitudeFrom = Math.toRadians(from.latitude());
        double latitudeTo = Math.toRadians(to.latitude());
        double latitudeStep = latitudeTo - latitudeFrom;
        double longitudeStep = Math.toRadians(to.longitude() - from.longitude());
        double haversine = Math.pow(Math.sin(latitudeStep / 2), 2)
                + Math.cos(latitudeFrom) * Math.cos(latitudeTo) * Math.pow(Math.sin(longitudeStep / 2), 2);
        return 2 * EARTH_RADIUS_METRES * Math.asin(Math.sqrt(haversine));
    }
}
