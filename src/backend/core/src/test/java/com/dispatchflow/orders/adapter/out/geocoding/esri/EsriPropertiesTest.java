package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class EsriPropertiesTest {

    private static final String KEY = "invented-test-key-0002";

    /** The committed defaults, as application.properties sets them. */
    static Map<String, Object> defaults() {
        Map<String, Object> values = new HashMap<>();
        values.put(EsriProperties.BASE_URL, "https://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer");
        values.put(EsriProperties.FAKE_BASE_URL, "http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer");
        values.put(EsriProperties.CONNECT_TIMEOUT, "5s");
        values.put(EsriProperties.READ_TIMEOUT, "10s");
        return values;
    }

    /**
     * An environment holding the defaults as the properties file sets them, these file values over
     * them, and these environment variables above both, as the core reads them.
     */
    static StandardEnvironment environment(Map<String, Object> variables, Map<String, Object> overrides) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        Map<String, Object> file = defaults();
        file.putAll(overrides);
        environment.getPropertySources().addLast(new MapPropertySource("application.properties", file));
        environment
                .getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        return environment;
    }

    @Test
    void GivenDispatchflowEsriApiKeyInTheEnvironment_WhenTheContextStarts_ThenTheKeyIsBound() {
        EsriProperties properties = new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_API_KEY", KEY), Map.of()));

        assertThat(properties.apiKey()).contains(KEY);
    }

    @Test
    void GivenTheKeyWithoutTheUnderscoreInApiKey_WhenTheContextStarts_ThenTheKeyIsBoundToo() {
        EsriProperties properties = new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_APIKEY", KEY), Map.of()));

        assertThat(properties.apiKey()).contains(KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GivenABlankKey_WhenTheContextStarts_ThenNoKeyIsSet(String blank) {
        EsriProperties properties =
                new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_API_KEY", blank), Map.of()));

        assertThat(properties.apiKey()).isEmpty();
    }

    @Test
    void GivenAKey_WhenThePropertiesArePrinted_ThenTheKeyIsHidden() {
        EsriProperties properties = new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_API_KEY", KEY), Map.of()));

        assertThat(properties.toString()).doesNotContain(KEY).contains("apiKey=[hidden]");
    }

    @Test
    void GivenTheDefaults_WhenTheContextStarts_ThenEveryValueIsBound() {
        EsriProperties properties = new EsriProperties(environment(Map.of(), Map.of()));

        assertThat(properties.baseUrl().getScheme()).isEqualTo("https");
        assertThat(properties.fakeBaseUrl())
                .isEqualTo(URI.create("http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer"));
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(properties.apiKey()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.test/x", "not a url", "/relative/path"})
    void GivenABaseUrlThatIsNoHttpUrlWithAHost_WhenTheContextStarts_ThenStartupFailsNamingTheKey(String url) {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.BASE_URL, url));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.BASE_URL)
                .hasMessageNotContaining(url);
    }

    @Test
    void GivenAZeroReadTimeout_WhenTheContextStarts_ThenStartupFailsNamingTheKey() {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.READ_TIMEOUT, "0s"));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.READ_TIMEOUT);
    }
}
