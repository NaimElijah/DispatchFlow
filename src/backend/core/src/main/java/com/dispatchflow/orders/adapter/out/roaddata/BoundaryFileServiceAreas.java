package com.dispatchflow.orders.adapter.out.roaddata;

import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.orders.domain.ServiceArea;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.MultiPolygon;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.Polygonal;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The service area read once, at startup, from a GeoJSON file of its boundary (FR-320, ADR-130
 * decision 4). In the Alpha the road data is clipped to Be'er Sheva, so the area is that clip's
 * boundary, the committed file {@code infra/osrm/beer-sheva.geojson}: FR-320's "the whole extract
 * until a company is known".
 *
 * <p>The file is named by {@value #VARIABLE}, which the Compose {@code core} service always sets.
 * Unset or blank, it is {@link #DEFAULT_BOUNDARY}, the committed file as reached from {@code
 * src/backend/core}, the folder {@code just core-run} and the Maven tests run in, so neither needs
 * the variable. The file holds a {@code Polygon} or a {@code MultiPolygon}, bare or as a {@code
 * Feature}'s geometry, in WGS 84 longitude and latitude, as GeoJSON orders them.
 *
 * <p>A file that is missing, unreadable, not JSON, of another geometry, or not a valid polygon with
 * an area in degrees fails the start, naming {@value #VARIABLE} and the path. No other area is used
 * in its place, which would hold every hand-placed location to a wrong boundary (fail fast).
 */
@Component
class BoundaryFileServiceAreas implements ServiceAreas {

    /** The property that names the boundary's file. */
    static final String PROPERTY = "dispatchflow.service-area.boundary";

    /** The environment variable Spring Boot binds to {@value #PROPERTY}, as the Compose core sets it. */
    static final String VARIABLE = "DISPATCHFLOW_SERVICEAREA_BOUNDARY";

    /** The committed boundary, from {@code src/backend/core}, three folders below the repository's root. */
    static final Path DEFAULT_BOUNDARY = Path.of("..", "..", "..", "infra", "osrm", "beer-sheva.geojson");

    private static final String FEATURE = "Feature";
    private static final String POLYGON = "Polygon";
    private static final String MULTI_POLYGON = "MultiPolygon";

    /** A GeoJSON position is longitude then latitude, and may add an altitude, which is ignored. */
    private static final int POSITION_AXES = 2;

    /** WGS 84's bounds, in degrees: a position beyond them is in some other unit. */
    private static final double MAX_LONGITUDE = 180;

    private static final double MAX_LATITUDE = 90;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GeometryFactory geometries = new GeometryFactory();
    private final ServiceArea area;

    /**
     * Reads the boundary.
     *
     * @param environment where {@value #PROPERTY} is set, or not
     * @throws IllegalStateException naming {@value #VARIABLE}, when its value is no path, or, with the
     *     file's path, when the file is missing, unreadable, not JSON, holds no polygon or
     *     multipolygon, or holds one that is empty, invalid or not in degrees
     */
    BoundaryFileServiceAreas(Environment environment) {
        this.area = read(boundaryFileOrDefault(environment.getProperty(PROPERTY)));
    }

    private static Path boundaryFileOrDefault(@Nullable String named) {
        if (named == null || named.isBlank()) {
            return DEFAULT_BOUNDARY;
        }
        try {
            return Path.of(named.strip());
        } catch (InvalidPathException notAPath) {
            // Such as a value in quotes on Windows: name the variable, which the bare exception doesn't.
            throw new IllegalStateException(
                    "The service area's boundary, which " + VARIABLE + " names, is no path this system accepts",
                    notAPath);
        }
    }

    @Override
    public ServiceArea getCurrent() {
        return area;
    }

    private ServiceArea read(Path file) {
        if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
            throw refused(file, "is no readable file");
        }
        JsonNode root;
        try {
            // From bytes, Jackson skips a UTF-8 byte order mark, which some Windows editors write.
            root = JSON.readTree(Files.readAllBytes(file));
        } catch (IOException unread) {
            throw new IllegalStateException(refusalMessage(file, "can't be read"), unread);
        } catch (JacksonException broken) {
            // The parser's message quotes the file's text, and a wrongly named file may hold a secret, so
            // only where it broke goes into the startup log, and not the parser's exception.
            throw refused(
                    file,
                    "isn't JSON, from line " + broken.getLocation().getLineNr() + ", column "
                            + broken.getLocation().getColumnNr());
        }
        JsonNode geometry = FEATURE.equals(typeOf(root)) ? root.path("geometry") : root;
        String type = typeOf(geometry);
        JsonNode coordinates = geometry.path("coordinates");
        return switch (type) {
            case POLYGON -> ServiceArea.of(requireValid(file, parsePolygon(file, coordinates)));
            case MULTI_POLYGON -> ServiceArea.of(requireValid(file, parseMultiPolygon(file, coordinates)));
            default ->
                throw refused(
                        file,
                        "holds a " + (type.isEmpty() ? "value with no type" : type) + ", not a " + POLYGON + " or a "
                                + MULTI_POLYGON);
        };
    }

    private MultiPolygon parseMultiPolygon(Path file, JsonNode polygons) {
        List<Polygon> parts = new ArrayList<>();
        for (JsonNode rings : requireArrayElements(file, polygons)) {
            parts.add(parsePolygon(file, rings));
        }
        return geometries.createMultiPolygon(parts.toArray(Polygon[]::new));
    }

    /** The first ring is the shell, and any after it are holes, as GeoJSON orders them. */
    private Polygon parsePolygon(Path file, JsonNode rings) {
        List<JsonNode> listed = requireArrayElements(file, rings);
        if (listed.isEmpty()) {
            throw refused(file, "holds a polygon with no ring");
        }
        LinearRing shell = parseRing(file, listed.getFirst());
        LinearRing[] holes =
                listed.stream().skip(1).map(hole -> parseRing(file, hole)).toArray(LinearRing[]::new);
        return geometries.createPolygon(shell, holes);
    }

    private LinearRing parseRing(Path file, JsonNode positions) {
        Coordinate[] coordinates = requireArrayElements(file, positions).stream()
                .map(position -> parseCoordinate(file, position))
                .toArray(Coordinate[]::new);
        try {
            return geometries.createLinearRing(coordinates);
        } catch (IllegalArgumentException notARing) {
            // JTS refuses a ring that isn't closed or has one or two positions. It accepts one of
            // none, whose polygon is empty, and one of three, whose polygon isn't valid:
            // requireValid refuses both.
            throw new IllegalStateException(refusalMessage(file, "holds a ring JTS refuses"), notARing);
        }
    }

    private Coordinate parseCoordinate(Path file, JsonNode position) {
        List<JsonNode> axes = requireArrayElements(file, position);
        if (axes.size() < POSITION_AXES
                || !axes.get(0).isNumber()
                || !axes.get(1).isNumber()) {
            throw refused(file, "holds a position that isn't a longitude and a latitude");
        }
        return new Coordinate(axes.get(0).doubleValue(), axes.get(1).doubleValue());
    }

    private static List<JsonNode> requireArrayElements(Path file, JsonNode node) {
        if (!node.isArray()) {
            throw refused(file, "holds coordinates that aren't nested arrays as GeoJSON nests them");
        }
        return List.copyOf(node.values());
    }

    /**
     * Returns the boundary, or refuses one that is empty, invalid or not in WGS 84 degrees. An
     * empty one, or one in another grid's metres, would leave every point outside and every
     * hand-placed location refused, with nothing saying why. A self-crossing ring would make {@code
     * covers} answer for an area nobody drew.
     */
    private static <G extends Geometry & Polygonal> G requireValid(Path file, G boundary) {
        if (boundary.isEmpty()) {
            throw refused(file, "holds a polygon with no area");
        }
        if (!boundary.isValid()) {
            throw refused(file, "holds a polygon that isn't valid, such as a ring that crosses itself");
        }
        Envelope extent = boundary.getEnvelopeInternal();
        if (extent.getMinX() < -MAX_LONGITUDE
                || extent.getMaxX() > MAX_LONGITUDE
                || extent.getMinY() < -MAX_LATITUDE
                || extent.getMaxY() > MAX_LATITUDE) {
            throw refused(file, "holds positions that aren't WGS 84 degrees, such as another grid's metres");
        }
        return boundary;
    }

    private static String typeOf(JsonNode node) {
        return node.path("type").stringValue("");
    }

    private static IllegalStateException refused(Path file, String reason) {
        return new IllegalStateException(refusalMessage(file, reason));
    }

    private static String refusalMessage(Path file, String reason) {
        return "The service area's boundary " + file + " ("
                + file.toAbsolutePath().normalize() + "), which " + VARIABLE + " names or, unset, defaults to, "
                + reason;
    }
}
