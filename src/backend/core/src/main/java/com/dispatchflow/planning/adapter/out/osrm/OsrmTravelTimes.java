package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.TravelRows;
import com.dispatchflow.planning.application.port.out.TravelTimes;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Planning's {@link TravelTimes} over OSRM's {@code table} service (TS §6.4, ADR-052): one call for
 * every pair of a solve's locations, which {@link OsrmTable} maps. They are base durations: the
 * optimizer applies the factors and the buffer (FR-321, FR-322).
 *
 * <p>Whatever keeps the matrix from coming is {@link RoadNetworkUnavailable}: no connection, no whole
 * answer within the timeout, a status other than 200, a code other than {@code Ok}, an answer longer
 * than {@link #MOST_BYTES}, or tables it can't read. It is never retried here: the solve fails, and
 * the dispatcher asks again.
 *
 * <p>The URL holds customers' places, and the HTTP client's exceptions quote it. So neither the
 * exception nor the one WARN line each failure logs carries it: they hold a reason, OSRM's status and
 * code, and the failure's types and stack frames alone (NFR-19).
 *
 * <p>A call its thread's interrupt cuts short, the core shutting down mid-solve, says nothing of the
 * road network: it leaves as an {@link IllegalStateException}, with the thread still interrupted, and
 * the worker fails the job as <em>interrupted</em> (FR-65, BR-74).
 */
@Component
final class OsrmTravelTimes implements TravelTimes {

    /** The reason when no connection to OSRM opened. */
    static final String UNREACHABLE = "OSRM can't be reached";

    /** The reason when no whole answer came within the timeout. */
    static final String PAST_THE_TIMEOUT = "OSRM didn't answer in time";

    /** The reason when the connection broke before the whole answer came. */
    static final String CONNECTION_LOST = "the connection to OSRM was lost";

    /** How the reason starts when OSRM answered with no table; its status and its code follow. */
    static final String ANSWERED = "OSRM answered ";

    /**
     * The most bytes of an answer read: 4 MiB. A table over 256 points, the stack's OSRM's limit, takes
     * about 1 MiB, and Jackson bounds no document's size, so a broken answer could run the core out of
     * memory.
     */
    static final int MOST_BYTES = 4 * 1024 * 1024;

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static final String TABLE_PATH = "/table/v1/driving/";

    /** Both tables, and no waypoints: OSRM would send back each place and its street's name. */
    private static final String TABLE_OPTIONS = "?annotations=duration,distance&skip_waypoints=true";

    /** The code of an answer that holds what was asked for. */
    private static final String OK = "Ok";

    /** How OSRM writes a code, such as {@code TooBig}. Anything else in its place isn't repeated. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z]{1,40}");

    private static final String REASON = "reason";

    private static final Logger log = LoggerFactory.getLogger(OsrmTravelTimes.class);

    private final OsrmConnection connection;
    private final RestClient client;

    /**
     * Creates the adapter.
     *
     * @param connection where OSRM answers, and how long to wait for it
     */
    OsrmTravelTimes(OsrmConnection connection) {
        this.connection = connection;
        // OSRM serves HTTP/1.1; asking each request to upgrade to HTTP/2 adds nothing.
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build());
        requests.setReadTimeout(connection.timeout());
        // Inflating a compressed answer would let it grow past MOST_BYTES before it is counted.
        requests.enableCompression(false);
        this.client = RestClient.builder().requestFactory(requests).build();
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
        long askedAt = System.nanoTime();
        try {
            return client.get()
                    .uri(tableOver(points))
                    .exchange((request, response) -> tableOf(response))
                    .toMatrix(points);
        } catch (RoadNetworkUnavailable noTable) {
            throw logged(noTable, noTable);
        } catch (RestClientException | JacksonException failed) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("the call to OSRM was interrupted");
            }
            // Past the timeout Spring closes a body's stream, which then fails as a lost connection
            // does, with no HttpTimeoutException: only the time the call took tells them apart.
            boolean timedOut =
                    System.nanoTime() - askedAt >= connection.timeout().toNanos();
            throw logged(new RoadNetworkUnavailable(reasonOf(failed, timedOut)), failed);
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

    /** The call for both tables over the points. OSRM takes a point's longitude first. */
    private URI tableOver(List<GeoPoint> points) {
        String places = points.stream()
                .map(point -> degrees(point.longitude()) + "," + degrees(point.latitude()))
                .collect(Collectors.joining(";"));
        return URI.create(connection.baseUrl() + TABLE_PATH + places + TABLE_OPTIONS);
    }

    /** Plain digits: a double near zero would print as {@code 1.0E-5}. */
    private static String degrees(double value) {
        return BigDecimal.valueOf(value).toPlainString();
    }

    private static OsrmTable tableOf(ConvertibleClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        byte[] body = response.getBody().readNBytes(MOST_BYTES + 1);
        if (status != HttpStatus.OK.value()) {
            throw new RoadNetworkUnavailable(ANSWERED + status + codeOfRefusal(body));
        }
        if (body.length > MOST_BYTES) {
            throw new RoadNetworkUnavailable(OsrmTable.UNREADABLE);
        }
        Answer answer = MAPPER.readValue(body, Answer.class);
        if (answer == null) {
            throw new RoadNetworkUnavailable(OsrmTable.UNREADABLE);
        }
        if (!OK.equals(answer.code())) {
            throw new RoadNetworkUnavailable(ANSWERED + status + readable(answer.code()));
        }
        return new OsrmTable(answer.durations(), answer.distances());
    }

    /** The code in a refusal's body, after a space, or nothing when the body isn't OSRM's. */
    private static String codeOfRefusal(byte[] body) {
        try {
            Answer refusal = MAPPER.readValue(body, Answer.class);
            return refusal == null ? "" : readable(refusal.code());
        } catch (JacksonException notOsrms) {
            // The status alone says what failed, as when a proxy answers for OSRM.
            return "";
        }
    }

    private static String readable(@Nullable String code) {
        return code != null && CODE.matcher(code).matches() ? " " + code : "";
    }

    private static String reasonOf(RuntimeException failed, boolean timedOut) {
        if (causedBy(failed, ConnectException.class)) {
            return UNREACHABLE;
        }
        if (timedOut || causedBy(failed, HttpTimeoutException.class)) {
            return PAST_THE_TIMEOUT;
        }
        return causedBy(failed, IOException.class) ? CONNECTION_LOST : OsrmTable.UNREADABLE;
    }

    /** Logs the failure, which the worker records only as the job's reason, and returns it to throw. */
    private static RoadNetworkUnavailable logged(RoadNetworkUnavailable unavailable, RuntimeException failed) {
        log.atWarn()
                .addKeyValue(REASON, unavailable.getMessage())
                .setCause(ValueFreeException.of(failed))
                .log("OSRM gave no travel times");
        return unavailable;
    }

    private static boolean causedBy(Throwable thrown, Class<? extends Throwable> type) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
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
            @Nullable List<@Nullable List<@Nullable Double>> distances) {}
}
