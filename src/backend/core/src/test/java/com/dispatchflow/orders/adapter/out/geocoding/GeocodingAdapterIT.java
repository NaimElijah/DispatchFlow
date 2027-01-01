package com.dispatchflow.orders.adapter.out.geocoding;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriProperties;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.application.FixedClock;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;

/**
 * The geocoding adapter through the real {@code JpaGeocodeCache} and PostgreSQL, called as the core
 * calls it, outside any transaction (ADR-129, ADR-204), with WireMock as Esri: answers written by hand
 * with invented values (ADR-200). The context's own adapter points at a closed port, so each test
 * builds one at this class's WireMock. Each test uses an invented address of its own, so the shared
 * database holds no clash.
 */
@IntegrationTest
class GeocodingAdapterIT {

    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";
    private static final String OPERATION = SERVER_PATH + "/findAddressCandidates";
    private static final Instant FETCHED = Instant.parse("2026-12-20T08:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-21T09:30:00Z");
    private static final String KEY = "invented-test-key-0005";

    private static final String ONE_POINT_ADDRESS = """
            {"spatialReference": {"wkid": 4326, "latestWkid": 4326},
             "candidates": [{"location": {"x": 34.79, "y": 31.25}, "score": 99.1,
                             "attributes": {"Score": 99.1, "Addr_type": "PointAddress"}}]}
            """;

    /** Esri: the fake mode's on plain http, and the real mode's on https, which that mode demands. */
    @RegisterExtension
    static final WireMockExtension esri = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().dynamicHttpsPort().bindAddress("127.0.0.1"))
            .build();

    @Autowired
    private GeocodeCache cache;

    @Autowired
    private JdbcClient jdbc;

    private static String inventedAddress() {
        return "רחוב הדוגמה " + UUID.randomUUID().toString().replace("-", "") + " באר שבע";
    }

    private static NormalizedAddress address(String text) {
        return NormalizedAddress.of(Address.of(text));
    }

    private static void stubEsriAnswer(ResponseDefinitionBuilder response) {
        esri.stubFor(post(urlPathEqualTo(OPERATION)).willReturn(response));
    }

    private static MockEnvironment environment(String mode, String profile) {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty(
                EsriProperties.BASE_URL,
                "https://127.0.0.1:" + esri.getRuntimeInfo().getHttpsPort() + SERVER_PATH);
        environment.setProperty(EsriProperties.FAKE_BASE_URL, esri.baseUrl() + SERVER_PATH);
        environment.setProperty(EsriProperties.API_KEY, KEY);
        environment.setProperty(EsriProperties.CONNECT_TIMEOUT, "2s");
        environment.setProperty(EsriProperties.READ_TIMEOUT, "5s");
        environment.setProperty(GeocoderProperties.MODE, mode);
        environment.setActiveProfiles(profile);
        return environment;
    }

    private GeocodingAdapter adapter(MockEnvironment environment) {
        EsriProperties esriProperties = new EsriProperties(environment);
        GeocoderProperties geocoder = new GeocoderProperties(environment, esriProperties);
        return TrustingWireMock.build(() ->
                new GeocodingAdapter(cache, new FixedClock(NOW, LocalDate.of(2026, 12, 21)), geocoder, esriProperties));
    }

    private GeocodingAdapter fakeAdapter() {
        return adapter(environment("fake", "test"));
    }

    private GeocodingAdapter realAdapter() {
        return adapter(environment("real", "prod"));
    }

    private List<Map<String, Object>> cacheRowsFor(String text) {
        return jdbc.sql("SELECT * FROM orders.geocode_cache WHERE address_norm = ?")
                .param(address(text).text())
                .query()
                .listOfRows();
    }

    @Test
    void GivenACachedAddress_WhenLookingUp_ThenEsriIsNotCalledAndLastUseMoves() {
        String text = inventedAddress();
        GeoPoint stored = GeoPoint.of(31.24, 34.78);
        cache.store(
                new GeocodeQuery(address(text).text()),
                GeocoderProperties.ESRI_FAKE,
                new ProviderAnswer(new GeocodeMatch(stored, MatchQuality.PARTIAL), "StreetName", 95.0),
                FETCHED);

        assertThat(fakeAdapter().lookUp(address(text))).contains(new GeocodeMatch(stored, MatchQuality.PARTIAL));
        assertThat(esri.getAllServeEvents()).isEmpty();
        assertThat(((Timestamp) cacheRowsFor(text).getFirst().get("last_used_at")).toInstant())
                .isEqualTo(NOW);
    }

    @Test
    void GivenAMiss_WhenLookingUp_ThenTheMatchIsCachedWithEsrisAnswerTypeAndScore() {
        String text = inventedAddress();
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        assertThat(fakeAdapter().lookUp(address(text)))
                .contains(new GeocodeMatch(GeoPoint.of(31.25, 34.79), MatchQuality.EXACT));
        assertThat(cacheRowsFor(text))
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("provider", GeocoderProperties.ESRI_FAKE)
                        .containsEntry("quality", "EXACT")
                        .containsEntry("answer_type", "PointAddress")
                        .containsEntry("answer_score", 99.1));
    }

    @Test
    void GivenEsriDown_WhenLookingUp_ThenNothingIsCached() {
        String text = inventedAddress();
        stubEsriAnswer(aResponse().withStatus(503));

        assertThatThrownBy(() -> fakeAdapter().lookUp(address(text))).isInstanceOf(GeocoderUnavailable.class);
        assertThat(cacheRowsFor(text)).isEmpty();
    }

    @Test
    void GivenEsriRefusesAnExpiredKey_WhenLookingUp_ThenNothingIsCached() {
        String text = inventedAddress();
        stubEsriAnswer(okJson("{\"error\": {\"code\": 498, \"message\": \"Invalid Token\", \"details\": []}}"));

        assertThatThrownBy(() -> realAdapter().lookUp(address(text)))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("esri 498");
        assertThat(cacheRowsFor(text)).isEmpty();
    }

    @Test
    void GivenAnAnswerCachedFromTheFake_WhenLookingUpWithTheRealEsri_ThenEsriIsCalled() {
        String text = inventedAddress();
        cache.store(
                new GeocodeQuery(address(text).text()),
                GeocoderProperties.ESRI_FAKE,
                new ProviderAnswer(
                        new GeocodeMatch(GeoPoint.of(31.24, 34.78), MatchQuality.PARTIAL), "StreetName", 95.0),
                FETCHED);
        stubEsriAnswer(okJson(ONE_POINT_ADDRESS));

        assertThat(realAdapter().lookUp(address(text)))
                .contains(new GeocodeMatch(GeoPoint.of(31.25, 34.79), MatchQuality.EXACT));
        assertThat(esri.getAllServeEvents()).hasSize(1);
        assertThat(cacheRowsFor(text))
                .extracting(row -> row.get("provider"))
                .containsExactlyInAnyOrder(GeocoderProperties.ESRI_FAKE, GeocoderProperties.ESRI);
    }
}
