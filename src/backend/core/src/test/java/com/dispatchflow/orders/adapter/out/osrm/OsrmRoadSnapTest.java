package com.dispatchflow.orders.adapter.out.osrm;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.orders.application.port.out.customer.RoadSnapUnavailable;
import com.dispatchflow.shared.GeoPoint;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * OSRM's {@code nearest} service behind {@code RoadSnap}, against WireMock and no real OSRM
 * (ADR-085), through the HTTP client the core runs: the distance is the first waypoint's, a point
 * with no road near is far from one, the point is sent in the body and never in the URL (ADR-225), and
 * every failure is {@link RoadSnapUnavailable} with no point in its message, its cause or a log line
 * (NFR-19). An outage logs at WARN, since the next try may
 * work; an answer the adapter can't use logs at ERROR, since it needs someone to look.
 */
class OsrmRoadSnapTest {

    private static final GeoPoint POINT = GeoPoint.of(31.2518, 34.7913);
    private static final String NEAREST = "/nearest/v1/driving";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration SHORT_READ_TIMEOUT = Duration.ofMillis(200);

    @RegisterExtension
    static final WireMockExtension osrm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OsrmRoadSnap.class);

    private static OsrmRoadSnap roadSnap() {
        return new OsrmRoadSnap(URI.create(osrm.baseUrl()), CONNECT_TIMEOUT, OsrmRoadSnap.READ_TIMEOUT);
    }

    private static void stubOsrmAnswer(ResponseDefinitionBuilder response) {
        osrm.stubFor(post(urlEqualTo(NEAREST)).willReturn(response));
    }

    private static String answerWithDistance(String distance) {
        return """
                {"code": "Ok", "waypoints": [{"hint": "x", "distance": %s, "name": "", "location": [34.7914, 31.2519]}]}
                """.formatted(distance);
    }

    private static LoggedRequest sentRequest() {
        return osrm.getAllServeEvents().getFirst().getRequest();
    }

    @Test
    void GivenOsrmAnswers_WhenSnapping_ThenTheDistanceIsTheWaypointsDistance() {
        stubOsrmAnswer(okJson(answerWithDistance("12.5")));

        assertThat(roadSnap().metresToRoad(POINT)).isEqualTo(12.5);
        assertThat(sentRequest().getUrl()).isEqualTo(NEAREST);
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenAPoint_WhenSnapping_ThenTheAddressHoldsNoCoordinateAndTheBodyHoldsThePoint() {
        stubOsrmAnswer(okJson(answerWithDistance("3")));

        roadSnap().metresToRoad(POINT);

        assertThat(sentRequest().getUrl()).isEqualTo("/nearest/v1/driving");
        assertThat(sentRequest().getHeader("Content-Type")).startsWith("application/json");
        // OSRM takes longitude first.
        assertThat(sentRequest().getBodyAsString()).isEqualTo("{\"coordinates\":[[34.7913,31.2518]],\"number\":1}");
    }

    @Test
    void GivenABaseUrlWithATrailingSlash_WhenSnapping_ThenThePathHasOneSlash() {
        stubOsrmAnswer(okJson(answerWithDistance("0")));

        OsrmRoadSnap slashed =
                new OsrmRoadSnap(URI.create(osrm.baseUrl() + "/"), CONNECT_TIMEOUT, OsrmRoadSnap.READ_TIMEOUT);

        assertThat(slashed.metresToRoad(POINT)).isZero();
        assertThat(sentRequest().getUrl()).isEqualTo(NEAREST);
    }

    @Test
    void GivenAnAnswer_WhenSnapping_ThenNoCompressionIsAskedFor() {
        stubOsrmAnswer(okJson(answerWithDistance("3")));

        roadSnap().metresToRoad(POINT);

        String acceptEncoding =
                sentRequest().containsHeader("Accept-Encoding") ? sentRequest().getHeader("Accept-Encoding") : "";
        assertThat(acceptEncoding).doesNotContain("gzip");
    }

    @Test
    void GivenAPoint_WhenSnapping_ThenNoUpgradeToHttp2IsAskedFor() {
        stubOsrmAnswer(okJson(answerWithDistance("3")));

        roadSnap().metresToRoad(POINT);

        assertThat(sentRequest().containsHeader("Upgrade")).isFalse();
    }

    @Test
    void GivenNoRoadNearThePoint_WhenSnapping_ThenItIsFarFromAnyRoad() {
        stubOsrmAnswer(aResponse()
                .withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"code\": \"NoSegment\", \"message\": \"Could not find a matching segment\"}"));

        assertThat(roadSnap().metresToRoad(POINT)).isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(logs.events()).isEmpty();
    }

    @ParameterizedTest(name = "status {0}")
    @ValueSource(ints = {500, 502, 503})
    void GivenOsrmDown_WhenSnapping_ThenRoadSnapUnavailableLoggedAtWarnWithItsStatus(int status) {
        stubOsrmAnswer(aResponse().withStatus(status));

        assertUnavailableWithoutThePoint("status " + status);
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.WARN);
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry("reason", "status " + status)
                    .containsEntry("status", status);
            assertHoldsNoPoint(line);
        });
    }

    @Test
    void GivenNoConnection_WhenSnapping_ThenRoadSnapUnavailableLoggedAtWarn() {
        stubOsrmAnswer(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREACHABLE);
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.WARN);
            assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", OsrmRoadSnap.UNREACHABLE);
            assertHoldsNoPoint(line);
            assertHoldsNoHttpClientMessage(line);
        });
    }

    @Test
    void GivenASlowAnswer_WhenSnapping_ThenTheReadTimesOutAndRoadSnapIsUnavailable() {
        stubOsrmAnswer(okJson(answerWithDistance("3"))
                .withFixedDelay((int) SHORT_READ_TIMEOUT.multipliedBy(5).toMillis()));
        OsrmRoadSnap impatient = new OsrmRoadSnap(URI.create(osrm.baseUrl()), CONNECT_TIMEOUT, SHORT_READ_TIMEOUT);

        assertThatThrownBy(() -> impatient.metresToRoad(POINT))
                .isInstanceOf(RoadSnapUnavailable.class)
                .hasMessage(OsrmRoadSnap.UNREACHABLE);
        assertThat(logs.at(Level.WARN)).singleElement().satisfies(line -> {
            assertHoldsNoPoint(line);
            assertHoldsNoHttpClientMessage(line);
        });
    }

    @Test
    void GivenAValidAnswerOverTheMostBytes_WhenSnapping_ThenRoadSnapUnavailableLoggedAtError() {
        String padded = "{\"code\": \"Ok\", \"waypoints\": [{\"distance\": 3, \"name\": \""
                + "x".repeat(OsrmRoadSnap.MOST_BYTES) + "\"}]}";
        stubOsrmAnswer(okJson(padded));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
        assertThat(logs.at(Level.ERROR)).hasSize(1);
    }

    @Test
    void GivenARedirect_WhenSnapping_ThenItIsNotFollowed() {
        stubOsrmAnswer(aResponse().withStatus(302).withHeader("Location", osrm.baseUrl() + "/elsewhere"));
        osrm.stubFor(get(anyUrl()).atPriority(10).willReturn(okJson(answerWithDistance("3"))));

        assertThatThrownBy(() -> roadSnap().metresToRoad(POINT)).isInstanceOf(RoadSnapUnavailable.class);
        assertThat(osrm.getAllServeEvents()).hasSize(1);
        assertThat(sentRequest().getUrl()).isEqualTo(NEAREST);
    }

    @Test
    void GivenAnotherRefusal_WhenSnapping_ThenRoadSnapUnavailableLoggedAtErrorWithOsrmsCode() {
        stubOsrmAnswer(aResponse()
                .withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"code\": \"InvalidQuery\", \"message\": \"Query string malformed\"}"));

        assertUnavailableWithoutThePoint("osrm InvalidQuery");
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.ERROR);
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry("reason", "osrm InvalidQuery")
                    .containsEntry("status", 400)
                    .containsEntry("osrmCode", "InvalidQuery");
        });
    }

    @Test
    void GivenAnAnswerWithNoWaypoint_WhenSnapping_ThenRoadSnapUnavailable() {
        stubOsrmAnswer(okJson("{\"code\": \"Ok\", \"waypoints\": []}"));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
        assertThat(logs.at(Level.ERROR)).hasSize(1);
    }

    @Test
    void GivenANegativeDistance_WhenSnapping_ThenRoadSnapUnavailable() {
        stubOsrmAnswer(okJson(answerWithDistance("-1")));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
    }

    @Test
    void GivenADistanceTooLargeForADouble_WhenSnapping_ThenRoadSnapUnavailable() {
        stubOsrmAnswer(okJson(answerWithDistance("1e999")));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
        assertThat(logs.at(Level.ERROR)).hasSize(1);
    }

    @Test
    void GivenAnAnswerThatIsNotJson_WhenSnapping_ThenRoadSnapUnavailable() {
        stubOsrmAnswer(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "text/html")
                .withBody("<html>34.7913</html>"));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.ERROR);
            assertHoldsNoPoint(line);
        });
    }

    private static void assertUnavailableWithoutThePoint(String reason) {
        assertThatThrownBy(() -> roadSnap().metresToRoad(POINT))
                .isInstanceOf(RoadSnapUnavailable.class)
                .hasMessage(reason)
                .hasNoCause();
    }

    private static void assertHoldsNoPoint(ILoggingEvent line) {
        String everything = String.join(" ", CapturedLogs.textsOf(line));
        assertThat(everything).doesNotContain("34.79").doesNotContain("31.25");
    }

    /** The client's own message quotes the address it asked. */
    private static void assertHoldsNoHttpClientMessage(ILoggingEvent line) {
        assertThat(String.join(" ", CapturedLogs.textsOf(line))).doesNotContain(osrm.baseUrl());
    }
}
