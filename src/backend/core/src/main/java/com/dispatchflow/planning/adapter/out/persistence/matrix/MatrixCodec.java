package com.dispatchflow.planning.adapter.out.persistence.matrix;

import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/**
 * How a stored matrix's columns are written and read (ADR-231): the seconds and the metres each as
 * little-endian {@code int32}, row-major, through the JDK's Deflate at its default level; the
 * list's SHA-256 over each point's latitude and then longitude as the 8 bytes of its IEEE 754
 * double; and the list as a JSON array of {@code [latitude, longitude]} pairs. A stored value that
 * can't be read back is {@link StoredStateInvalid}, whose detail never quotes it, since the list is
 * personal data.
 */
final class MatrixCodec {

    private static final String DIGEST = "SHA-256";

    private static final int CHUNK = 8_192;

    private static final String NOT_WELL_FORMED = "a stored matrix's locations are not well formed";

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private MatrixCodec() {}

    /**
     * The SHA-256 of a list of locations, which tells two lists apart unless they hold the same points
     * in the same order.
     *
     * @param locations the list
     * @return its 32-byte hash
     */
    static byte[] hash(List<GeoPoint> locations) {
        ByteBuffer points = ByteBuffer.allocate(locations.size() * 2 * Double.BYTES);
        for (GeoPoint point : locations) {
            points.putDouble(point.latitude()).putDouble(point.longitude());
        }
        try {
            return MessageDigest.getInstance(DIGEST).digest(points.array());
        } catch (NoSuchAlgorithmException missing) {
            // Every JDK must provide SHA-256 (MessageDigest's contract), so this is a broken runtime.
            throw new IllegalStateException("The JDK provides no " + DIGEST, missing);
        }
    }

    /**
     * Deflates one of a matrix's two lists, its seconds or its metres.
     *
     * @param values its values, row-major
     * @return the deflated little-endian {@code int32} values
     */
    static byte[] deflate(List<Integer> values) {
        ByteBuffer raw = ByteBuffer.allocate(values.size() * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        values.forEach(raw::putInt);
        Deflater deflater = new Deflater();
        try {
            deflater.setInput(raw.array());
            deflater.finish();
            ByteArrayOutputStream deflated = new ByteArrayOutputStream();
            byte[] chunk = new byte[CHUNK];
            while (!deflater.finished()) {
                deflated.write(chunk, 0, deflater.deflate(chunk));
            }
            return deflated.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /**
     * Inflates one of a matrix's two lists, its seconds or its metres, of a known size.
     *
     * @param stored the deflated values
     * @param count how many values it must hold: the square of the number of locations
     * @return the values, row-major
     * @throws StoredStateInvalid when it isn't Deflate, or holds another number of values
     */
    static List<Integer> inflate(byte[] stored, int count) {
        byte[] raw = new byte[count * Integer.BYTES];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(stored);
            int read = inflater.inflate(raw);
            if (read != raw.length || !inflater.finished()) {
                throw new StoredStateInvalid(TravelMatrix.class, "a stored matrix holds another number of values");
            }
        } catch (DataFormatException damaged) {
            throw new StoredStateInvalid(TravelMatrix.class, "a stored matrix is not Deflate", damaged);
        } finally {
            inflater.end();
        }
        ByteBuffer values = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        List<Integer> read = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            read.add(values.getInt());
        }
        return read;
    }

    /**
     * Writes a list of locations as JSON text.
     *
     * @param locations the list
     * @return a JSON array of {@code [latitude, longitude]} pairs
     */
    static String toLocationsJson(List<GeoPoint> locations) {
        ArrayNode pairs = JSON.createArrayNode();
        locations.forEach(point -> pairs.addArray().add(point.latitude()).add(point.longitude()));
        return JSON.writeValueAsString(pairs);
    }

    /**
     * Reads a list of locations from its JSON text.
     *
     * @param stored a JSON array of {@code [latitude, longitude]} pairs
     * @return the list
     * @throws StoredStateInvalid when the text is no such array, or a point is out of range
     */
    static List<GeoPoint> parseLocations(String stored) {
        JsonNode pairs = parse(stored);
        if (!pairs.isArray()) {
            throw new StoredStateInvalid(TravelMatrix.class, NOT_WELL_FORMED);
        }
        List<GeoPoint> locations = new ArrayList<>(pairs.size());
        for (JsonNode pair : pairs) {
            if (!pair.isArray()
                    || pair.size() != 2
                    || !pair.get(0).isNumber()
                    || !pair.get(1).isNumber()) {
                throw new StoredStateInvalid(TravelMatrix.class, NOT_WELL_FORMED);
            }
            double latitude = parseDegrees(pair.get(0));
            double longitude = parseDegrees(pair.get(1));
            locations.add(
                    StoredStateInvalid.restoreOrThrow(TravelMatrix.class, () -> GeoPoint.of(latitude, longitude)));
        }
        return locations;
    }

    private static double parseDegrees(JsonNode number) {
        try {
            return number.doubleValue();
        } catch (JacksonException beyondADouble) {
            // Its message quotes the stored number too.
            throw new StoredStateInvalid(TravelMatrix.class, NOT_WELL_FORMED);
        }
    }

    private static JsonNode parse(String stored) {
        try {
            return JSON.readTree(stored);
        } catch (JacksonException malformed) {
            // Jackson's message quotes the stored text, which a log must not carry, so it is dropped.
            throw new StoredStateInvalid(TravelMatrix.class, NOT_WELL_FORMED);
        }
    }
}
