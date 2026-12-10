package com.dispatchflow.planning.adapter.out.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

/**
 * {@link BoundSolveConfiguration}: the core's {@code application.properties} gives the decided
 * defaults, an environment variable under its relaxed name outranks one, as Compose sets them, and a
 * missing, empty or refused value stops the start naming its key (ADR-187 decision 7).
 */
class BoundSolveConfigurationTest {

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
    void GivenTheCoresProperties_WhenBound_ThenTheyAreTheDecidedDefaults() throws IOException {
        SolveConfiguration configuration = new BoundSolveConfiguration(environmentWith(Map.of()));

        assertThat(configuration.values())
                .isEqualTo(new SolveConfiguration.Values(
                        new SolveConfiguration.Factor(BigDecimal.valueOf(5)),
                        new SolveConfiguration.Factor(BigDecimal.valueOf(5)),
                        Duration.ofMinutes(5),
                        false));
    }

    @Test
    void GivenEnvironmentVariables_WhenBound_ThenTheyOutrankTheDefaults() throws IOException {
        SolveConfiguration configuration = new BoundSolveConfiguration(environmentWith(Map.of(
                "DISPATCHFLOW_SOLVE_DOORWINDOWRATE", "3.5",
                "DISPATCHFLOW_SOLVE_LATENESSRATE", "4",
                "DISPATCHFLOW_SOLVE_MOVEDSTOPCOST", "90s",
                "DISPATCHFLOW_SOLVE_BREAKSRESERVED", "true")));

        assertThat(configuration.values())
                .isEqualTo(new SolveConfiguration.Values(
                        new SolveConfiguration.Factor(new BigDecimal("3.5")),
                        new SolveConfiguration.Factor(BigDecimal.valueOf(4)),
                        Duration.ofSeconds(90),
                        true));
    }

    @Test
    void GivenANegativeRate_WhenBound_ThenTheStartFailsNamingItsKey() {
        assertThatThrownBy(() ->
                        new BoundSolveConfiguration(environmentWith(Map.of("DISPATCHFLOW_SOLVE_LATENESSRATE", "-1"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(BoundSolveConfiguration.LATENESS_RATE);
    }

    @Test
    void GivenANegativeMovedStopCost_WhenBound_ThenTheStartFailsNamingItsKey() {
        assertThatThrownBy(() ->
                        new BoundSolveConfiguration(environmentWith(Map.of("DISPATCHFLOW_SOLVE_MOVEDSTOPCOST", "-1m"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(BoundSolveConfiguration.MOVED_STOP_COST);
    }

    @Test
    void GivenAMovedStopCostWithNoUnit_WhenBound_ThenTheStartFailsNamingItsKey() {
        // 5 meant as minutes, which Spring Boot would read as 5 milliseconds.
        assertThatThrownBy(() ->
                        new BoundSolveConfiguration(environmentWith(Map.of("DISPATCHFLOW_SOLVE_MOVEDSTOPCOST", "5"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(BoundSolveConfiguration.MOVED_STOP_COST)
                .hasMessageContaining("unit");
    }

    @Test
    void GivenAVariableSetEmpty_WhenBound_ThenTheStartFailsNamingItsKey() {
        // An empty variable hides the default, which is why the core's .env.example lists none set.
        assertThatThrownBy(() ->
                        new BoundSolveConfiguration(environmentWith(Map.of("DISPATCHFLOW_SOLVE_DOORWINDOWRATE", ""))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(BoundSolveConfiguration.DOOR_WINDOW_RATE);
    }

    @Test
    void GivenNoValueAnywhere_WhenBound_ThenTheStartFailsNamingTheFirstKey() {
        StandardEnvironment empty = new StandardEnvironment();
        empty.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        empty.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);

        assertThatThrownBy(() -> new BoundSolveConfiguration(empty))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(BoundSolveConfiguration.DOOR_WINDOW_RATE);
    }
}
