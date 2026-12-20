package com.dispatchflow.orders.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriProperties;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

/**
 * Which geocoder the core calls, and each of the guards on it (ADR-139 decision 4, ADR-173 decision 4).
 * Every case runs under {@code dev} unless it names other profiles.
 */
class GeocoderPropertiesTest {

    private static final String KEY = "invented-test-key-0003";

    private static MockEnvironment environment(Map<String, String> values, String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        Map<String, String> all = new HashMap<>();
        all.put(EsriProperties.BASE_URL, "https://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer");
        all.put(EsriProperties.FAKE_BASE_URL, "http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer");
        all.put(EsriProperties.CONNECT_TIMEOUT, "5s");
        all.put(EsriProperties.READ_TIMEOUT, "10s");
        all.putAll(values);
        all.forEach(environment::setProperty);
        environment.setActiveProfiles(profiles.length == 0 ? new String[] {"dev"} : profiles);
        return environment;
    }

    private static GeocoderProperties started(MockEnvironment environment) {
        return new GeocoderProperties(environment, new EsriProperties(environment));
    }

    @Test
    void GivenFakeMode_WhenTheContextStarts_ThenNoKeyIsNeeded() {
        GeocoderProperties properties = started(environment(Map.of(GeocoderProperties.MODE, "fake")));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
        assertThat(properties.apiKey()).isNull();
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI_FAKE);
        assertThat(properties.baseUrl().toString()).startsWith("http://127.0.0.1:8089");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void GivenABlankMode_WhenTheContextStarts_ThenTheFakeIsUsed(String blank) {
        assertThat(started(environment(Map.of(GeocoderProperties.MODE, blank))).mode())
                .isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenNoMode_WhenTheContextStarts_ThenTheFakeIsUsed() {
        assertThat(started(environment(Map.of())).mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenAKeyInFakeMode_WhenTheContextStarts_ThenTheFakeIsStillCalled() {
        GeocoderProperties properties =
                started(environment(Map.of(GeocoderProperties.MODE, "fake", EsriProperties.API_KEY, KEY)));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
        assertThat(properties.apiKey()).isNull();
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI_FAKE);
    }

    @Test
    void GivenRealModeWithAKey_WhenTheContextStarts_ThenEsriIsCalledWithIt() {
        GeocoderProperties properties =
                started(environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY)));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.REAL);
        assertThat(properties.apiKey()).isEqualTo(KEY);
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI);
        assertThat(properties.baseUrl().getHost()).isEqualTo("geocode-api.arcgis.com");
        assertThat(properties.toString()).doesNotContain(KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GivenRealModeWithABlankKey_WhenTheContextStarts_ThenStartupFailsNamingTheVariable(String blank) {
        MockEnvironment environment =
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, blank));

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISPATCHFLOW_ESRI_API_KEY");
    }

    @Test
    void GivenRealModeWithNoKey_WhenTheContextStarts_ThenStartupFailsNamingTheVariable() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "real"));

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISPATCHFLOW_ESRI_API_KEY");
    }

    @Test
    void GivenRealModeWithABaseUrlThatIsNotHttps_WhenTheContextStarts_ThenStartupFailsNamingTheSetting() {
        MockEnvironment environment = environment(Map.of(
                GeocoderProperties.MODE, "real",
                EsriProperties.API_KEY, KEY,
                EsriProperties.BASE_URL, "http://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer"));

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.BASE_URL)
                .hasMessageNotContaining(KEY);
    }

    @Test
    void GivenTheTestProfileAndRealMode_WhenTheContextStarts_ThenItRefusesToStart() {
        MockEnvironment environment =
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY), "test");

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test profile")
                .hasMessageNotContaining(KEY);
    }

    @Test
    void GivenFakeModeAndNoActiveProfile_WhenTheContextStarts_ThenItRefusesToStart() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "fake"));
        environment.setActiveProfiles();

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GeocoderProperties.MODE)
                .hasMessageContaining("[]");
    }

    @Test
    void GivenFakeModeAndDevWithAnotherProfile_WhenTheContextStarts_ThenItRefusesToStart() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "fake"), "dev", "test");

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[dev, test]");
    }

    @Test
    void GivenFakeModeAndAProfileThatIsNoneOfTheFour_WhenTheContextStarts_ThenItRefusesToStart() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "fake"), "prod");

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[prod]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "test", "e2e", "schema-draft"})
    void GivenFakeModeAndEachOfDevTestE2eAndSchemaDraftAlone_WhenTheContextStarts_ThenItStarts(String profile) {
        assertThat(started(environment(Map.of(GeocoderProperties.MODE, "fake"), profile))
                        .mode())
                .isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenRealModeUnderDev_WhenTheContextStarts_ThenItStartsForTheDemo() {
        assertThat(started(environment(Map.of(GeocoderProperties.MODE, "REAL", EsriProperties.API_KEY, KEY)))
                        .mode())
                .isEqualTo(GeocoderProperties.Mode.REAL);
    }

    @Test
    void GivenAModeThatIsNeitherFakeNorReal_WhenTheContextStarts_ThenStartupFailsNamingTheKey() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "esri"));

        assertThatThrownBy(() -> started(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GeocoderProperties.MODE);
    }
}
