package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the encoded polyline OSRM writes for {@code geometries=polyline6} into points (TS §9). The
 * format is Google's, at six decimal places: each point is its latitude then its longitude, each the
 * difference from the point before, as a signed value in five-bit chunks of printable characters.
 */
final class PolylineDecoder {

    /** Why a text is refused: the text itself holds customers' places, so it is never repeated. */
    static final String UNREADABLE = "the polyline can't be read";

    /**
     * Six decimal places. Divided by, not multiplied by its inverse: the quotient is the double
     * nearest the written degrees, so 40,700,000 units are 40.7 and not 40.699999999999996.
     */
    private static final double UNITS_PER_DEGREE = 1e6;

    /** Each character is a chunk plus this, so that it prints. */
    private static final int OFFSET = 63;

    /**
     * The highest character a chunk makes: 63 plus the largest chunk, which is five bits of a value
     * and one bit that says another chunk follows.
     */
    private static final int HIGHEST = OFFSET + 0x3f;

    private static final int CHUNK_BITS = 5;
    private static final int CHUNK_MASK = 0x1f;
    private static final int MORE_FOLLOWS = 0x20;

    /**
     * Six chunks hold 30 bits, enough for the difference between any two coordinates at six decimal
     * places, sign included. A longer value is no polyline, and would overflow the shift.
     */
    private static final int MOST_CHUNKS = 6;

    private PolylineDecoder() {}

    /**
     * Decodes the text.
     *
     * @param polyline OSRM's encoded line
     * @return its points, in order; none for an empty text
     * @throws IllegalArgumentException with {@link #UNREADABLE} when the text is cut short, holds a
     *     character outside the format's, a value too long, or a point outside the coordinates' range
     */
    static List<GeoPoint> decode(String polyline) {
        List<GeoPoint> points = new ArrayList<>();
        int[] at = {0};
        long latitude = 0;
        long longitude = 0;
        while (at[0] < polyline.length()) {
            latitude += nextValue(polyline, at);
            if (at[0] >= polyline.length()) {
                throw new IllegalArgumentException(UNREADABLE);
            }
            longitude += nextValue(polyline, at);
            try {
                points.add(GeoPoint.of(latitude / UNITS_PER_DEGREE, longitude / UNITS_PER_DEGREE));
            } catch (RuleViolation outOfRange) {
                // The violation names the coordinates, which the text holds.
                throw new IllegalArgumentException(UNREADABLE);
            }
        }
        return points;
    }

    /** The signed value that starts at {@code at[0]}, which it moves past the value. */
    private static long nextValue(String polyline, int[] at) {
        long value = 0;
        for (int chunk = 0; chunk < MOST_CHUNKS; chunk++) {
            if (at[0] >= polyline.length()) {
                throw new IllegalArgumentException(UNREADABLE);
            }
            int character = polyline.charAt(at[0]++);
            if (character < OFFSET || character > HIGHEST) {
                throw new IllegalArgumentException(UNREADABLE);
            }
            int bits = character - OFFSET;
            value |= (long) (bits & CHUNK_MASK) << (chunk * CHUNK_BITS);
            if ((bits & MORE_FOLLOWS) == 0) {
                // The lowest bit is the sign: a negative value is stored inverted.
                return (value & 1) == 0 ? value >> 1 : ~(value >> 1);
            }
        }
        throw new IllegalArgumentException(UNREADABLE);
    }
}
