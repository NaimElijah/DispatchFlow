package com.dispatchflow.orders.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

/**
 * {@link RoadSnapConnection}: the core's {@code application.properties} gives OSRM no base URL, an
 * environment variable under its relaxed name sets it, as Compose does, and a missing or refused
 * value stops the start naming its key.
 */
class RoadSnapConnectionTest {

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
    void GivenTheVariable_WhenBound_ThenItIsTheBaseUrl() throws IOException {
        RoadSnapConnection connection =
                new RoadSnapConnection(environmentWith(Map.of("DISPATCHFLOW_OSRM_BASEURL", "http://osrm:5000")));

        assertThat(connection.baseUrl()).isEqualTo(URI.create("http://osrm:5000"));
    }

    @Test
    void GivenAnHttpsVariable_WhenBound_ThenItIsTheBaseUrl() throws IOException {
        RoadSnapConnection connection = new RoadSnapConnection(
                environmentWith(Map.of("DISPATCHFLOW_OSRM_BASEURL", "https://osrm.internal:5443")));

        assertThat(connection.baseUrl()).isEqualTo(URI.create("https://osrm.internal:5443"));
    }

    @Test
    void GivenTheCoresPropertiesAlone_WhenBound_ThenTheStartStopsNamingTheKey() {
        assertThatThrownBy(() -> new RoadSnapConnection(environmentWith(Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(RoadSnapConnection.BASE_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "osrm:5000", "ftp://osrm:5000", "http://", "http://osrm:5000/a b"})
    void GivenABaseUrlThatIsNoHttpUrlWithAHost_WhenBound_ThenTheStartStopsNamingTheKey(String baseUrl) {
        assertThatThrownBy(() -> new RoadSnapConnection(environmentWith(Map.of("DISPATCHFLOW_OSRM_BASEURL", baseUrl))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(RoadSnapConnection.BASE_URL);
    }
}
