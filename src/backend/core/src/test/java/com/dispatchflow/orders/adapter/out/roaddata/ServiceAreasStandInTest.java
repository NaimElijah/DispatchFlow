package com.dispatchflow.orders.adapter.out.roaddata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.web.security.ProcessEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link ServiceAreasStandIn} exists only under exactly {@code dev} or exactly {@code test}, and throws
 * until #208 or #209 builds the service area (ADR-187 decision 8).
 */
class ServiceAreasStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(ServiceAreasStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoServiceAreasStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ServiceAreas.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheServiceAreasStandInExists() {
        under(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ServiceAreasStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheServiceAreasStandInExists() {
        under(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ServiceAreasStandIn.class));
    }

    @Test
    void GivenTheServiceArea_WhenItIsRead_ThenTheReadThrowsNamingTheTickets() {
        assertThatThrownBy(() -> new ServiceAreasStandIn().current())
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("#208")
                .hasMessageContaining("#209");
    }
}
