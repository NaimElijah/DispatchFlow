package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

class EsriPropertiesTest {

    private static final String KEY = "invented-test-key-0002";

    /**
     * An environment holding the committed {@code application.properties}, these file values over it,
     * and these environment variables above both, as the core reads them.
     */
    static StandardEnvironment environment(Map<String, Object> variables, Map<String, Object> overrides) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(committedProperties());
        environment.getPropertySources().addFirst(new MapPropertySource("overrides", new HashMap<>(overrides)));
        environment
                .getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        return environment;
    }

    private static ResourcePropertySource committedProperties() {
        try {
            return new ResourcePropertySource(new ClassPathResource("application.properties"));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    @Test
    void GivenDispatchflowEsriApiKeyInTheEnvironment_WhenBound_ThenTheKeyIsBound() {
        EsriProperties properties = new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_API_KEY", KEY), Map.of()));

        assertThat(properties.apiKey()).contains(KEY);
    }

    @Test
    void GivenTheKeyWithoutTheUnderscoreInApiKey_WhenBound_ThenTheKeyIsBoundToo() {
        EsriProperties properties = new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_APIKEY", KEY), Map.of()));

        assertThat(properties.apiKey()).contains(KEY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GivenABlankKey_WhenBound_ThenNoKeyIsSet(String blank) {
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
    void GivenTheCommittedProperties_WhenBound_ThenEsrisValuesAreBoundAndTheFakeHasNoAddress() {
        EsriProperties properties = new EsriProperties(environment(Map.of(), Map.of()));

        assertThat(properties.baseUrl().getScheme()).isEqualTo("https");
        assertThat(properties.fakeBaseUrl()).isEmpty();
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(properties.apiKey()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.test/x", "not a url", "/relative/path", "http:///path"})
    void GivenABaseUrlThatIsNoHttpUrlWithAHost_WhenBound_ThenStartupFailsNamingTheKey(String url) {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.BASE_URL, url));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.BASE_URL)
                .hasMessageNotContaining(url);
    }

    @Test
    void GivenAZeroReadTimeout_WhenBound_ThenStartupFailsNamingTheKey() {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.READ_TIMEOUT, "0s"));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.READ_TIMEOUT);
    }

    @Test
    void GivenTheFakesAddressSetByTheRun_WhenBound_ThenItIsBound() {
        String fake = "http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer";

        EsriProperties properties =
                new EsriProperties(environment(Map.of("DISPATCHFLOW_ESRI_FAKEBASEURL", fake), Map.of()));

        assertThat(properties.fakeBaseUrl())
                .hasValueSatisfying(url -> assertThat(url.toString()).isEqualTo(fake));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.test/x", "not a url", "http:///path"})
    void GivenAFakeUrlThatIsNoHttpUrlWithAHost_WhenBound_ThenStartupFailsNamingTheKey(String url) {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.FAKE_BASE_URL, url));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.FAKE_BASE_URL)
                .hasMessageNotContaining(url);
    }

    @Test
    void GivenAFakeUrlThatIsNoUri_WhenBound_ThenNeitherTheMessageNorItsCauseQuotesIt() {
        String url = "http://exa mple.test/x";
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.FAKE_BASE_URL, url));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(url)
                .cause()
                .isNotNull()
                .satisfies(cause -> assertThat(String.valueOf(cause)).doesNotContain("exa mple"));
    }

    @Test
    void GivenANegativeConnectTimeout_WhenBound_ThenStartupFailsNamingTheKey() {
        StandardEnvironment environment = environment(Map.of(), Map.of(EsriProperties.CONNECT_TIMEOUT, "-5s"));

        assertThatThrownBy(() -> new EsriProperties(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(EsriProperties.CONNECT_TIMEOUT);
    }
}
