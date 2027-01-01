package com.dispatchflow.planning.adapter.out.sse;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.planning.application.port.out.LiveUpdates;
import com.dispatchflow.web.security.ProcessEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link LiveUpdatesStandIn} exists only where the stand-in session does, under exactly {@code dev}
 * or exactly {@code test}, so a deployment that still lacks #193's adapter fails at startup instead
 * of dropping its messages (#184, ADR-140 decision 10).
 */
class LiveUpdatesStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(LiveUpdatesStandIn.class);

    private ApplicationContextRunner runnerWithProfiles(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoLiveUpdatesStandInExists(String profiles) {
        runnerWithProfiles(profiles)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(LiveUpdates.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheLiveUpdatesStandInExists() {
        runnerWithProfiles(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LiveUpdatesStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheLiveUpdatesStandInExists() {
        runnerWithProfiles(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LiveUpdatesStandIn.class));
    }
}
