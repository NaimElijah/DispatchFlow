package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The client against WireMock, with answers written by hand, with invented values, in the shapes
 * the recorded calls showed. No answer of Esri's own is here (ADR-200).
 */
class EsriClientTest {

    private static final String KEY = "invented-test-key-0001";
    private static final String TEXT = "רחוב הדוגמה 1 עיר הדוגמה";
    private static final GeocodeQuery QUERY = new GeocodeQuery(TEXT);
    private static final String FIRST_WORD = TEXT.split(" ")[0];
    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";
    /** Long enough for a cold JVM's first call, so no request lands late in the next test's journal. */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    /** The forced-timeout test's alone, which waits this long for an answer delayed past it. */
    private static final Duration SHORT_READ_TIMEOUT = Duration.ofMillis(300);

    private static final String ONE_POINT_ADDRESS = """
            {"spatialReference": {"wkid": 4326, "latestWkid": 4326},
             "candidates": [
               {"address": "רחוב הדוגמה 1, עיר הדוגמה",
                "location": {"x": 34.5, "y": 31.5},
                "score": 99.1,
                "attributes": {"Score": 99.1, "Addr_type": "PointAddress"},
                "extent": {"xmin": 34.499, "ymin": 31.499, "xmax": 34.501, "ymax": 31.501}}]}
            """;

    @RegisterExtension
    static final WireMockExtension esri = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(EsriClient.class);

    private static EsriClient client() {
        return new EsriClient(URI.create(esri.baseUrl() + SERVER_PATH), KEY, Duration.ofSeconds(2), READ_TIMEOUT);
    }

    private static EsriClient clientThatTimesOutSoon() {
        return new EsriClient(URI.create(esri.baseUrl() + SERVER_PATH), KEY, Duration.ofSeconds(2), SHORT_READ_TIMEOUT);
    }

    private static void stubEsriAnswer(ResponseDefinitionBuilder response) {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION)).willReturn(response));
    }

    private static LoggedRequest sentRequest() {
        return esri.getAllServeEvents().getFirst().getRequest();
    }

    private static Map<String, String> formFieldsOf(LoggedRequest request) {
        return Arrays.stream(request.getBodyAsString().split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(
                        pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }

    @Test
    void GivenALookUp_WhenSent_ThenItIsAPostWithAFormBodyAndTheUrlHasNoQueryString() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        client().lookUp(QUERY);

        LoggedRequest request = sentRequest();
        assertThat(request.getMethod().getName()).isEqualTo("POST");
        assertThat(request.getUrl()).isEqualTo(SERVER_PATH + EsriClient.OPERATION);
        assertThat(request.getHeader("Content-Type")).startsWith("application/x-www-form-urlencoded");
    }

    @Test
    void GivenALookUp_WhenSent_ThenTheAuthorizationHeaderCarriesTheKeyAsABearer() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        client().lookUp(QUERY);

        assertThat(sentRequest().getHeader("Authorization")).isEqualTo("Bearer " + KEY);
        assertThat(formFieldsOf(sentRequest())).doesNotContainKey("token");
    }

    @Test
    void GivenALookUp_WhenSent_ThenTheFormCarriesForStorageTwoLocationsAndOnlyTheNormalizedText() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        client().lookUp(QUERY);

        assertThat(formFieldsOf(sentRequest()))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "SingleLine", TEXT,
                        "sourceCountry", "ISR",
                        "outFields", "Addr_type,Score",
                        "maxLocations", "2",
                        "forStorage", "true",
                        "f", "json"));
    }

    @Test
    void GivenTheFakeWithNoKey_WhenSent_ThenNoAuthorizationHeaderGoes() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));
        EsriClient fake =
                new EsriClient(URI.create(esri.baseUrl() + SERVER_PATH), null, Duration.ofSeconds(2), READ_TIMEOUT);

        fake.lookUp(QUERY);

        assertThat(sentRequest().containsHeader("Authorization")).isFalse();
    }

    @Test
    void GivenAPointAddressAnswer_WhenLookingUp_ThenTheMatchIsExactWithEsrisAnswerTypeAndScore() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        Optional<ProviderAnswer> found = client().lookUp(QUERY);

        assertThat(found).hasValueSatisfying(answer -> {
            assertThat(answer.match().quality()).isEqualTo(MatchQuality.EXACT);
            assertThat(answer.match().coordinates().latitude()).isEqualTo(31.5);
            assertThat(answer.match().coordinates().longitude()).isEqualTo(34.5);
            assertThat(answer.answerType()).isEqualTo("PointAddress");
            assertThat(answer.answerScore()).isEqualTo(99.1);
        });
    }

    @Test
    void GivenNoCandidate_WhenLookingUp_ThenNoMatchAndNoLine() {
        stubEsriAnswer(okJson("{\"spatialReference\": {\"wkid\": 4326, \"latestWkid\": 4326}, \"candidates\": []}"));

        assertThat(client().lookUp(QUERY)).isEmpty();
        assertThat(logs.events()).isEmpty();
    }

    @Test
    void
            GivenAForcedTimeout_WhenLookingUp_ThenGeocoderUnavailableAndNeitherTheCapturedLogNorTheExceptionTextHoldsTheKeyOrTheAddress() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS)
                .withFixedDelay((int) SHORT_READ_TIMEOUT.multipliedBy(4).toMillis()));

        assertThatThrownBy(() -> clientThatTimesOutSoon().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(EsriClient.TIMEOUT);
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(
                        line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", EsriClient.TIMEOUT));
        assertNoLineHoldsTheKeyOrTheAddress();
    }

    @Test
    void GivenA403_WhenLookingUp_ThenGeocoderUnavailableLoggedAtErrorWithEsrisCodeOnly() {
        stubEsriAnswer(aResponse()
                .withStatus(403)
                .withHeader("Content-Type", "application/json")
                .withBody(
                        "{\"error\": {\"code\": 403, \"message\": \"You do not have permissions\", \"details\": []}}"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("esri 403");
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsOnly(
                                Map.entry("reason", "esri 403"), Map.entry("status", 403), Map.entry("esriCode", 403)));
        assertNoLineHoldsTheKeyOrTheAddress();
    }

    @Test
    void GivenA200WithAnErrorBody_WhenLookingUp_ThenGeocoderUnavailableLoggedAtErrorWithEsrisCodeOnly() {
        stubEsriAnswer(okJson("{\"error\": {\"code\": 498, \"details\": [], \"message\": \"Invalid Token\"}}"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("esri 498");
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsOnly(
                                Map.entry("reason", "esri 498"), Map.entry("status", 200), Map.entry("esriCode", 498)));
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 502, 503})
    void GivenEsriBusyOrDown_WhenLookingUp_ThenGeocoderUnavailableLoggedAtWarn(int status) {
        stubEsriAnswer(aResponse().withStatus(status));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("status " + status);
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("status", status));
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 503})
    void GivenEsriBusyOrDownWithAPageLargerThanTheCap_WhenLookingUp_ThenItIsBusyOrDownNotUnreadable(int status) {
        stubEsriAnswer(
                aResponse().withStatus(status).withBody("<html>" + " ".repeat(EsriClient.MOST_BYTES) + "</html>"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("status " + status);
        assertThat(logs.at(Level.ERROR)).isEmpty();
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("status", status));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not json",
                "[]",
                "{\"candidates\": []}",
                "{\"spatialReference\": {\"wkid\": 2039}, \"candidates\": []}",
                "{\"spatialReference\": {\"wkid\": 4326}}",
                "{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": [{\"location\": {\"x\": 34.5}, \"score\": 99,"
                        + " \"attributes\": {\"Addr_type\": \"PointAddress\"}}]}",
                "{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": [{\"location\": {\"x\": 34.5, \"y\": 31.5},"
                        + " \"score\": 99, \"attributes\": {}}]}",
                "{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": [{\"location\": {\"x\": 34.5, \"y\": 31.5},"
                        + " \"attributes\": {\"Addr_type\": \"PointAddress\"}}]}",
                "{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": [{\"location\": {\"y\": 31.5}, \"score\": 99,"
                        + " \"attributes\": {\"Addr_type\": \"PointAddress\"}}]}"
            })
    void GivenAMalformedBody_WhenLookingUp_ThenGeocoderUnavailableLoggedAtError(String body) {
        stubEsriAnswer(okJson(body));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(EsriClient.UNREADABLE);
        assertThat(logs.at(Level.ERROR)).hasSize(1);
        assertNoLineHoldsTheKeyOrTheAddress();
    }

    @ParameterizedTest(name = "x {0}, y {1}")
    @CsvSource({"181, 31.5", "-181, 31.5", "34.5, 91", "34.5, -91"})
    void GivenAPointOutOfRange_WhenLookingUp_ThenGeocoderUnavailableLoggedAtError(String x, String y) {
        stubEsriAnswer(okJson("{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": [{\"location\": {\"x\": " + x
                + ", \"y\": " + y + "}, \"score\": 99, \"attributes\": {\"Addr_type\": \"PointAddress\"}}]}"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(EsriClient.UNREADABLE);
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line ->
                        assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", EsriClient.UNREADABLE));
    }

    @Test
    void GivenAnAnswerLargerThanTheCap_WhenLookingUp_ThenGeocoderUnavailableLoggedAtError() {
        // A valid answer, padded past the cap: without the cap it would map to a match.
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS + " ".repeat(EsriClient.MOST_BYTES)));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(EsriClient.UNREADABLE);
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line ->
                        assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", EsriClient.UNREADABLE));
    }

    @Test
    void GivenALookUp_WhenSent_ThenNoCompressedAnswerIsAskedFor() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        client().lookUp(QUERY);

        assertThat(sentRequest().getHeader("Accept-Encoding"))
                .satisfiesAnyOf(
                        encoding -> assertThat(encoding).isNull(),
                        encoding -> assertThat(encoding).doesNotContain("gzip").doesNotContain("deflate"));
    }

    @Test
    void GivenA404WithAnHtmlBody_WhenLookingUp_ThenGeocoderUnavailableLoggedAtErrorWithItsStatus() {
        stubEsriAnswer(aResponse()
                .withStatus(404)
                .withHeader("Content-Type", "text/html")
                .withBody("<html><body>Not Found</body></html>"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("status 404");
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("status", 404));
    }

    @Test
    void GivenAWebMercatorWkidWithAWgs84LatestWkid_WhenLookingUp_ThenTheAnswerIsReadAsWgs84() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS.replace(
                "\"wkid\": 4326, \"latestWkid\": 4326", "\"wkid\": 102100, \"latestWkid\": 4326")));

        assertThat(client().lookUp(QUERY)).hasValueSatisfying(answer -> {
            assertThat(answer.match().coordinates().latitude()).isEqualTo(31.5);
            assertThat(answer.match().coordinates().longitude()).isEqualTo(34.5);
        });
    }

    @Test
    void GivenAMalformedAnswerThatQuotesTheAddress_WhenLookingUp_ThenNeitherTheLogNorTheExceptionHoldsIt() {
        // An unquoted word is a token the parser names in its message, so a raw cause would quote it.
        stubEsriAnswer(okJson("{\"candidates\": " + TEXT + "}"));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .satisfies(thrown -> assertThat(String.valueOf(thrown)).doesNotContain(FIRST_WORD));
        assertThat(logs.events())
                .isNotEmpty()
                .allSatisfy(line -> assertThat(CapturedLogs.textsOf(line))
                        .allSatisfy(text -> assertThat(text).doesNotContain(FIRST_WORD)));
    }

    @Test
    void GivenADroppedConnection_WhenLookingUp_ThenGeocoderUnavailableAsUnreachable() {
        stubEsriAnswer(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));

        assertThatThrownBy(() -> client().lookUp(QUERY))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(EsriClient.UNREACHABLE);
        assertNoLineHoldsTheKeyOrTheAddress();
    }

    @Test
    void GivenAnAddressOver200CharactersOnceNormalized_WhenLookingUp_ThenEsriIsNotAsked() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        assertThat(client().lookUp(new GeocodeQuery("א".repeat(EsriClient.MOST_CHARACTERS + 1))))
                .isEmpty();
        assertThat(esri.getAllServeEvents()).isEmpty();
    }

    @Test
    void GivenAnAddressOfExactly200Characters_WhenLookingUp_ThenEsriIsAsked() {
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        client().lookUp(new GeocodeQuery("א".repeat(EsriClient.MOST_CHARACTERS)));

        assertThat(esri.getAllServeEvents()).hasSize(1);
    }

    @Test
    void GivenAnyFailure_WhenLookingUp_ThenNeitherTheKeyNorTheAddressIsInTheErrorOrTheOutput() {
        List<ResponseDefinitionBuilder> failures = List.of(
                aResponse().withStatus(401).withBody("{\"error\": {\"code\": 499, \"message\": \"" + TEXT + "\"}}"),
                aResponse().withStatus(500).withBody(TEXT),
                okJson("{\"broken\": \"" + TEXT),
                aResponse().withFault(Fault.MALFORMED_RESPONSE_CHUNK));
        for (ResponseDefinitionBuilder failure : failures) {
            esri.resetAll();
            stubEsriAnswer(failure);

            assertThatThrownBy(() -> client().lookUp(QUERY))
                    .isInstanceOf(GeocoderUnavailable.class)
                    .satisfies(thrown -> {
                        assertThat(thrown.getMessage()).doesNotContain(TEXT).doesNotContain(KEY);
                        assertThat(thrown.getCause()).isNull();
                    });
        }
        assertNoLineHoldsTheKeyOrTheAddress();
    }

    @Test
    void GivenARedirect_WhenLookingUp_ThenItIsNotFollowed() {
        stubEsriAnswer(aResponse().withStatus(302).withHeader("Location", esri.baseUrl() + "/elsewhere"));
        esri.stubFor(post(anyUrl()).atPriority(10).willReturn(okJson(ONE_POINT_ADDRESS)));

        assertThatThrownBy(() -> client().lookUp(QUERY)).isInstanceOf(GeocoderUnavailable.class);
        assertThat(esri.getAllServeEvents()).hasSize(1);
        assertThat(sentRequest().getUrl()).isEqualTo(SERVER_PATH + EsriClient.OPERATION);
    }

    private void assertNoLineHoldsTheKeyOrTheAddress() {
        for (ILoggingEvent line : logs.events()) {
            assertThat(CapturedLogs.textsOf(line))
                    .allSatisfy(text -> assertThat(text).doesNotContain(TEXT).doesNotContain(KEY));
        }
    }
}
