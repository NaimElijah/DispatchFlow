package com.dispatchflow.planning.adapter.out.optimizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.domain.SolveLimit;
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
 * {@link OptimizerConnection}: the core's {@code application.properties} gives the 30-second grace and
 * no base URL, an environment variable under its relaxed name sets either, as Compose does, and a
 * missing or refused value stops the start naming its key (ADR-051, ADR-151, #198).
 */
class OptimizerConnectionTest {

    private static final String LOCAL = "http://localhost:8000";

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
    void GivenTheCoresPropertiesAndABaseUrl_WhenBound_ThenACallWaitsItsLimitPlus30Seconds() throws IOException {
        OptimizerConnection connection =
                new OptimizerConnection(environmentWith(Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", LOCAL)));

        assertThat(connection.baseUrl()).isEqualTo(URI.create(LOCAL));
        assertThat(connection.timeoutFor(SolveLimit.DEFAULT_DAILY)).isEqualTo(Duration.ofSeconds(75));
    }

    @Test
    void GivenAGraceInMilliseconds_WhenBound_ThenItOutranksTheDefault() throws IOException {
        OptimizerConnection connection = new OptimizerConnection(environmentWith(
                Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", LOCAL, "DISPATCHFLOW_OPTIMIZER_GRACE", "250ms")));

        assertThat(connection.timeoutFor(SolveLimit.daily(Duration.ofSeconds(5))))
                .isEqualTo(Duration.ofMillis(5_250));
    }

    @Test
    void GivenABaseUrlWithATrailingSlash_WhenBound_ThenItIsDropped() throws IOException {
        OptimizerConnection connection = new OptimizerConnection(
                environmentWith(Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", "http://optimizer:8000/")));

        assertThat(connection.baseUrl()).isEqualTo(URI.create("http://optimizer:8000"));
    }

    @Test
    void GivenNoBaseUrl_WhenBound_ThenTheStartFailsNamingItsKey() {
        assertThatThrownBy(() -> new OptimizerConnection(environmentWith(Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OptimizerConnection.BASE_URL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "optimizer:8000", "ftp://optimizer", "http://", "not a url"})
    void GivenABaseUrlThatIsNoHttpUrl_WhenBound_ThenTheStartFailsNamingItsKey(String baseUrl) {
        assertThatThrownBy(() ->
                        new OptimizerConnection(environmentWith(Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", baseUrl))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OptimizerConnection.BASE_URL);
    }

    @Test
    void GivenAGraceWithNoUnit_WhenBound_ThenTheStartFailsRatherThanReadMilliseconds() {
        assertThatThrownBy(() -> new OptimizerConnection(environmentWith(
                        Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", LOCAL, "DISPATCHFLOW_OPTIMIZER_GRACE", "30"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OptimizerConnection.GRACE);
    }

    @Test
    void GivenANegativeGrace_WhenBound_ThenTheStartFailsNamingItsKey() {
        assertThatThrownBy(() -> new OptimizerConnection(environmentWith(
                        Map.of("DISPATCHFLOW_OPTIMIZER_BASEURL", LOCAL, "DISPATCHFLOW_OPTIMIZER_GRACE", "-1s"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(OptimizerConnection.GRACE);
    }
}
