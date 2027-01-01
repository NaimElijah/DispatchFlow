package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * One call to one of OSRM's services over a list of points, for Planning's OSRM adapters (TS §6.4): it
 * sends the points, longitude first, and hands back OSRM's answer when its code is {@code Ok}.
 *
 * <p>Every call is a {@code POST} whose JSON body holds the points and the options. Its address holds
 * the service, the version and the profile alone, so no trace, proxy or error that records it records
 * a customer (ADR-225). OSRM ignores an option it doesn't know, so each call's test pins its body.
 *
 * <p>Whatever keeps that answer from coming is {@link RoadNetworkUnavailable}: no connection, no whole
 * answer within the timeout, a status other than 200, a code other than {@code Ok}, an answer longer
 * than {@link #MOST_BYTES}, or a body it can't read. It is never retried here.
 *
 * <p>Each failure logs one line, as {@code OsrmRoadSnap} does: WARN for what passes by itself, no
 * connection, a lost one, a timeout or a 5xx, and ERROR, since someone must act, for any other status
 * or code and an answer it can't read, such as {@code TooBig} from an OSRM started without {@code
 * --max-table-size 256}. The line carries the service and the reason, OSRM's {@code status} when it
 * answered, and its {@code osrmCode} when the answer held one.
 *
 * <p>Neither the exception nor the log line quotes what OSRM was asked or answered (NFR-19). At
 * most they hold the service's name, the reason, OSRM's status and code, and the failure's types
 * and stack frames.
 *
 * <p>A call its thread's interrupt cuts short, the core shutting down, says nothing of the road
 * network: it leaves as an {@link IllegalStateException}, with the thread still interrupted. A
 * solve's worker then fails its job as <em>interrupted</em> (FR-65, BR-74).
 */
@Component
final class OsrmClient {

    /** The reason when no connection to OSRM opened. */
    static final String UNREACHABLE = "OSRM can't be reached";

    /** The reason when no whole answer came within the timeout. */
    static final String PAST_THE_TIMEOUT = "OSRM didn't answer in time";

    /** The reason when the connection broke before the whole answer came. */
    static final String CONNECTION_LOST = "the connection to OSRM was lost";

    /** How the reason starts when OSRM answered with no result; its status and its code follow. */
    static final String ANSWERED = "OSRM answered ";

    /**
     * The most bytes of an answer read: 4 MiB. A table over 256 points, the stack's OSRM's limit, takes
     * about 1 MiB, and Jackson bounds no document's size, so a broken answer could run the core out of
     * memory.
     */
    static final int MOST_BYTES = 4 * 1024 * 1024;

    /** The code of an answer that holds what was asked for. */
    static final String OK = "Ok";

    /** The first status of a server's own failure, which passes by itself, unlike a refusal. */
    private static final int SERVER_ERROR = 500;

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** How OSRM writes a code, such as {@code TooBig}. Anything else in its place isn't repeated. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z]{1,40}");

    private static final String REASON = "reason";

    /**
     * The field for the service asked. Never {@code service}: every JSON line has a member of that name
     * already, and the encoder drops a whole line that would hold a second one (ADR-164).
     */
    private static final String SERVICE = "osrmService";

    /** What follows a service's name in its address: the API's version and the car profile. */
    private static final String PROFILE = "/v1/driving";

    /** The body's field for the points. */
    private static final String COORDINATES = "coordinates";

    private static final String STATUS = "status";
    private static final String OSRM_CODE = "osrmCode";

    private static final Logger log = LoggerFactory.getLogger(OsrmClient.class);

    private final OsrmConnection connection;
    private final RestClient client;

    /**
     * Creates the client.
     *
     * @param connection where OSRM answers, and how long to wait for it
     */
    OsrmClient(OsrmConnection connection) {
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
     * Asks one service over the points, and reads its answer.
     *
     * @param call the service, its options and its answer's type
     * @param points the points, in the order the service takes them
     * @param <A> the answer's type
     * @return OSRM's answer, whose code is {@code Ok}
     * @throws RoadNetworkUnavailable when no such answer came, logged once
     * @throws IllegalStateException when the thread's interrupt cut the call short
     */
    <A extends Answer> A ask(Call<A> call, List<GeoPoint> points) {
        long askedAt = System.nanoTime();
        try {
            return client.post()
                    .uri(URI.create(connection.baseUrl() + "/" + call.service() + PROFILE))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(MAPPER.writeValueAsBytes(bodyOf(call, points)))
                    .exchange((request, response) -> readAnswer(call, response));
        } catch (Refused refused) {
            throw logFailure(call, refused);
        } catch (RestClientException | NumberFormatException failed) {
            // The JDK's client throws the latter, unwrapped, for a Content-Length that is no number.
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("the call to OSRM was interrupted");
            }
            // Past the timeout Spring closes a body's stream, which then fails as a lost connection
            // does, with no HttpTimeoutException: only the time the call took tells them apart.
            boolean timedOut =
                    System.nanoTime() - askedAt >= connection.timeout().toNanos();
            String reason = reasonOf(call, failed, timedOut);
            throw logFailure(call, new Refused(!reason.equals(call.unreadableReason()), reason, null, null, failed));
        }
    }

    /**
     * Logs an {@code Ok} answer the caller can't read, at ERROR as the client logs its own, and returns
     * the port's error to throw.
     *
     * @param call the call whose answer it is
     * @param reason why it can't be read, which names no point
     * @param cause what the caller found wrong, whose message names no point; or none
     * @return the port's error for the reason
     */
    static RoadNetworkUnavailable logUnreadableAnswer(Call<?> call, String reason, @Nullable Throwable cause) {
        return logFailure(call, new Refused(false, reason, HttpStatus.OK.value(), OK, cause));
    }

    /** The points, each longitude first, and the call's options, in OSRM's own names. */
    private static Map<String, Object> bodyOf(Call<?> call, List<GeoPoint> points) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(
                COORDINATES,
                points.stream()
                        .map(point -> List.of(point.longitude(), point.latitude()))
                        .toList());
        body.putAll(call.options());
        return body;
    }

    private static <A extends Answer> A readAnswer(Call<A> call, ConvertibleClientHttpResponse response)
            throws IOException {
        int status = response.getStatusCode().value();
        byte[] body = response.getBody().readNBytes(MOST_BYTES + 1);
        if (status != HttpStatus.OK.value()) {
            Refusal refusal = body.length > MOST_BYTES ? null : parseOrNull(body, Refusal.class);
            String code = refusal == null ? null : codeIfWellFormed(refusal.code());
            throw new Refused(status >= SERVER_ERROR, describeAnswer(status, code), status, code, null);
        }
        A answer = body.length > MOST_BYTES ? null : parseOrNull(body, call.answerType());
        if (answer == null) {
            throw new Refused(false, call.unreadableReason(), status, null, null);
        }
        if (!OK.equals(answer.code())) {
            String code = codeIfWellFormed(answer.code());
            throw new Refused(false, describeAnswer(status, code), status, code, null);
        }
        return answer;
    }

    /** The body as the type, or none when it isn't JSON of that shape, as when a proxy answers. */
    private static <T> @Nullable T parseOrNull(byte[] body, Class<T> type) {
        try {
            return MAPPER.readValue(body, type);
        } catch (JacksonException notOfThatShape) {
            return null;
        }
    }

    /**
     * Returns OSRM's code, or {@code null} when the text in its place isn't shaped like a code, so
     * that such a text is never logged.
     */
    private static @Nullable String codeIfWellFormed(@Nullable String code) {
        return code != null && CODE.matcher(code).matches() ? code : null;
    }

    private static String describeAnswer(int status, @Nullable String code) {
        return ANSWERED + status + (code == null ? "" : " " + code);
    }

    private static String reasonOf(Call<?> call, RuntimeException failed, boolean timedOut) {
        if (isCausedBy(failed, ConnectException.class)) {
            return UNREACHABLE;
        }
        if (timedOut || isCausedBy(failed, HttpTimeoutException.class)) {
            return PAST_THE_TIMEOUT;
        }
        return isCausedBy(failed, IOException.class) ? CONNECTION_LOST : call.unreadableReason();
    }

    /**
     * Logs the failure, which a worker records only as the job's reason, and returns the port's error
     * to throw.
     */
    private static RoadNetworkUnavailable logFailure(Call<?> call, Refused refused) {
        LoggingEventBuilder line = (refused.passes ? log.atWarn() : log.atError())
                .addKeyValue(SERVICE, call.service())
                .addKeyValue(REASON, refused.reason);
        if (refused.status != null) {
            line = line.addKeyValue(STATUS, refused.status);
        }
        if (refused.osrmCode != null) {
            line = line.addKeyValue(OSRM_CODE, refused.osrmCode);
        }
        Throwable cause = refused.getCause();
        line.setCause(ValueFreeException.of(cause == null ? refused : cause)).log("OSRM gave no answer");
        return new RoadNetworkUnavailable(refused.reason);
    }

    private static boolean isCausedBy(Throwable thrown, Class<? extends Throwable> type) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Why no answer came, as far as the log line says it. It never leaves this class, and its message
     * is the reason alone, which names no point.
     */
    private static final class Refused extends RuntimeException {

        @java.io.Serial
        private static final long serialVersionUID = 1L;

        /** Whether it passes by itself, so a WARN; otherwise someone must act, so an ERROR. */
        private final boolean passes;

        private final String reason;
        private final @Nullable Integer status;
        private final @Nullable String osrmCode;

        Refused(
                boolean passes,
                String reason,
                @Nullable Integer status,
                @Nullable String osrmCode,
                @Nullable Throwable cause) {
            super(reason, cause, false, true);
            this.passes = passes;
            this.reason = reason;
            this.status = status;
            this.osrmCode = osrmCode;
        }
    }

    /**
     * What one OSRM service is asked, and how its answer is read.
     *
     * @param service the service's name in the path, such as {@code table}
     * @param options the options, by OSRM's names, as JSON writes them; never {@code coordinates}
     * @param answerType the type the answer's JSON is read into
     * @param unreadableReason the reason when the answer can't be read
     * @param <A> the answer's type
     */
    record Call<A extends Answer>(
            String service, Map<String, Object> options, Class<A> answerType, String unreadableReason) {

        /** Copies the options, so a call can't change after it is made. */
        Call {
            options = Map.copyOf(options);
        }
    }

    /** An answer of OSRM's: every one carries a code, {@code Ok} or why there is no result. */
    interface Answer {

        /**
         * OSRM's code.
         *
         * @return {@code Ok}, or why there is no result; absent from a body that isn't OSRM's
         */
        @Nullable
        String code();
    }

    /**
     * A refusal's body, read for its code alone.
     *
     * @param code why there is no result
     */
    record Refusal(@Nullable String code) implements Answer {}
}
