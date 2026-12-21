package com.dispatchflow.orders.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.orders.application.port.out.customer.RoadSnapUnavailable;
import com.dispatchflow.shared.GeoPoint;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * OSRM's {@code nearest} service behind {@code RoadSnap}, against {@link MockRestServiceServer} and
 * no real OSRM (ADR-085): the distance is the first waypoint's, a point with no road near is far
 * from one, and every failure is {@link RoadSnapUnavailable} with no point in its message, its
 * cause or a log line (NFR-19).
 */
class OsrmRoadSnapTest {

    private static final URI BASE = URI.create("http://osrm.test:5000");
    private static final GeoPoint POINT = GeoPoint.of(31.2518, 34.7913);
    private static final String NEAREST = "http://osrm.test:5000/nearest/v1/driving/34.7913,31.2518?number=1";

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OsrmRoadSnap.class);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer osrm =
            MockRestServiceServer.bindTo(builder).build();
    private final OsrmRoadSnap roadSnap = new OsrmRoadSnap(BASE, builder);

    private static String waypointAt(double distance) {
        return """
                {"code": "Ok", "waypoints": [{"hint": "x", "distance": %s, "name": "", "location": [34.7914, 31.2519]}]}
                """.formatted(distance);
    }

    @Test
    void GivenOsrmAnswers_WhenSnapping_ThenTheDistanceIsTheWaypointsDistance() {
        osrm.expect(requestTo(NEAREST))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(waypointAt(12.5), MediaType.APPLICATION_JSON));

        assertThat(roadSnap.metresToRoad(POINT)).isEqualTo(12.5);
        osrm.verify();
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenABaseUrlWithATrailingSlash_WhenSnapping_ThenThePathHasOneSlash() {
        RestClient.Builder slashed = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(slashed).build();
        server.expect(requestTo(NEAREST)).andRespond(withSuccess(waypointAt(0), MediaType.APPLICATION_JSON));

        assertThat(new OsrmRoadSnap(URI.create("http://osrm.test:5000/"), slashed).metresToRoad(POINT))
                .isZero();
        server.verify();
    }

    @Test
    void GivenNoRoadNearThePoint_WhenSnapping_ThenItIsFarFromAnyRoad() {
        osrm.expect(requestTo(NEAREST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\": \"NoSegment\", \"message\": \"Could not find a matching segment\"}"));

        assertThat(roadSnap.metresToRoad(POINT)).isEqualTo(Double.POSITIVE_INFINITY);
    }

    @Test
    void GivenOsrmDown_WhenSnapping_ThenRoadSnapUnavailableWithoutThePoint() {
        osrm.expect(requestTo(NEAREST)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertUnavailableWithoutThePoint("status 503");
        assertThat(logs.events()).singleElement().satisfies(OsrmRoadSnapTest::holdsNoPoint);
    }

    @Test
    void GivenNoConnection_WhenSnapping_ThenRoadSnapUnavailableWithoutThePoint() {
        osrm.expect(requestTo(NEAREST)).andRespond(withException(new IOException("refused: " + NEAREST)));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREACHABLE);
        assertThat(logs.events()).singleElement().satisfies(OsrmRoadSnapTest::holdsNoPoint);
    }

    @Test
    void GivenATimeout_WhenSnapping_ThenRoadSnapUnavailableWithoutThePoint() {
        osrm.expect(requestTo(NEAREST)).andRespond(withException(new SocketTimeoutException("timed out: " + NEAREST)));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREACHABLE);
    }

    @Test
    void GivenAnotherRefusal_WhenSnapping_ThenRoadSnapUnavailable() {
        osrm.expect(requestTo(NEAREST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\": \"InvalidQuery\", \"message\": \"Query string malformed\"}"));

        assertUnavailableWithoutThePoint("osrm InvalidQuery");
    }

    @Test
    void GivenAnAnswerWithNoWaypoint_WhenSnapping_ThenRoadSnapUnavailable() {
        osrm.expect(requestTo(NEAREST))
                .andRespond(withSuccess("{\"code\": \"Ok\", \"waypoints\": []}", MediaType.APPLICATION_JSON));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
    }

    @Test
    void GivenANegativeDistance_WhenSnapping_ThenRoadSnapUnavailable() {
        osrm.expect(requestTo(NEAREST)).andRespond(withSuccess(waypointAt(-1), MediaType.APPLICATION_JSON));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
    }

    @Test
    void GivenAnAnswerThatIsNotJson_WhenSnapping_ThenRoadSnapUnavailable() {
        osrm.expect(requestTo(NEAREST)).andRespond(withSuccess("<html>34.7913</html>", MediaType.TEXT_HTML));

        assertUnavailableWithoutThePoint(OsrmRoadSnap.UNREADABLE);
        assertThat(logs.events()).singleElement().satisfies(OsrmRoadSnapTest::holdsNoPoint);
    }

    private void assertUnavailableWithoutThePoint(String reason) {
        assertThatThrownBy(() -> roadSnap.metresToRoad(POINT))
                .isInstanceOf(RoadSnapUnavailable.class)
                .hasMessage(reason)
                .hasNoCause();
    }

    private static void holdsNoPoint(ILoggingEvent line) {
        String everything = String.join(" ", CapturedLogs.textsOf(line));
        assertThat(everything).doesNotContain("34.79").doesNotContain("31.25");
    }
}
