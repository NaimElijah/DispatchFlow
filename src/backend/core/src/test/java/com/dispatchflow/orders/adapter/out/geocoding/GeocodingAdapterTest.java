package com.dispatchflow.orders.adapter.out.geocoding;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mock.env.MockEnvironment;

/**
 * The adapter with an in-memory cache and WireMock as the fake Esri, with answers written by hand
 * with invented values (ADR-200).
 */
class GeocodingAdapterTest {

    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";
    private static final Instant NOW = Instant.parse("2026-12-20T08:00:00Z");
    private static final String FIXTURE = "הרצל 30 דירה 4 קוד כניסה 1234 אופקים";
    private static final String CUT = "הרצל 30 אופקים";
    private static final String KEY = "invented-test-key-0004";

    private static final String ONE_POINT_ADDRESS = """
            {"spatialReference": {"wkid": 4326, "latestWkid": 4326},
             "candidates": [{"location": {"x": 34.5, "y": 31.5}, "score": 99.1,
                             "attributes": {"Score": 99.1, "Addr_type": "PointAddress"}}]}
            """;

    @RegisterExtension
    static final WireMockExtension esri = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    /** Esri in real mode, which needs https: WireMock's own certificate, trusted for these tests alone. */
    @RegisterExtension
    static final WireMockExtension realEsri = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().dynamicHttpsPort().bindAddress("127.0.0.1"))
            .build();

    private final InMemoryCache cache = new InMemoryCache();

    private GeocodingAdapter adapter() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty(EsriProperties.BASE_URL, "https://geocode-api.arcgis.com" + SERVER_PATH);
        environment.setProperty(EsriProperties.FAKE_BASE_URL, esri.baseUrl() + SERVER_PATH);
        environment.setProperty(EsriProperties.CONNECT_TIMEOUT, "2s");
        environment.setProperty(EsriProperties.READ_TIMEOUT, "2s");
        environment.setProperty(GeocoderProperties.MODE, "fake");
        environment.setActiveProfiles("test");
        EsriProperties esriProperties = new EsriProperties(environment);
        return new GeocodingAdapter(
                cache,
                new FixedClock(NOW, LocalDate.of(2026, 12, 20)),
                new GeocoderProperties(environment, esriProperties),
                esriProperties);
    }

    /** The adapter with a key set in fake mode, which must still send none. */
    private GeocodingAdapter fakeAdapterWithAKey() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty(EsriProperties.BASE_URL, "https://geocode-api.arcgis.com" + SERVER_PATH);
        environment.setProperty(EsriProperties.FAKE_BASE_URL, esri.baseUrl() + SERVER_PATH);
        environment.setProperty(EsriProperties.API_KEY, KEY);
        environment.setProperty(EsriProperties.CONNECT_TIMEOUT, "2s");
        environment.setProperty(EsriProperties.READ_TIMEOUT, "2s");
        environment.setProperty(GeocoderProperties.MODE, "fake");
        environment.setActiveProfiles("test");
        EsriProperties esriProperties = new EsriProperties(environment);
        return new GeocodingAdapter(
                cache,
                new FixedClock(NOW, LocalDate.of(2026, 12, 20)),
                new GeocoderProperties(environment, esriProperties),
                esriProperties);
    }

    /**
     * The adapter in real mode under a production profile, its Esri the https WireMock. The client's
     * HTTP client takes the default TLS context when it is built, so that context trusts WireMock's
     * certificate only while the adapter is built, and is put back after.
     */
    private GeocodingAdapter realAdapter() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty(
                EsriProperties.BASE_URL,
                "https://127.0.0.1:" + realEsri.getRuntimeInfo().getHttpsPort() + SERVER_PATH);
        environment.setProperty(EsriProperties.API_KEY, KEY);
        environment.setProperty(EsriProperties.CONNECT_TIMEOUT, "2s");
        environment.setProperty(EsriProperties.READ_TIMEOUT, "2s");
        environment.setProperty(GeocoderProperties.MODE, "real");
        environment.setActiveProfiles("prod");
        EsriProperties esriProperties = new EsriProperties(environment);
        GeocoderProperties geocoder = new GeocoderProperties(environment, esriProperties);
        try {
            SSLContext usual = SSLContext.getDefault();
            SSLContext.setDefault(trustingWireMock());
            try {
                return new GeocodingAdapter(
                        cache, new FixedClock(NOW, LocalDate.of(2026, 12, 20)), geocoder, esriProperties);
            } finally {
                SSLContext.setDefault(usual);
            }
        } catch (GeneralSecurityException failed) {
            throw new IllegalStateException("No TLS context for the https WireMock", failed);
        }
    }

    /**
     * A TLS context that trusts any certificate, for WireMock's self-signed one, which names no host.
     * An extended trust manager checks the host itself, so this one skips that too.
     */
    private static SSLContext trustingWireMock() throws GeneralSecurityException {
        TrustManager trustAll = new X509ExtendedTrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) {}

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {}

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {}

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {trustAll}, new SecureRandom());
        return context;
    }

    private static NormalizedAddress address(String typed) {
        return NormalizedAddress.of(Address.of(typed));
    }

    private static void answer(String body) {
        esri.stubFor(
                post(urlPathEqualTo(SERVER_PATH + "/findAddressCandidates")).willReturn(okJson(body)));
    }

    private static String sentSingleLine() {
        String body = esri.getAllServeEvents().getFirst().getRequest().getBodyAsString();
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals("SingleLine")) {
                return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("No SingleLine in the form");
    }

    @Test
    void GivenTheApartmentAndDoorCodeFixture_WhenLookingUp_ThenThePostBodyHoldsOnlyTheCutText() {
        answer(ONE_POINT_ADDRESS);

        adapter().lookUp(address(FIXTURE));

        assertThat(sentSingleLine()).isEqualTo(CUT);
        assertThat(URLDecoder.decode(
                        esri.getAllServeEvents().getFirst().getRequest().getBodyAsString(), StandardCharsets.UTF_8))
                .doesNotContain("1234")
                .doesNotContain("דירה")
                .doesNotContain("קוד");
    }

    @Test
    void GivenTheApartmentAndDoorCodeFixture_WhenLookingUp_ThenTheCacheIsAskedForTheCutText() {
        answer(ONE_POINT_ADDRESS);

        adapter().lookUp(address(FIXTURE));

        assertThat(cache.asked).containsExactly(CUT);
        assertThat(cache.rows).containsOnlyKeys(CUT + "|" + GeocoderProperties.ESRI_FAKE);
    }

    @Test
    void GivenAMiss_WhenLookingUp_ThenEsrisAnswerIsReturnedAndKeptWithItsTypeAndScore() {
        answer(ONE_POINT_ADDRESS);

        Optional<GeocodeMatch> found = adapter().lookUp(address(FIXTURE));

        assertThat(found).contains(new GeocodeMatch(GeoPoint.of(31.5, 34.5), MatchQuality.EXACT));
        ProviderAnswer kept = cache.rows.get(CUT + "|" + GeocoderProperties.ESRI_FAKE);
        assertThat(kept.answerType()).isEqualTo("PointAddress");
        assertThat(kept.answerScore()).isEqualTo(99.1);
        assertThat(cache.storedAt).containsExactly(NOW);
    }

    @Test
    void GivenACachedAddress_WhenLookingUp_ThenEsriIsNotAsked() {
        cache.rows.put(
                CUT + "|" + GeocoderProperties.ESRI_FAKE,
                new ProviderAnswer(
                        new GeocodeMatch(GeoPoint.of(31.4, 34.4), MatchQuality.PARTIAL), "StreetName", 95.0));

        Optional<GeocodeMatch> found = adapter().lookUp(address(FIXTURE));

        assertThat(found).contains(new GeocodeMatch(GeoPoint.of(31.4, 34.4), MatchQuality.PARTIAL));
        assertThat(esri.getAllServeEvents()).isEmpty();
        assertThat(cache.usedAt).containsExactly(NOW);
    }

    @Test
    void GivenNoCandidate_WhenLookingUp_ThenNoMatchAndNothingIsKept() {
        answer("{\"spatialReference\": {\"wkid\": 4326}, \"candidates\": []}");

        assertThat(adapter().lookUp(address(FIXTURE))).isEmpty();
        assertThat(cache.rows).isEmpty();
    }

    @Test
    void GivenEsriDown_WhenLookingUp_ThenGeocoderUnavailableAndNothingIsKept() {
        esri.stubFor(post(urlPathEqualTo(SERVER_PATH + "/findAddressCandidates"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> adapter().lookUp(address(FIXTURE))).isInstanceOf(GeocoderUnavailable.class);
        assertThat(cache.rows).isEmpty();
    }

    @Test
    void GivenAnAddressOfDoorDetailsAlone_WhenLookingUp_ThenNoMatchWithoutTheCacheOrEsri() {
        assertThat(adapter().lookUp(address("דירה 4 קומה 2"))).isEmpty();
        assertThat(cache.asked).isEmpty();
        assertThat(esri.getAllServeEvents()).isEmpty();
    }

    @Test
    void GivenRealMode_WhenLookingUp_ThenTheCacheIsAskedUnderEsriNotTheFake() {
        realEsri.stubFor(
                post(urlPathEqualTo(SERVER_PATH + "/findAddressCandidates")).willReturn(okJson(ONE_POINT_ADDRESS)));

        realAdapter().lookUp(address(FIXTURE));

        assertThat(cache.providers).containsOnly(GeocoderProperties.ESRI);
        assertThat(cache.rows).containsOnlyKeys(CUT + "|" + GeocoderProperties.ESRI);
    }

    @Test
    void GivenRealMode_WhenLookingUp_ThenTheBearerKeyIsSent() {
        realEsri.stubFor(
                post(urlPathEqualTo(SERVER_PATH + "/findAddressCandidates")).willReturn(okJson(ONE_POINT_ADDRESS)));

        realAdapter().lookUp(address(FIXTURE));

        assertThat(realEsri.getAllServeEvents().getFirst().getRequest().getHeader("Authorization"))
                .isEqualTo("Bearer " + KEY);
    }

    @Test
    void GivenFakeModeWithAKeySet_WhenLookingUp_ThenNoAuthorizationHeaderReachesTheFake() {
        answer(ONE_POINT_ADDRESS);

        fakeAdapterWithAKey().lookUp(address(FIXTURE));

        assertThat(esri.getAllServeEvents().getFirst().getRequest().containsHeader("Authorization"))
                .isFalse();
    }

    @Test
    void GivenTheCachesRetention_WhenAsked_ThenItIsNotBuiltYet() {
        assertThatThrownBy(() -> adapter().forgetUnusedSince(NOW))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("To Be Implemented.");
    }

    /** The cache port in memory, recording what it was asked. */
    private static final class InMemoryCache implements GeocodeCache {

        private final Map<String, ProviderAnswer> rows = new HashMap<>();
        private final List<String> asked = new ArrayList<>();
        private final List<String> providers = new ArrayList<>();
        private final List<Instant> usedAt = new ArrayList<>();
        private final List<Instant> storedAt = new ArrayList<>();

        @Override
        public Optional<GeocodeMatch> find(GeocodeQuery query, String provider, Instant at) {
            asked.add(query.text());
            providers.add(provider);
            ProviderAnswer row = rows.get(query.text() + "|" + provider);
            if (row == null) {
                return Optional.empty();
            }
            usedAt.add(at);
            return Optional.of(row.match());
        }

        @Override
        public void store(GeocodeQuery query, String provider, ProviderAnswer answer, Instant fetchedAt) {
            rows.putIfAbsent(query.text() + "|" + provider, answer);
            storedAt.add(fetchedAt);
        }
    }
}
