package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

/**
 * {@link OsrmConnection}: the core's {@code application.properties} gives the 10-second timeout and no
 * base URL, an environment variable under its relaxed name sets either, as Compose does, and a missing
 * or refused value stops the start naming its key (#178).
 */
class OsrmConnectionTest {

    private static final String URL_VARIABLE = "DISPATCHFLOW_OSRM_BASEURL";
    private static final String TIMEOUT_VARIABLE = "DISPATCHFLOW_OSRM_TIMEOUT";
    private static final String LOCAL = "http://localhost:5000";

    /** The core's own properties, below an environment that holds the given variables. */
    private static StandardEnvironment environmentWith(Map<String, Object> variables) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment
                .getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
        environment
                .getPropertySources()
                .addLast(new ResourcePropertySource(new ClassPathResource("application.properties")));
        return environment;
    }

    @Test
    void GivenTheCoresPropertiesAndABaseUrl_WhenBound_ThenACallWaits10Seconds() throws IOException {
        OsrmConnection connection = new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, LOCAL)));

        assertThat(connection.baseUrl()).isEqualTo(URI.create(LOCAL));
        assertThat(connection.timeout()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void GivenATimeoutInMilliseconds_WhenBound_ThenItOutranksTheDefault() throws IOException {
        OsrmConnection connection =
                new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, LOCAL, TIMEOUT_VARIABLE, "250ms")));

        assertThat(connection.timeout()).isEqualTo(Duration.ofMillis(250));
    }

    @Test
    void GivenABaseUrlWithATrailingSlash_WhenBound_ThenItIsDropped() throws IOException {
        OsrmConnection connection = new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, "http://osrm:5000/")));

        assertThat(connection.baseUrl()).isEqualTo(URI.create("http://osrm:5000"));
    }

    @Test
    void GivenAnHttpsBaseUrl_WhenBound_ThenItIsKept() throws IOException {
        OsrmConnection connection =
                new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, "https://osrm.example.test")));

        assertThat(connection.baseUrl()).isEqualTo(URI.create("https://osrm.example.test"));
    }

    @Test
    void GivenNoBaseUrl_WhenBound_ThenTheStartFailsNamingItsKey() {
        assertThatThrownBy(() -> new OsrmConnection(environmentWith(Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OsrmConnection.BASE_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "osrm:5000", "ftp://osrm", "http://", "http:/osrm", "not a url"})
    void GivenABaseUrlThatIsNoHttpUrl_WhenBound_ThenTheStartFailsNamingItsKey(String baseUrl) {
        assertThatThrownBy(() -> new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, baseUrl))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OsrmConnection.BASE_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "10", "0s", "-1s"})
    void GivenATimeoutThatIsEmptyUnitlessOrNotPositive_WhenBound_ThenTheStartFailsNamingItsKey(String timeout) {
        assertThatThrownBy(() ->
                        new OsrmConnection(environmentWith(Map.of(URL_VARIABLE, LOCAL, TIMEOUT_VARIABLE, timeout))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OsrmConnection.TIMEOUT);
    }
}
