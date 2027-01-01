package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.RouteOptimizer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import com.dispatchflow.shared.adapter.out.optimizer.ApiClient;
import com.dispatchflow.shared.adapter.out.optimizer.OptimizerJson;
import com.dispatchflow.shared.adapter.out.optimizer.api.SolveApi;
import com.dispatchflow.shared.adapter.out.optimizer.model.Problem;
import com.dispatchflow.shared.adapter.out.optimizer.model.SolveOutcome;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Planning's {@link RouteOptimizer} over the optimization API's generated client: an anti-corruption
 * layer that sends a {@link SolveRequest} as the contract's request and maps the answer, through
 * {@link DailyRequestMapper} and {@link DailyAnswerMapper} (DL §13, ADR-130).
 *
 * <p>Each call is plain synchronous HTTP from the worker's virtual thread, and waits for its answer the
 * job's limit plus the configured grace (BR-32, ADR-051). It is never retried: a job makes at most
 * one call, and its lane takes no other job until that call ends (ADR-051). What comes back
 * becomes:
 *
 * <ul>
 *   <li>200 with an answer: what {@link DailyAnswerMapper} makes of it;
 *   <li>a refusal, a 400 or a 422 whose problem has a code, such as {@code INVALID_REQUEST}: {@link
 *       OptimizerRefusedRequest} with that code;
 *   <li>a 504, the optimizer's {@code SOLVE_TIMEOUT}, or no status or only part of a 200 within the
 *       timeout: <em>overran</em> (ADR-051, ADR-199);
 *   <li>503 {@code LANE_NOT_READY}, any other status, a redirect among them, or a connection that
 *       doesn't open, or breaks before a status or partway through a 200: <em>optimizer
 *       unavailable</em> (ADR-199);
 *   <li>an answer it can't map, with a kind, cause or reason it doesn't know, or a part missing, a
 *       200's body and a refusal's code among them, or one longer than {@link
 *       AnswerSizeLimit#LARGEST_ANSWER_BYTES}: <em>optimizer unavailable</em>.
 * </ul>
 *
 * <p>A call its thread's interrupt cuts short, the core shutting down mid-solve, is no answer of the
 * optimizer's: the exception leaves, and the worker fails the job as <em>interrupted</em> (FR-65,
 * BR-74). It asks for no compressed answer, since the optimizer sends none and an inflated one has no
 * size the limit could see.
 *
 * <p>When it fails a solve itself, for want of an answer it can use, it logs one line, with the
 * job's ID and codes alone, never a request's or an answer's body nor an exception's message, which
 * can quote one (NFR-19): WARN for an optimizer that doesn't answer, ERROR for an answer it can't
 * read, since the two sides have drifted. A line that names the status the optimizer answered
 * carries no exception, since the status says all there is; every other line carries its exception
 * value-free, its types and stack frames alone ({@link ValueFreeException}). It sends the worker's
 * trace ID as a W3C {@code traceparent}, which the optimizer logs its lines under (ADR-164).
 *
 * <p>Re-optimization and the solver list are not built yet.
 */
@Component
final class OptimizerRouteOptimizer implements RouteOptimizer {

    /**
     * How long the connection may take to open. Past it the optimizer can't be reached, which differs
     * from a search that overran; without it, a connection that hangs would wait the whole timeout and
     * read as overran.
     */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** The W3C Trace Context header (ADR-164). */
    static final String TRACEPARENT = "traceparent";

    /** The log line's reason when the optimizer answered 504, its {@code SOLVE_TIMEOUT}. */
    static final String SOLVE_TIMEOUT = "SOLVE_TIMEOUT";

    /** The log line's reason when the optimizer answered a status that is no answer to a solve. */
    static final String NOT_SERVED = "NOT_SERVED";

    /** The log line's reason when no connection to the optimizer opened. */
    static final String UNREACHABLE = "UNREACHABLE";

    /** The log line's reason when no whole answer came within the solve's limit plus the grace. */
    static final String PAST_THE_TIMEOUT = "PAST_THE_TIMEOUT";

    /** The log line's reason when the connection broke before the whole answer came. */
    static final String CONNECTION_LOST = "CONNECTION_LOST";

    private static final String TRACEPARENT_VERSION = "00";
    private static final String TRACEPARENT_SAMPLED = "01";
    private static final Pattern TRACE_ID = Pattern.compile("[0-9a-f]{32}");
    private static final String ALL_ZERO_TRACE_ID = "0".repeat(32);

    /** The log line's fields. */
    private static final String JOB = "job";

    private static final String STATUS = "status";
    private static final String REASON = "reason";
    private static final String SUBJECT = "subject";

    private static final List<Integer> REFUSALS =
            List.of(HttpStatus.BAD_REQUEST.value(), HttpStatus.UNPROCESSABLE_CONTENT.value());

    private static final Logger log = LoggerFactory.getLogger(OptimizerRouteOptimizer.class);

    private final OptimizerConnection connection;
    private final JsonMapper mapper = OptimizerJson.mapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            // The optimizer serves HTTP/1.1; asking each request to upgrade to HTTP/2 adds nothing.
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    /**
     * Creates the adapter.
     *
     * @param connection where the optimizer answers, and the grace past a solve's limit
     */
    OptimizerRouteOptimizer(OptimizerConnection connection) {
        this.connection = connection;
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalStateException when the request can't be sent whole; nothing is sent
     * @throws OptimizerRefusedRequest when the optimizer refuses the request with a code
     * @throws RestClientException when the thread's interrupt cut the call short
     */
    @Override
    public DailyAnswer solve(SolveRequest request) {
        DailyRequestMapper.Mapped mapped = DailyRequestMapper.map(request);
        Duration timeout = connection.timeoutFor(request.limit());
        ResponseEntity<SolveOutcome> answer;
        long askedAt = System.nanoTime();
        try {
            answer = buildSolveApi(timeout).solveWithHttpInfo(mapped.body());
        } catch (RestClientException failed) {
            // The core is shutting down, whatever part of an answer had come. Spring keeps the
            // InterruptedException as the cause, or drops it, and interrupts the thread again.
            if (isCausedBy(failed, InterruptedException.class)
                    || Thread.currentThread().isInterrupted()) {
                throw failed;
            }
            // Past the timeout Spring closes a body's stream, which then fails as a lost connection
            // does, with no HttpTimeoutException: only the time the call took tells them apart.
            boolean timedOut =
                    isCausedBy(failed, HttpTimeoutException.class) || System.nanoTime() - askedAt >= timeout.toNanos();
            return toAnswerForFailedCall(request, failed, timedOut);
        } catch (InvalidMediaTypeException | NumberFormatException unreadableHeader) {
            // Spring reads the Content-Type and Content-Length outside its own error handling.
            return logUnreadableAnswerAndFail(
                    request, new UnknownAnswer(UnknownAnswer.MALFORMED, "headers"), unreadableHeader);
        }
        // A redirect or another 2xx is no answer to a solve: the client follows no redirect.
        int status = answer.getStatusCode().value();
        if (status != HttpStatus.OK.value()) {
            return logNoAnswerAndFail(request, SolveFailureReason.OPTIMIZER_UNAVAILABLE, NOT_SERVED, status, null);
        }
        SolveOutcome outcome = answer.getBody();
        if (outcome == null) {
            UnknownAnswer noBody = new UnknownAnswer(UnknownAnswer.MALFORMED, "body");
            return logUnreadableAnswerAndFail(request, noBody, noBody);
        }
        try {
            return DailyAnswerMapper.map(
                    outcome, mapped.positions(), request.facts().date());
        } catch (UnknownAnswer unknownAnswer) {
            return logUnreadableAnswerAndFail(request, unknownAnswer, unknownAnswer);
        }
    }

    /**
     * To Be Implemented.
     *
     * @param request the re-optimization
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public ReoptimizationAnswer reoptimize(ReoptimizationRequest request) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<SolverName> listSolvers() {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /** A call that gave no outcome: another status, no whole answer, or one that can't be read. */
    private static DailyAnswer toAnswerForFailedCall(
            SolveRequest request, RestClientException failed, boolean timedOut) {
        if (failed instanceof RestClientResponseException answered) {
            return toAnswerForErrorStatus(request, answered);
        }
        if (isCausedBy(failed, AnswerSizeLimit.AnswerTooLarge.class)) {
            return logUnreadableAnswerAndFail(request, new UnknownAnswer(UnknownAnswer.TOO_LARGE, "body"), failed);
        }
        if (isCausedBy(failed, IOException.class)) {
            return toAnswerForConnectionFailure(request, failed, timedOut);
        }
        return logUnreadableAnswerAndFail(request, new UnknownAnswer(UnknownAnswer.MALFORMED, "body"), failed);
    }

    /** An error status, 4xx or 5xx: throws the refusal, or answers that the solve failed. */
    private static DailyAnswer toAnswerForErrorStatus(SolveRequest request, RestClientResponseException answered) {
        int status = answered.getStatusCode().value();
        if (REFUSALS.contains(status)) {
            Optional<String> code = refusalCode(answered);
            if (code.isPresent()) {
                throw new OptimizerRefusedRequest(code.get());
            }
            UnknownAnswer noCode = new UnknownAnswer(UnknownAnswer.MALFORMED, "code");
            return logUnreadableAnswerAndFail(request, noCode, answered);
        }
        if (status == HttpStatus.GATEWAY_TIMEOUT.value()) {
            return logNoAnswerAndFail(request, SolveFailureReason.OVERRAN, SOLVE_TIMEOUT, status, null);
        }
        return logNoAnswerAndFail(request, SolveFailureReason.OPTIMIZER_UNAVAILABLE, NOT_SERVED, status, null);
    }

    /** No whole answer: no connection, past the timeout, or a connection that broke. */
    private static DailyAnswer toAnswerForConnectionFailure(
            SolveRequest request, RestClientException cutShort, boolean timedOut) {
        // A connect timeout is an HttpTimeoutException too, so it is asked for first.
        if (isCausedBy(cutShort, HttpConnectTimeoutException.class) || isCausedBy(cutShort, ConnectException.class)) {
            return logNoAnswerAndFail(request, SolveFailureReason.OPTIMIZER_UNAVAILABLE, UNREACHABLE, null, cutShort);
        }
        if (timedOut) {
            return logNoAnswerAndFail(request, SolveFailureReason.OVERRAN, PAST_THE_TIMEOUT, null, cutShort);
        }
        return logNoAnswerAndFail(request, SolveFailureReason.OPTIMIZER_UNAVAILABLE, CONNECTION_LOST, null, cutShort);
    }

    /** The optimizer gave no answer, so the job keeps no stats (FR-65, NFR-11). */
    private static DailyAnswer logNoAnswerAndFail(
            SolveRequest request,
            SolveFailureReason reason,
            String why,
            @Nullable Integer status,
            @Nullable Throwable thrown) {
        LoggingEventBuilder line =
                log.atWarn().addKeyValue(JOB, request.job().value()).addKeyValue(REASON, why);
        if (status != null) {
            line = line.addKeyValue(STATUS, status);
        }
        if (thrown != null) {
            line = line.setCause(ValueFreeException.of(thrown));
        }
        line.log("The optimizer didn't answer the solve");
        return new DailyAnswer.Failed(SolveFailure.of(reason), Optional.empty());
    }

    private static DailyAnswer logUnreadableAnswerAndFail(
            SolveRequest request, UnknownAnswer unknownAnswer, Throwable thrown) {
        LoggingEventBuilder line = log.atError()
                .addKeyValue(JOB, request.job().value())
                .addKeyValue(REASON, unknownAnswer.reason())
                .setCause(ValueFreeException.of(thrown));
        Optional<String> subject = unknownAnswer.subject();
        if (subject.isPresent()) {
            line = line.addKeyValue(SUBJECT, subject.get());
        }
        line.log("The optimizer's answer can't be read");
        return new DailyAnswer.Failed(SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), Optional.empty());
    }

    /** The refusal's Problem code, when its body is a Problem whose code reads as one. */
    private static Optional<String> refusalCode(RestClientResponseException refused) {
        Problem problem;
        try {
            problem = refused.getResponseBodyAs(Problem.class);
        } catch (RestClientException unreadable) {
            return Optional.empty();
        }
        return Optional.ofNullable(problem).map(Problem::getCode).filter(OptimizerRefusedRequest::isCode);
    }

    private SolveApi buildSolveApi(Duration timeout) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(httpClient);
        requests.setReadTimeout(timeout);
        requests.enableCompression(false);
        RestClient restClient = ApiClient.buildRestClientBuilder(mapper)
                .requestFactory(requests)
                .requestInterceptor(new AnswerSizeLimit(AnswerSizeLimit.LARGEST_ANSWER_BYTES))
                .build();
        ApiClient client = new ApiClient(restClient, mapper, ApiClient.createDefaultDateFormat());
        client.setBasePath(connection.baseUrl().toString());
        buildTraceparent().ifPresent(value -> client.addDefaultHeader(TRACEPARENT, value));
        return new SolveApi(client);
    }

    /**
     * The worker step's trace ID, which the worker put in the MDC, as a {@code traceparent} with a
     * fresh parent ID; none when the MDC holds no valid one, so the optimizer starts its own.
     */
    private static Optional<String> buildTraceparent() {
        String traceId = MDC.get(Problems.TRACE_ID);
        if (traceId == null || !TRACE_ID.matcher(traceId).matches() || traceId.equals(ALL_ZERO_TRACE_ID)) {
            return Optional.empty();
        }
        long parentId;
        do {
            parentId = ThreadLocalRandom.current().nextLong();
        } while (parentId == 0);
        return Optional.of(String.join(
                "-", TRACEPARENT_VERSION, traceId, HexFormat.of().toHexDigits(parentId), TRACEPARENT_SAMPLED));
    }

    private static boolean isCausedBy(Throwable thrown, Class<? extends Throwable> type) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }
}
