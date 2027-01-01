package com.dispatchflow.orders.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

/**
 * Which geocoder the core calls, and each of the guards on it (ADR-139 decision 4, ADR-173 decision 4).
 * Every case runs under {@code dev} unless it sets other profiles, or none.
 */
class GeocoderPropertiesTest {

    private static final String KEY = "invented-test-key-0003";

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(GeocoderProperties.class);

    private static final String FAKE_URL = "http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer";

    /**
     * The committed {@code application.properties}, which sets no fake address, under these values.
     * A run that doesn't use the fake sets none.
     */
    private static MockEnvironment environment(Map<String, String> values, String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        try {
            environment
                    .getPropertySources()
                    .addLast(new ResourcePropertySource(new ClassPathResource("application.properties")));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        values.forEach(environment::setProperty);
        environment.setActiveProfiles(profiles.length == 0 ? new String[] {"dev"} : profiles);
        return environment;
    }

    /** As {@link #environment}, with the fake's address set, as each run that uses the fake sets it. */
    private static MockEnvironment environmentWithTheFake(Map<String, String> values, String... profiles) {
        Map<String, String> all = new HashMap<>(values);
        all.put(EsriProperties.FAKE_BASE_URL, FAKE_URL);
        return environment(all, profiles);
    }

    private static GeocoderProperties propertiesFrom(MockEnvironment environment) {
        return new GeocoderProperties(environment, new EsriProperties(environment));
    }

    @Test
    void GivenFakeMode_WhenBound_ThenNoKeyIsNeeded() {
        GeocoderProperties properties = propertiesFrom(environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake")));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
        assertThat(properties.apiKey()).isNull();
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI_FAKE);
        assertThat(properties.baseUrl().toString()).startsWith("http://127.0.0.1:8089");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void GivenABlankMode_WhenBound_ThenTheFakeIsUsed(String blank) {
        assertThat(propertiesFrom(environmentWithTheFake(Map.of(GeocoderProperties.MODE, blank)))
                        .mode())
                .isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenNoMode_WhenBound_ThenTheFakeIsUsed() {
        assertThat(propertiesFrom(environmentWithTheFake(Map.of())).mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenAKeyInFakeMode_WhenBound_ThenTheFakeIsStillCalled() {
        GeocoderProperties properties = propertiesFrom(
                environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake", EsriProperties.API_KEY, KEY)));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.FAKE);
        assertThat(properties.apiKey()).isNull();
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI_FAKE);
    }

    @Test
    void GivenRealModeWithAKey_WhenBound_ThenEsriIsCalledWithIt() {
        GeocoderProperties properties =
                propertiesFrom(environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY)));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.REAL);
        assertThat(properties.apiKey()).isEqualTo(KEY);
        assertThat(properties.provider()).isEqualTo(GeocoderProperties.ESRI);
        assertThat(properties.baseUrl().getHost()).isEqualTo("geocode-api.arcgis.com");
        assertThat(properties.toString()).doesNotContain(KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GivenRealModeWithABlankKey_WhenBound_ThenStartupFailsNamingTheVariable(String blank) {
        MockEnvironment environment =
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, blank));

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISPATCHFLOW_ESRI_API_KEY");
    }

    @Test
    void GivenRealModeWithNoKey_WhenBound_ThenStartupFailsNamingTheVariable() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "real"));

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISPATCHFLOW_ESRI_API_KEY");
    }

    @Test
    void GivenRealModeWithABaseUrlThatIsNotHttps_WhenBound_ThenStartupFailsNamingTheSetting() {
        MockEnvironment environment = environment(Map.of(
                GeocoderProperties.MODE, "real",
                EsriProperties.API_KEY, KEY,
                EsriProperties.BASE_URL, "http://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer"));

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.BASE_URL)
                .hasMessageNotContaining(KEY);
    }

    @Test
    void GivenTheTestProfileAndRealMode_WhenBound_ThenItRefusesToStart() {
        MockEnvironment environment =
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY), "test");

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test profile")
                .hasMessageNotContaining(KEY);
    }

    @Test
    void GivenFakeModeAndNoActiveProfile_WhenBound_ThenItRefusesToStart() {
        MockEnvironment environment = environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake"));
        environment.setActiveProfiles();

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GeocoderProperties.MODE)
                .hasMessageContaining("[]");
    }

    @Test
    void GivenFakeModeAndDevWithAnotherProfile_WhenBound_ThenItRefusesToStart() {
        MockEnvironment environment = environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake"), "dev", "test");

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[dev, test]");
    }

    @Test
    void GivenFakeModeAndAProfileThatIsNoneOfTheFour_WhenBound_ThenItRefusesToStart() {
        MockEnvironment environment = environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake"), "prod");

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[prod]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "test", "e2e", "schema-draft"})
    void GivenFakeModeAndEachOfDevTestE2eAndSchemaDraftAlone_WhenBound_ThenItStarts(String profile) {
        assertThat(propertiesFrom(environmentWithTheFake(Map.of(GeocoderProperties.MODE, "fake"), profile))
                        .mode())
                .isEqualTo(GeocoderProperties.Mode.FAKE);
    }

    @Test
    void GivenRealModeUnderDev_WhenBound_ThenItStartsForTheDemo() {
        assertThat(propertiesFrom(environment(Map.of(GeocoderProperties.MODE, "REAL", EsriProperties.API_KEY, KEY)))
                        .mode())
                .isEqualTo(GeocoderProperties.Mode.REAL);
    }

    @Test
    void GivenAModeThatIsNeitherFakeNorReal_WhenBound_ThenStartupFailsNamingTheKey() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "esri"));

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GeocoderProperties.MODE);
    }

    @Test
    void GivenRealModeUnderAProductionProfileWithNoFakeUrl_WhenBound_ThenItStarts() {
        GeocoderProperties properties = propertiesFrom(
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY), "prod"));

        assertThat(properties.mode()).isEqualTo(GeocoderProperties.Mode.REAL);
        assertThat(properties.baseUrl().getHost()).isEqualTo("geocode-api.arcgis.com");
    }

    @Test
    void GivenFakeModeWithNoFakeUrl_WhenBound_ThenStartupFailsNamingTheKey() {
        MockEnvironment environment = environment(Map.of(GeocoderProperties.MODE, "fake"));

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.FAKE_BASE_URL);
    }

    @Test
    void GivenRealModeUnderDevAndTest_WhenBound_ThenItRefusesToStart() {
        MockEnvironment environment =
                environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY), "dev", "test");

        assertThatThrownBy(() -> propertiesFrom(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test profile")
                .hasMessageNotContaining(KEY);
    }

    @Test
    void GivenRealModeWithAKey_WhenBound_ThenOneInfoLineNamesTheModeAndNothingElse() {
        propertiesFrom(environment(Map.of(GeocoderProperties.MODE, "real", EsriProperties.API_KEY, KEY), "prod"));

        assertThat(logs.at(Level.INFO)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsOnly(Map.entry("mode", "real"));
            assertThat(CapturedLogs.textsOf(line))
                    .allSatisfy(text -> assertThat(text).doesNotContain(KEY).doesNotContain("arcgis"));
        });
    }
}
