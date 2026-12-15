package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelTimes;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link TravelTimesStandIn} exists only under exactly {@code dev} or exactly {@code test}, and fails
 * every call as the road network being unreachable, so a solve on {@code just dev} fails with that
 * reason until #178 (ADR-187 decision 8).
 */
class TravelTimesStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(TravelTimesStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoTravelTimesStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(TravelTimes.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheTravelTimesStandInExists() {
        under(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(TravelTimesStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheTravelTimesStandInExists() {
        under(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(TravelTimesStandIn.class));
    }

    @Test
    void GivenAnyPoints_WhenBetweenIsAsked_ThenRoadNetworkUnavailable() {
        TravelTimesStandIn standIn = new TravelTimesStandIn();
        List<GeoPoint> points = List.of(GeoPoint.of(31.25, 34.79));

        assertThatThrownBy(() -> standIn.between(points)).isInstanceOf(RoadNetworkUnavailable.class);
        assertThatThrownBy(() -> standIn.from(points, points)).isInstanceOf(RoadNetworkUnavailable.class);
    }
}
