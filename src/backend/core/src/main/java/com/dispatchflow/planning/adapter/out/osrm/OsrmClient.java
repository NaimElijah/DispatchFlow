package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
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
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

/**
 * One call to one of OSRM's services over a list of points, for Planning's OSRM adapters (TS §6.4): it
 * sends the points, longitude first, and hands back OSRM's answer when its code is {@code Ok}.
 *
 * <p>Whatever keeps that answer from coming is {@link RoadNetworkUnavailable}: no connection, no whole
 * answer within the timeout, a status other than 200, a code other than {@code Ok}, or a body it can't
 * read. It is never retried here.
 *
 * <p>The URL holds customers' places, and the HTTP client's exceptions quote it. So neither the
 * exception nor the one WARN line each failure logs carries it: they hold a reason, OSRM's status and
 * code, and the failure's types and stack frames alone (NFR-19).
 *
 * <p>A call its thread's interrupt cuts short, the core shutting down, says nothing of the road
 * network: it leaves as an {@link IllegalStateException}, with the thread still interrupted, and the
 * worker fails the job as <em>interrupted</em> (FR-65, BR-74).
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

    /** The code of an answer that holds what was asked for. */
    private static final String OK = "Ok";

    /** How OSRM writes a code, such as {@code TooBig}. Anything else in its place isn't repeated. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z]{1,40}");

    private static final String REASON = "reason";
    private static final String SERVICE = "service";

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
        this.client = RestClient.builder().requestFactory(requests).build();
    }

    /**
     * Asks one service over the points, and reads its answer.
     *
     * @param call the service, its options and its answer's type
     * @param points the points, in the order the service takes them
     * @param <A> the answer's type
     * @return OSRM's answer, whose code is {@code Ok}
     * @throws RoadNetworkUnavailable when no such answer came, logged once at WARN
     * @throws IllegalStateException when the thread's interrupt cut the call short
     */
    <A extends Answer> A ask(Call<A> call, List<GeoPoint> points) {
        long askedAt = System.nanoTime();
        try {
            return client.get().uri(uriOf(call, points)).exchange((request, response) -> answerOf(call, response));
        } catch (RoadNetworkUnavailable noAnswer) {
            throw logged(call, noAnswer, noAnswer);
        } catch (RestClientException | InvalidMediaTypeException | NumberFormatException failed) {
            // The last two: Spring reads the Content-Type and Content-Length outside its own handling.
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("the call to OSRM was interrupted");
            }
            // Past the timeout Spring closes a body's stream, which then fails as a lost connection
            // does, with no HttpTimeoutException: only the time the call took tells them apart.
            boolean timedOut =
                    System.nanoTime() - askedAt >= connection.timeout().toNanos();
            throw logged(call, new RoadNetworkUnavailable(reasonOf(call, failed, timedOut)), failed);
        }
    }

    /**
     * Logs a failure found in an answer the client handed back, as the client logs its own.
     *
     * @param call the call whose answer it is
     * @param unavailable the failure, whose message names no point
     * @return the failure, to throw
     */
    static RoadNetworkUnavailable logged(Call<?> call, RoadNetworkUnavailable unavailable) {
        return logged(call, unavailable, unavailable);
    }

    private URI uriOf(Call<?> call, List<GeoPoint> points) {
        String places = points.stream()
                .map(point -> degrees(point.longitude()) + "," + degrees(point.latitude()))
                .collect(Collectors.joining(";"));
        return URI.create(connection.baseUrl() + "/" + call.service() + "/v1/driving/" + places + "?" + call.options());
    }

    /** Plain digits: a double near zero would print as {@code 1.0E-5}. */
    private static String degrees(double value) {
        return BigDecimal.valueOf(value).toPlainString();
    }

    private static <A extends Answer> A answerOf(Call<A> call, ConvertibleClientHttpResponse response)
            throws IOException {
        int status = response.getStatusCode().value();
        if (status != HttpStatus.OK.value()) {
            throw new RoadNetworkUnavailable(ANSWERED + status + codeOfRefusal(response));
        }
        A answer = response.bodyTo(call.answer());
        if (answer == null) {
            throw new RoadNetworkUnavailable(call.unreadable());
        }
        if (!OK.equals(answer.code())) {
            throw new RoadNetworkUnavailable(ANSWERED + status + readable(answer.code()));
        }
        return answer;
    }

    /** The code in a refusal's body, after a space, or nothing when the body isn't OSRM's. */
    private static String codeOfRefusal(ConvertibleClientHttpResponse response) {
        try {
            Refusal refusal = response.bodyTo(Refusal.class);
            return refusal == null ? "" : readable(refusal.code());
        } catch (RestClientException | InvalidMediaTypeException | NumberFormatException notOsrms) {
            // The status alone says what failed, as when a proxy answers for OSRM.
            return "";
        }
    }

    private static String readable(@Nullable String code) {
        return code != null && CODE.matcher(code).matches() ? " " + code : "";
    }

    private static String reasonOf(Call<?> call, RuntimeException failed, boolean timedOut) {
        if (causedBy(failed, ConnectException.class)) {
            return UNREACHABLE;
        }
        if (timedOut || causedBy(failed, HttpTimeoutException.class)) {
            return PAST_THE_TIMEOUT;
        }
        return causedBy(failed, IOException.class) ? CONNECTION_LOST : call.unreadable();
    }

    /** Logs the failure, which the worker records only as the job's reason, and returns it to throw. */
    private static RoadNetworkUnavailable logged(
            Call<?> call, RoadNetworkUnavailable unavailable, RuntimeException failed) {
        log.atWarn()
                .addKeyValue(SERVICE, call.service())
                .addKeyValue(REASON, unavailable.getMessage())
                .setCause(ValueFreeException.of(failed))
                .log("OSRM gave no answer");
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
     * What one OSRM service is asked, and how its answer is read.
     *
     * @param service the service's name in the path, such as {@code table}
     * @param options the query string, without its {@code ?}
     * @param answer the type the answer's JSON is read into
     * @param unreadable the reason when the answer can't be read
     * @param <A> the answer's type
     */
    record Call<A extends Answer>(String service, String options, Class<A> answer, String unreadable) {}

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
