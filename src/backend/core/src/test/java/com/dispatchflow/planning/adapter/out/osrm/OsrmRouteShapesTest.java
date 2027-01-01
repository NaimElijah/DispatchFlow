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
import ch.qos.logback.classic.LoggerContext;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShape;
import com.dispatchflow.shared.GeoPoint;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Planning's route-shape adapter against a stub OSRM on loopback (#221): the call it makes, the line
 * it reads, and what it makes of each refusal and broken answer, none of which may name a point
 * (NFR-19). {@link OsrmTravelTimesTest} covers the transport's failures, which the two share through
 * {@link OsrmClient}. No Spring context and no database.
 */
class OsrmRouteShapesTest {

    private static final GeoPoint DEPOT = GeoPoint.of(31.25, 34.79);
    private static final GeoPoint STOP = GeoPoint.of(31.25, 34.8);
    private static final GeoPoint BACK = GeoPoint.of(31.262, 34.8);

    /** Pieces of the points and the call, which no message and no log line may hold. */
    private static final List<String> PLACES = List.of("31.25", "34.79", "31.262", "/route/");

    /** The route's address, which holds no point (ADR-225). */
    private static final String ROUTE_PATH = "/route/v1/driving";

    /** The three points, longitude first, and the options, in OSRM's own names. */
    private static final String THREE_POINTS_BODY = """
            {"coordinates":[[34.79,31.25],[34.8,31.25],[34.8,31.262]],
             "overview":"full","geometries":"polyline6","steps":false,"skip_waypoints":true,
             "continue_straight":false}""";

    /** The three points' line, as {@link PolylineDecoderTest} decodes it. */
    private static final String LINE = "_djrz@_fljaA?_pR_mV?";

    @RegisterExtension
    static final WireMockExtension osrm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OsrmClient.class);

    private static OsrmRouteShapes adapter(String baseUrl) {
        return new OsrmRouteShapes(new OsrmClient(new OsrmConnection(new MockEnvironment()
                .withProperty(OsrmConnection.BASE_URL, baseUrl)
                .withProperty(OsrmConnection.TIMEOUT, "10s"))));
    }

    private static OsrmRouteShapes adapter() {
        return adapter("http://127.0.0.1:" + osrm.getPort());
    }

    private static void answerRoute(ResponseDefinitionBuilder response) {
        osrm.stubFor(post(anyUrl()).willReturn(response));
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
                .hasNoCause();
        assertThat(logs.events()).hasSize(1);
        assertThat(logs.at(level)).singleElement().satisfies(event -> {
            Map<String, Object> fields = CapturedLogs.keyValues(event);
            assertThat(fields).containsEntry("reason", reason).containsEntry("osrmService", "route");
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
            assertThat(CapturedLogs.textsOf(event))
                    .allSatisfy(text -> assertThat(text).doesNotContain(PLACES));
        });
    }

    @Test
    void GivenThreeWaypoints_WhenAlong_ThenOnePostWithThemInItsBodyNoneInItsAddressAndTheDecodedLine() {
        answerRoute(okJson("{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"" + LINE + "\",\"distance\":2283.3}]}"));

        RouteShape shape = adapter().along(List.of(DEPOT, STOP, BACK));

        assertThat(shape.line()).containsExactly(DEPOT, STOP, BACK);
        osrm.verify(
                1,
                postRequestedFor(urlEqualTo(ROUTE_PATH))
                        .withHeader("Content-Type", containing("application/json"))
                        .withRequestBody(equalToJson(THREE_POINTS_BODY)));
        osrm.verify(1, anyRequestedFor(anyUrl()));
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenTwoRoutesInTheAnswer_WhenAlong_ThenTheFirstOsrmsBest() {
        answerRoute(okJson("{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"" + LINE + "\"},{\"geometry\":\"??\"}]}"));

        assertThat(adapter().along(List.of(DEPOT, BACK)).line()).containsExactly(DEPOT, STOP, BACK);
    }

    @ParameterizedTest
    @MethodSource("fewerThanTwo")
    void GivenFewerThanTwoWaypoints_WhenAlong_ThenRefusedAsTheCallersMistakeWithNoCall(List<GeoPoint> waypoints) {
        assertThatThrownBy(() -> adapter().along(waypoints))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a route's line needs at least 2 waypoints, but got " + waypoints.size());
        osrm.verify(0, anyRequestedFor(anyUrl()));
    }

    static Stream<List<GeoPoint>> fewerThanTwo() {
        return Stream.of(List.of(), List.of(DEPOT));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.argumentSet(
                        "no route between the points",
                        "{\"code\":\"NoRoute\",\"message\":\"Impossible route between points\"}",
                        "OSRM answered 400 NoRoute"),
                Arguments.argumentSet(
                        "no road near a point, whose message names it",
                        "{\"code\":\"NoSegment\",\"message\":\"Could not find a matching segment for coordinate 34.79,31.25\"}",
                        "OSRM answered 400 NoSegment"));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void GivenOsrmAnswersNoRoute_WhenAlong_ThenRoadNetworkUnavailableWithTheCodeOnly(String body, String reason) {
        answerRoute(aResponse()
                .withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody(body));

        Throwable thrown = catchThrowable(() -> adapter().along(List.of(DEPOT, BACK)));

        // A refusal asks someone to look at the points or the network, so it is an ERROR.
        assertUnavailable(thrown, reason, Level.ERROR, 400, reason.substring(reason.lastIndexOf(' ') + 1));
    }

    static Stream<Arguments> answersWithNoLine() {
        return Stream.of(
                Arguments.argumentSet("no route", "{\"code\":\"Ok\",\"routes\":[]}", "Ok"),
                Arguments.argumentSet("no routes at all", "{\"code\":\"Ok\"}", "Ok"),
                Arguments.argumentSet("a route that is null", "{\"code\":\"Ok\",\"routes\":[null]}", "Ok"),
                Arguments.argumentSet("a route with no line", "{\"code\":\"Ok\",\"routes\":[{}]}", "Ok"),
                Arguments.argumentSet("a line of no point", "{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"\"}]}", "Ok"),
                Arguments.argumentSet(
                        "a line of one point", "{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"_djrz@_fljaA\"}]}", "Ok"),
                Arguments.argumentSet(
                        "a line that is no polyline",
                        "{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"_djrz@ 34.79\"}]}",
                        "Ok"),
                Arguments.argumentSet(
                        "a line of another type, which isn't read at all",
                        "{\"code\":\"Ok\",\"routes\":[{\"geometry\":[34.79]}]}",
                        null),
                Arguments.argumentSet(
                        "an answer past the limit", "{\"code\":\"Ok\"}" + " ".repeat(OsrmClient.MOST_BYTES), null));
    }

    @ParameterizedTest
    @MethodSource("answersWithNoLine")
    void GivenAnAnswerWithNoLineToRead_WhenAlong_ThenRoadNetworkUnavailable(String body, @Nullable String osrmCode) {
        answerRoute(okJson(body));

        Throwable thrown = catchThrowable(() -> adapter().along(List.of(DEPOT, BACK)));

        assertUnavailable(thrown, OsrmRouteShapes.UNREADABLE, Level.ERROR, 200, osrmCode);
    }

    @Test
    void GivenALineThatIsNoPolyline_WhenAlong_ThenTheLogHoldsTheFailuresOwnType() {
        answerRoute(okJson("{\"code\":\"Ok\",\"routes\":[{\"geometry\":\"_djrz@\"}]}"));

        catchThrowable(() -> adapter().along(List.of(DEPOT, BACK)));

        assertThat(CapturedLogs.textsOf(logs.events().getFirst()))
                .anyMatch(text -> text.contains(IllegalArgumentException.class.getSimpleName()));
    }

    @Test
    void GivenARefusal_WhenItsLineIsWrittenAsJson_ThenItNamesTheServiceTheStatusAndTheCode() {
        answerRoute(aResponse().withStatus(400).withBody("{\"code\":\"NoRoute\"}"));
        catchThrowable(() -> adapter().along(List.of(DEPOT, BACK)));

        // Through Spring Boot's own encoder, which loses a whole line when one of its fields has a name the
        // line already uses, as every line of a named application does "service".
        LoggerContext context = new LoggerContext();
        context.putObject(
                Environment.class.getName(),
                new MockEnvironment().withProperty("spring.application.name", "dispatchflow-core"));
        StructuredLogEncoder encoder = new StructuredLogEncoder();
        encoder.setContext(context);
        encoder.setFormat("ecs");
        encoder.start();
        JsonNode line =
                JsonMapper.shared().readTree(encoder.encode(logs.events().getFirst()));

        assertThat(line.path("osrmService").asString()).isEqualTo("route");
        assertThat(line.path("status").asInt()).isEqualTo(400);
        assertThat(line.path("osrmCode").asString()).isEqualTo("NoRoute");
    }

    @Test
    void GivenARouteOfTheAnswer_WhenPrinted_ThenItHidesItsLine() {
        OsrmRouteShapes.Answer answer = new OsrmRouteShapes.Answer("Ok", List.of(new OsrmRouteShapes.Route(LINE)));

        assertThat(answer).asString().doesNotContain(LINE);
    }

    @Test
    void GivenOsrmIsDown_WhenAlong_ThenRoadNetworkUnavailableNamingNoPoint() {
        // Port 1 is closed on loopback, so the connection is refused at once.
        Throwable thrown = catchThrowable(() -> adapter("http://127.0.0.1:1").along(List.of(DEPOT, BACK)));

        assertUnavailable(thrown, OsrmClient.UNREACHABLE, Level.WARN, null, null);
    }
}
