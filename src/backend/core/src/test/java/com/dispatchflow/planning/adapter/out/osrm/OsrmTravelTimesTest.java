package com.dispatchflow.planning.adapter.out.osrm;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

/**
 * Planning's OSRM adapter against a stub OSRM on loopback (#178): the call it makes, and what it makes
 * of each status, code and transport failure, none of which may name a point (NFR-19). {@link
 * OsrmTableTest} covers the tables' contents. No Spring context and no database.
 */
class OsrmTravelTimesTest {

    private static final GeoPoint DEPOT = GeoPoint.of(31.252, 34.7915);
    private static final GeoPoint NORTH = GeoPoint.of(31.262, 34.7915);
    private static final List<GeoPoint> TWO = List.of(DEPOT, NORTH);

    /** Pieces of the two points and the call, which no message and no log line may hold. */
    private static final List<String> PLACES = List.of("31.252", "31.262", "34.7915", "/table/");

    /** The table's address, which holds no point (ADR-225). */
    private static final String TABLE_PATH = "/table/v1/driving";

    /** The two points, longitude first, and the options, in OSRM's own names. */
    private static final String TWO_POINTS_BODY = """
            {"coordinates":[[34.7915,31.252],[34.7915,31.262]],
             "annotations":["duration","distance"],"skip_waypoints":true}""";

    private static final String TABLE = """
            {"code":"Ok","durations":[[0,60.4],[71,0]],"distances":[[0,500],[612.5,0]]}""";

    /** Spaces, which JSON allows after a value, so only its length is wrong. */
    private static final String PAST_THE_LIMIT = " ".repeat(OsrmClient.MOST_BYTES + 1);

    /** Long enough for an answer on loopback, with none of the failure tests waiting for it. */
    private static final String PATIENT = "10s";

    private static final String SHORT_TIMEOUT = "300ms";

    /** Longer than {@link #SHORT_TIMEOUT}. */
    private static final int PAST_THE_TIMEOUT_MILLIS = 2_000;

    /** Long enough for the first piece of a slow body, and too short for the last. */
    private static final String MID_BODY_TIMEOUT = "1s";

    private static final int BODY_PIECES = 10;

    /** A piece every 300 ms, so the status comes at 300 ms and the whole body at 3 seconds. */
    private static final int BODY_MILLIS = 3_000;

    /** More than a request of two points takes, its headers included. */
    private static final int MOST_REQUEST_BYTES = 8_192;

    @RegisterExtension
    static final WireMockExtension osrm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OsrmClient.class);

    @AfterEach
    void clearTheInterrupt() {
        // A test that interrupts its thread clears it itself; this keeps a failed one from leaking it.
        Thread.interrupted();
    }

    private static OsrmTravelTimes adapter(String baseUrl, String timeout) {
        return new OsrmTravelTimes(new OsrmClient(new OsrmConnection(new MockEnvironment()
                .withProperty(OsrmConnection.BASE_URL, baseUrl)
                .withProperty(OsrmConnection.TIMEOUT, timeout))));
    }

    private static OsrmTravelTimes adapter(String timeout) {
        return adapter("http://127.0.0.1:" + osrm.getPort(), timeout);
    }

    private static void answerTable(ResponseDefinitionBuilder response) {
        osrm.stubFor(post(anyUrl()).willReturn(response));
    }

    /** A failure that passes by itself: one WARN line, with no status and no code from OSRM. */
    private void assertUnavailable(Throwable thrown, String reason) {
        assertUnavailable(thrown, reason, Level.WARN, null, null);
    }

    /**
     * The failure is the port's error for the reason, logged once at the level, with OSRM's status and
     * code as fields when it gave them, and names no point.
     */
    private void assertUnavailable(
            Throwable thrown, String reason, Level level, @Nullable Integer status, @Nullable String osrmCode) {
        assertThat(thrown)
                .isInstanceOf(RoadNetworkUnavailable.class)
                .hasMessage(reason)
                .hasNoCause()
                .hasNoSuppressedExceptions();
        assertThat(logs.events()).hasSize(1);
        assertThat(logs.at(level)).singleElement().satisfies(event -> {
            Map<String, Object> fields = CapturedLogs.keyValues(event);
            assertThat(fields).containsEntry("reason", reason).containsEntry("osrmService", "table");
            if (status == null) {
                assertThat(fields).doesNotContainKey("status");
            } else {
                assertThat(fields).containsEntry("status", status);
            }
            if (osrmCode == null) {
                assertThat(fields).doesNotContainKey("osrmCode");
            } else {
                assertThat(fields).containsEntry("osrmCode", osrmCode);
            }
            assertThat(event.getThrowableProxy())
                    .as("the failure's types and frames")
                    .isNotNull();
            assertThat(CapturedLogs.textsOf(event))
                    .allSatisfy(text -> assertThat(text).doesNotContain(PLACES));
        });
    }

    @Test
    void GivenTwoPoints_WhenBetween_ThenOnePostWithThePointsInItsBodyAndNoneInItsAddress() {
        answerTable(okJson(TABLE));

        TravelMatrix matrix = adapter(PATIENT).between(TWO);

        assertThat(matrix.locations()).containsExactly(DEPOT, NORTH);
        assertThat(matrix.seconds()).containsExactly(0, 61, 71, 0);
        assertThat(matrix.metres()).containsExactly(0, 500, 613, 0);
        osrm.verify(
                1,
                postRequestedFor(urlEqualTo(TABLE_PATH))
                        .withHeader("Content-Type", containing("application/json"))
                        .withRequestBody(equalToJson(TWO_POINTS_BODY)));
        osrm.verify(1, anyRequestedFor(anyUrl()).withoutHeader("Upgrade").withoutHeader("Accept-Encoding"));
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenABaseUrlWithAnEscapedPath_WhenBetween_ThenItIsAskedAsWritten() {
        answerTable(okJson(TABLE));

        adapter("http://127.0.0.1:" + osrm.getPort() + "/a%20road", PATIENT).between(TWO);

        osrm.verify(1, postRequestedFor(urlEqualTo("/a%20road" + TABLE_PATH)));
    }

    @Test
    void GivenACoordinateNearZero_WhenBetween_ThenItIsSentAsItsValue() {
        answerTable(okJson(TABLE));

        adapter(PATIENT).between(List.of(GeoPoint.of(0.000012, -0.000023), NORTH));

        osrm.verify(postRequestedFor(urlEqualTo(TABLE_PATH))
                .withRequestBody(equalToJson("{\"coordinates\":[[-0.000023,0.000012],[34.7915,31.262]]}", true, true)));
    }

    @Test
    void GivenOnePoint_WhenBetween_ThenAZeroMatrixWithNoCall() {
        TravelMatrix matrix = adapter(PATIENT).between(List.of(DEPOT));

        assertThat(matrix).isEqualTo(new TravelMatrix(List.of(DEPOT), List.of(0), List.of(0)));
        osrm.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void GivenNoPoint_WhenBetween_ThenAnEmptyMatrixWithNoCall() {
        TravelMatrix matrix = adapter(PATIENT).between(List.of());

        assertThat(matrix).isEqualTo(new TravelMatrix(List.of(), List.of(), List.of()));
        osrm.verify(0, anyRequestedFor(anyUrl()));
    }

    static Stream<Arguments> answersWithNoTable() {
        return Stream.of(
                Arguments.argumentSet(
                        "400 with OSRM's code, whose message names a place",
                        aResponse()
                                .withStatus(400)
                                .withHeader("Content-Type", "application/json")
                                .withBody("{\"code\":\"TooBig\",\"message\":\"near 34.7915,31.252\"}"),
                        "OSRM answered 400 TooBig",
                        Level.ERROR,
                        400,
                        "TooBig"),
                Arguments.argumentSet(
                        "a code other than Ok",
                        okJson("{\"code\":\"NoTable\",\"message\":\"No table\"}"),
                        "OSRM answered 200 NoTable",
                        Level.ERROR,
                        200,
                        "NoTable"),
                Arguments.argumentSet(
                        "a code that is no code",
                        okJson("{\"code\":\"near 34.7915,31.252\"}"),
                        "OSRM answered 200",
                        Level.ERROR,
                        200,
                        null),
                Arguments.argumentSet("no code", okJson("{}"), "OSRM answered 200", Level.ERROR, 200, null),
                Arguments.argumentSet(
                        "a proxy's page",
                        aResponse()
                                .withStatus(502)
                                .withHeader("Content-Type", "text/html")
                                .withBody("<p>31.252</p>"),
                        "OSRM answered 502",
                        Level.WARN,
                        502,
                        null),
                Arguments.argumentSet(
                        "500, the first of a server's own failures",
                        aResponse().withStatus(500),
                        "OSRM answered 500",
                        Level.WARN,
                        500,
                        null),
                Arguments.argumentSet(
                        "503 with no body", aResponse().withStatus(503), "OSRM answered 503", Level.WARN, 503, null),
                Arguments.argumentSet(
                        "503 with a malformed content type",
                        aResponse().withStatus(503).withHeader("Content-Type", "nonsense"),
                        "OSRM answered 503",
                        Level.WARN,
                        503,
                        null),
                Arguments.argumentSet(
                        "a refusal too long to read",
                        aResponse().withStatus(400).withBody(PAST_THE_LIMIT),
                        "OSRM answered 400",
                        Level.ERROR,
                        400,
                        null),
                Arguments.argumentSet(
                        "a table too long to read",
                        okJson(TABLE + PAST_THE_LIMIT),
                        OsrmTable.UNREADABLE,
                        Level.ERROR,
                        200,
                        null),
                Arguments.argumentSet(
                        "a redirect",
                        aResponse().withStatus(302).withHeader("Location", "/elsewhere"),
                        "OSRM answered 302",
                        Level.ERROR,
                        302,
                        null),
                Arguments.argumentSet(
                        "an empty 200", aResponse().withStatus(200), OsrmTable.UNREADABLE, Level.ERROR, 200, null),
                Arguments.argumentSet(
                        "broken JSON",
                        okJson("{\"code\":\"Ok\",\"durations\":[[31.252"),
                        OsrmTable.UNREADABLE,
                        Level.ERROR,
                        200,
                        null),
                Arguments.argumentSet(
                        "a table over other points",
                        okJson("{\"code\":\"Ok\",\"durations\":[[0]],\"distances\":[[0]]}"),
                        OsrmTable.UNREADABLE,
                        Level.ERROR,
                        200,
                        "Ok"));
    }

    @ParameterizedTest
    @MethodSource("answersWithNoTable")
    void GivenAnAnswerWithNoTable_WhenBetween_ThenRoadNetworkUnavailableWithTheStatusOrCodeAlone(
            ResponseDefinitionBuilder answer,
            String reason,
            Level level,
            @Nullable Integer status,
            @Nullable String osrmCode) {
        answerTable(answer);

        Throwable thrown = catchThrowable(() -> adapter(PATIENT).between(TWO));

        assertUnavailable(thrown, reason, level, status, osrmCode);
        osrm.verify(1, postRequestedFor(anyUrl()));
    }

    @Test
    void GivenOsrmIsDown_WhenBetween_ThenRoadNetworkUnavailableNamingNoPoint() {
        // Port 1 is closed on loopback, so the connection is refused at once.
        Throwable thrown =
                catchThrowable(() -> adapter("http://127.0.0.1:1", PATIENT).between(TWO));

        assertUnavailable(thrown, OsrmClient.UNREACHABLE);
        assertThat(CapturedLogs.textsOf(logs.events().getFirst()))
                .as("the failure's own type, for whoever reads the line")
                .anyMatch(text -> text.contains(ConnectException.class.getSimpleName()));
    }

    @Test
    void GivenALengthThatIsNoNumber_WhenBetween_ThenRoadNetworkUnavailable() throws Exception {
        Throwable thrown = askABareServer("HTTP/1.1 200 OK\r\nContent-Length: 34.7915\r\n\r\n");

        assertUnavailable(thrown, OsrmTable.UNREADABLE, Level.ERROR, null, null);
    }

    @Test
    void GivenAnAnswerThatNeverEnds_WhenBetween_ThenItIsGivenUpAtTheLimitAndNotAtTheTimeout() throws Exception {
        Throwable thrown =
                askABareServer("HTTP/1.1 200 OK\r\nContent-Length: " + Integer.MAX_VALUE + "\r\n\r\n" + PAST_THE_LIMIT);

        assertUnavailable(thrown, OsrmTable.UNREADABLE, Level.ERROR, 200, null);
    }

    /**
     * Asks a bare server on loopback, for an answer WireMock won't give: it takes the request, sends the
     * text, and keeps the connection open until the call is over.
     *
     * @return what the call threw
     */
    private static Throwable askABareServer(String answer) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CountDownLatch over = new CountDownLatch(1);
            Thread serving = Thread.ofVirtual().start(() -> {
                try (Socket client = server.accept()) {
                    client.getInputStream().read(new byte[MOST_REQUEST_BYTES]);
                    client.getOutputStream().write(answer.getBytes(StandardCharsets.US_ASCII));
                    over.await();
                } catch (IOException | InterruptedException theCallIsOver) {
                    // The client hung up, which is what an answer past the limit makes it do.
                }
            });
            Throwable thrown = catchThrowable(() -> adapter("http://127.0.0.1:" + server.getLocalPort(), PATIENT)
                    .between(TWO));
            over.countDown();
            serving.join();
            return thrown;
        }
    }

    static Stream<Arguments> brokenConnections() {
        return Stream.of(
                Arguments.argumentSet("before the status", aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)),
                Arguments.argumentSet("in the body", okJson(TABLE).withFault(Fault.MALFORMED_RESPONSE_CHUNK)));
    }

    @ParameterizedTest
    @MethodSource("brokenConnections")
    void GivenTheConnectionBreaks_WhenBetween_ThenRoadNetworkUnavailable(ResponseDefinitionBuilder broken) {
        answerTable(broken);

        Throwable thrown = catchThrowable(() -> adapter(PATIENT).between(TWO));

        assertUnavailable(thrown, OsrmClient.CONNECTION_LOST);
    }

    @Test
    void GivenOsrmTimesOut_WhenBetween_ThenRoadNetworkUnavailable() {
        answerTable(okJson(TABLE).withFixedDelay(PAST_THE_TIMEOUT_MILLIS));

        Throwable thrown = catchThrowable(() -> adapter(SHORT_TIMEOUT).between(TWO));

        assertUnavailable(thrown, OsrmClient.PAST_THE_TIMEOUT);
    }

    @Test
    void GivenABodyThatEndsPastTheTimeout_WhenBetween_ThenOsrmDidntAnswerInTime() {
        answerTable(okJson(TABLE).withChunkedDribbleDelay(BODY_PIECES, BODY_MILLIS));

        Throwable thrown = catchThrowable(() -> adapter(MID_BODY_TIMEOUT).between(TWO));

        assertUnavailable(thrown, OsrmClient.PAST_THE_TIMEOUT);
        // Cut short before the status, the client throws an HttpTimeoutException instead.
        assertThat(CapturedLogs.textsOf(logs.events().getFirst()))
                .noneMatch(text -> text.contains(HttpTimeoutException.class.getSimpleName()));
    }

    @Test
    void GivenAnInterruptedThread_WhenBetween_ThenItLeavesNamingNoPointAndTheThreadStaysInterrupted() {
        // The answer is late, so the call is still waiting when it meets the interrupt.
        answerTable(okJson(TABLE).withFixedDelay(PAST_THE_TIMEOUT_MILLIS));
        OsrmTravelTimes adapter = adapter(PATIENT);

        Thread.currentThread().interrupt();
        Throwable thrown = catchThrowable(() -> adapter.between(TWO));
        boolean stillInterrupted = Thread.interrupted();

        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasNoCause();
        assertThat(thrown.getMessage()).doesNotContain(PLACES);
        assertThat(stillInterrupted).as("the thread is still interrupted").isTrue();
        assertThat(logs.events())
                .as("the lines logged for the core's own shutdown")
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 503})
    void GivenAnInterruptWhileTheBodyIsRead_WhenBetween_ThenItLeavesAndTheThreadStaysInterrupted(int status)
            throws Exception {
        answerTable(aResponse().withStatus(status).withBody(TABLE).withChunkedDribbleDelay(BODY_PIECES, BODY_MILLIS));
        OsrmTravelTimes adapter = adapter(PATIENT);
        Thread worker = Thread.currentThread();
        AtomicBoolean readTheBody = new AtomicBoolean();

        Thread shutdown = Thread.ofVirtual().start(() -> readTheBody.set(interruptOnceItReadsTheBody(worker)));
        Throwable thrown = catchThrowable(() -> adapter.between(TWO));
        boolean stillInterrupted = Thread.interrupted();
        shutdown.join();

        assertThat(readTheBody)
                .as("the interrupt came while the call waited for more of the body")
                .isTrue();
        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasNoCause();
        assertThat(stillInterrupted).as("the thread is still interrupted").isTrue();
        assertThat(logs.events())
                .as("the lines logged for the core's own shutdown")
                .isEmpty();
    }

    /**
     * Interrupts a thread once it waits inside {@code readNBytes}, so for more of the answer's body. It
     * polls the thread's stack for a bounded time.
     *
     * @return whether it interrupted the thread, or gave up waiting
     */
    private static boolean interruptOnceItReadsTheBody(Thread worker) {
        long deadline = System.nanoTime() + Duration.ofMillis(BODY_MILLIS).toNanos();
        while (System.nanoTime() < deadline) {
            boolean readsTheBody = Stream.of(worker.getStackTrace())
                    .anyMatch(frame -> frame.getMethodName().equals("readNBytes"));
            if (readsTheBody && worker.getState() == Thread.State.WAITING) {
                worker.interrupt();
                return true;
            }
            Thread.onSpinWait();
        }
        return false;
    }

    @Test
    void GivenAReoptimizationsRows_WhenFrom_ThenToBeImplemented() {
        assertThatThrownBy(() -> adapter(PATIENT).from(List.of(DEPOT), TWO))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
