package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.hebrewRow;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.row;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Match;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Miss;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Unavailable;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.matching.StringValuePattern;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The measurement's checks before a run, and its loop against WireMock, so its first run is never
 * the paid one.
 */
class MatchRateRunTest {

    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";

    private static final String FOUND = """
            {"spatialReference": {"wkid": 4326},
             "candidates": [
               {"location": {"x": 34.5, "y": 31.5}, "score": 100,
                "attributes": {"Score": 100, "Addr_type": "PointAddress"}}]}
            """;

    private static final String NOT_FOUND = """
            {"spatialReference": {"wkid": 4326}, "candidates": []}
            """;

    @RegisterExtension
    static final WireMockExtension esri = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    private static EsriClient client() {
        return new EsriClient(
                URI.create(esri.baseUrl() + SERVER_PATH), "invented-key", Duration.ofSeconds(2), Duration.ofSeconds(5));
    }

    private static StringValuePattern containingEncoded(String word) {
        return containing(URLEncoder.encode(word, StandardCharsets.UTF_8));
    }

    private static int countRequests() {
        return esri.getAllServeEvents().size();
    }

    @Test
    void GivenAMatchAMissAndAFailure_WhenRun_ThenEachRowIsAskedOnceAndKeepsItsOwnAnswer() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .withRequestBody(containingEncoded("ראשון"))
                .willReturn(okJson(FOUND)));
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .withRequestBody(containingEncoded("שני"))
                .willReturn(okJson(NOT_FOUND)));
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .withRequestBody(containingEncoded("שלישי"))
                .willReturn(aResponse().withStatus(503)));
        List<Row> rows = List.of(
                row("BS-901", "רחוב ראשון 1, עיר הדוגמה", "he"),
                row("BS-902", "רחוב שני 1, עיר הדוגמה", "he"),
                row("BS-903", "רחוב שלישי 1, עיר הדוגמה", "he"));

        List<Measured> measured = MatchRateRun.ask(client(), rows, soFar -> {});

        assertThat(measured).extracting(Measured::row).isEqualTo(rows);
        assertThat(measured.get(0).answer()).isInstanceOf(Match.class);
        assertThat(measured.get(1).answer()).isInstanceOf(Miss.class);
        assertThat(measured.get(2).answer()).isInstanceOf(Unavailable.class);
        assertThat(countRequests()).isEqualTo(3);
    }

    /** A paid answer is lost if the laptop sleeps or the run is stopped before anything is written. */
    @Test
    void GivenARun_WhenEachAnswerComes_ThenEverythingSoFarIsHandedOver() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION)).willReturn(okJson(FOUND)));
        List<Integer> handedOver = new ArrayList<>();

        MatchRateRun.ask(client(), rows(3), soFar -> handedOver.add(soFar.size()));

        assertThat(handedOver).containsExactly(1, 2, 3);
    }

    @Test
    void GivenFiveFailuresInARow_WhenRun_ThenTheRunStopsWithTheLastOneHandedOverToo() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .willReturn(okJson("{\"error\": {\"code\": 498}}")));
        List<Integer> handedOver = new ArrayList<>();

        List<Measured> measured = MatchRateRun.ask(client(), rows(8), soFar -> handedOver.add(soFar.size()));

        assertThat(measured).hasSize(5);
        assertThat(handedOver).containsExactly(1, 2, 3, 4, 5);
        assertThat(countRequests()).isEqualTo(5);
    }

    /** A miss is an answer: only a row Esri didn't answer counts towards the stop. */
    @Test
    void GivenMoreThanFiveMissesInARow_WhenRun_ThenEveryRowIsAsked() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION)).willReturn(okJson(NOT_FOUND)));

        assertThat(MatchRateRun.ask(client(), rows(8), soFar -> {})).hasSize(8);
    }

    @Test
    void GivenTwoCandidates_WhenRun_ThenTheSecondIsKeptForTheReport() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION)).willReturn(okJson("""
                {"spatialReference": {"wkid": 4326},
                 "candidates": [
                   {"location": {"x": 34.5, "y": 31.5}, "score": 100,
                    "attributes": {"Score": 100, "Addr_type": "PointAddress"}},
                   {"location": {"x": 34.5, "y": 31.6}, "score": 92,
                    "attributes": {"Score": 92, "Addr_type": "PointAddress"}}]}
                """)));

        Match match = (Match)
                MatchRateRun.ask(client(), rows(1), soFar -> {}).getFirst().answer();

        assertThat(match.second())
                .hasValueSatisfying(second -> assertThat(second.scoreGap()).isEqualTo(8));
    }

    @Test
    void GivenFailuresWithAnAnswerBetweenThem_WhenRun_ThenEveryRowIsAsked() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .willReturn(aResponse().withStatus(503)));
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + EsriClient.OPERATION))
                .withRequestBody(containingEncoded("אמצע"))
                .willReturn(okJson(FOUND)));
        List<Row> rows = new ArrayList<>(rows(8));
        rows.set(4, row("BS-999", "רחוב אמצע 1, עיר הדוגמה", "he"));

        assertThat(MatchRateRun.ask(client(), rows, soFar -> {})).hasSize(8);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer",
                "http://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer",
                "https://geocode-api.arcgis.com.example.org/arcgis/rest/services/World/GeocodeServer"
            })
    void GivenAnAddressThatIsNotEsrisOwn_WhenChecked_ThenTheRunIsRefused(String baseUrl) {
        assertThatIllegalStateException().isThrownBy(() -> MatchRateRun.requireEsri(URI.create(baseUrl)));
    }

    @Test
    void GivenTheCommittedAddressOfEsri_WhenChecked_ThenTheRunMayStart() {
        URI committed = new EsriProperties(EsriPropertiesTest.environment(Map.of(), Map.of())).baseUrl();

        assertThatCode(() -> MatchRateRun.requireEsri(committed)).doesNotThrowAnyException();
    }

    /** A key pasted from a chat can carry a hidden mark. The JDK would quote the whole key in its refusal. */
    @ParameterizedTest
    @ValueSource(strings = {"invented-key\u200F", "invented key", "\ninvented-key", "invented-key # שלי"})
    void GivenAKeyWithACharacterNoKeyHas_WhenChecked_ThenItIsRefusedAndNotNamed(String key) {
        assertThatIllegalStateException()
                .isThrownBy(() -> MatchRateRun.requireUsableKey(key))
                .withMessageContaining("DISPATCHFLOW_ESRI_API_KEY")
                .withMessageNotContaining("invented");
    }

    @Test
    void GivenAKeyOfVisibleAscii_WhenChecked_ThenTheRunMayStart() {
        assertThatCode(() -> MatchRateRun.requireUsableKey("AAPTx-invented_key.0123456789"))
                .doesNotThrowAnyException();
    }

    @Test
    void GivenAReportOfAnotherDay_WhenChecked_ThenTheRunIsRefused(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("esri-2026-01-02.md"), "already paid for");

        assertThatIllegalStateException()
                .isThrownBy(() -> MatchRateRun.requireNoReport(folder))
                .withMessageContaining("already paid for");
    }

    @Test
    void GivenNoReport_WhenChecked_ThenTheRunMayStart(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("notes.md"), "no report");

        assertThatCode(() -> MatchRateRun.requireNoReport(folder)).doesNotThrowAnyException();
    }

    private static List<Row> rows(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(number -> hebrewRow("BS-90" + number))
                .toList();
    }
}
