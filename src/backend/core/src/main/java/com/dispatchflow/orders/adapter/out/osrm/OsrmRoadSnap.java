package com.dispatchflow.orders.adapter.out.osrm;

import com.dispatchflow.orders.application.port.out.customer.RoadSnap;
import com.dispatchflow.orders.application.port.out.customer.RoadSnapUnavailable;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The road network's distance from a geocoded point to the nearest road, from OSRM's {@code nearest}
 * service: the first waypoint's {@code distance}, in metres (ADR-085, FR-63). OSRM runs on our own
 * host, so the point leaves for no outside service.
 *
 * <p>What comes back:
 *
 * <ul>
 *   <li>a 200 whose {@code code} is {@code Ok}: the first waypoint's distance;
 *   <li>OSRM's {@code NoSegment}, no road segment near the point at all: an infinite distance, so
 *       the customer is flagged far from a road rather than retried for 24 hours;
 *   <li>a timeout, no connection or a 5xx: {@link RoadSnapUnavailable}, logged at WARN, since OSRM
 *       may answer later and the outbox retries (FR-64);
 *   <li>any other status or code, or an answer it can't read: {@link RoadSnapUnavailable}, logged at
 *       ERROR, since someone must act.
 * </ul>
 *
 * <p>The point travels in the request's body, never in the URL, which proxies and traces record
 * (ADR-225). No failure and no log line carries the point, the HTTP client's message or the answer:
 * only the status, OSRM's code and a reason, with an exception's types and stack frames alone
 * ({@link ValueFreeException}) (NFR-19). It adds no retry: the outbox retries.
 */
@Component
final class OsrmRoadSnap implements RoadSnap {

    /** How long a connection to OSRM may take to open; OSRM runs beside the core. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

    /** How long a whole answer may take; a snap is one index lookup. */
    static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    /** The service's path below the base URL, for the car profile OSRM was prepared with. */
    static final String NEAREST = "/nearest/v1/driving";

    /** The most bytes of an answer read: one waypoint takes well under 1 KiB. */
    static final int MOST_BYTES = 16 * 1024;

    /** The reason a failure carries when no connection opened, it broke or timed out. */
    static final String UNREACHABLE = "unreachable";

    /** The reason a failure carries when the answer can't be read. */
    static final String UNREADABLE = "unreadable answer";

    /** OSRM's code for a successful answer. */
    private static final String OK = "Ok";

    /** OSRM's code for a point with no road segment near it. */
    private static final String NO_SEGMENT = "NoSegment";

    private static final String REASON = "reason";
    private static final String STATUS = "status";
    private static final String OSRM_CODE = "osrmCode";

    private static final Logger log = LoggerFactory.getLogger(OsrmRoadSnap.class);

    private final URI nearest;
    private final RestClient restClient;
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * Creates the adapter on the configured OSRM, with this class's timeouts.
     *
     * @param connection where OSRM answers
     */
    @Autowired
    OsrmRoadSnap(RoadSnapConnection connection) {
        this(connection.baseUrl(), CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    /**
     * Creates the adapter with the given timeouts, which a test shortens; the client is otherwise
     * the one the core runs, so it speaks HTTP/1.1, follows no redirect and asks for no compression.
     *
     * @param baseUrl OSRM's base URL
     * @param connectTimeout how long a connection may take to open
     * @param readTimeout how long a whole answer may take
     */
    OsrmRoadSnap(URI baseUrl, Duration connectTimeout, Duration readTimeout) {
        String base = baseUrl.toString();
        this.nearest = URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + NEAREST);
        this.restClient = RestClient.builder()
                .requestFactory(buildRequestFactory(connectTimeout, readTimeout))
                .build();
    }

    @Override
    public double metresToRoad(GeoPoint point) {
        Answer answer = send(point);
        if (answer.status() >= HttpStatus.INTERNAL_SERVER_ERROR.value()) {
            throw unavailable(log.atWarn(), "status " + answer.status(), answer.status(), null, null);
        }
        if (answer.body().length > MOST_BYTES) {
            throw unavailable(log.atError(), UNREADABLE, answer.status(), null, null);
        }
        JsonNode root = parse(answer);
        String code = root.path("code").isString() ? root.path("code").stringValue() : null;
        if (NO_SEGMENT.equals(code)) {
            return Double.POSITIVE_INFINITY;
        }
        if (answer.status() != HttpStatus.OK.value() || !OK.equals(code)) {
            String reason = code == null ? "status " + answer.status() : "osrm " + code;
            throw unavailable(log.atError(), reason, answer.status(), code, null);
        }
        JsonNode distance = root.path("waypoints").path(0).path("distance");
        if (!distance.isNumber() || !Double.isFinite(distance.doubleValue()) || distance.doubleValue() < 0) {
            throw unavailable(log.atError(), UNREADABLE, answer.status(), code, null);
        }
        return distance.doubleValue();
    }

    /** Sends the call, and reads the status and at most one byte past {@link #MOST_BYTES}. */
    private Answer send(GeoPoint point) {
        try {
            return restClient
                    .post()
                    .uri(nearest)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(mapper.writeValueAsBytes(Question.nearestTo(point)))
                    .exchange((request, response) -> new Answer(
                            response.getStatusCode().value(), response.getBody().readNBytes(MOST_BYTES + 1)));
        } catch (RestClientException failed) {
            throw unavailable(log.atWarn(), UNREACHABLE, null, null, failed);
        }
    }

    private JsonNode parse(Answer answer) {
        try {
            JsonNode root = mapper.readTree(answer.body());
            if (!root.isObject()) {
                throw unavailable(log.atError(), UNREADABLE, answer.status(), null, null);
            }
            return root;
        } catch (JacksonException broken) {
            // The parser's message quotes the body and its snapped point: log no message.
            throw unavailable(log.atError(), UNREADABLE, answer.status(), null, broken);
        }
    }

    /** Logs one value-free line, and makes the failure the outbox retries. */
    private static RoadSnapUnavailable unavailable(
            LoggingEventBuilder line,
            String reason,
            @Nullable Integer status,
            @Nullable String osrmCode,
            @Nullable Throwable thrown) {
        LoggingEventBuilder built = line.addKeyValue(REASON, reason);
        if (status != null) {
            built = built.addKeyValue(STATUS, status);
        }
        if (osrmCode != null) {
            built = built.addKeyValue(OSRM_CODE, osrmCode);
        }
        if (thrown != null) {
            built = built.setCause(ValueFreeException.of(thrown));
        }
        built.log("OSRM didn't snap the point");
        return new RoadSnapUnavailable(reason);
    }

    private static JdkClientHttpRequestFactory buildRequestFactory(Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                // The JDK's client asks to upgrade to HTTP/2 by default. One small answer gains nothing
                // from it, and against WireMock an answer over one 16 KiB frame sometimes stalled or broke.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(httpClient);
        requests.setReadTimeout(readTimeout);
        // A compressed answer of a few bytes could inflate far past MOST_BYTES, and closing the
        // response reads all of it.
        requests.enableCompression(false);
        return requests;
    }

    /**
     * What OSRM is asked, in its own names.
     *
     * @param coordinates each point asked about, its longitude first
     * @param number how many waypoints to answer for each point
     */
    private record Question(List<List<Double>> coordinates, int number) {

        static Question nearestTo(GeoPoint point) {
            return new Question(List.of(List.of(point.longitude(), point.latitude())), 1);
        }
    }

    /** A status and at most {@code MOST_BYTES + 1} bytes of the body. */
    private record Answer(int status, byte[] body) {}
}
