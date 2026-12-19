package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.plan.RouteShapes;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link RouteShapesStandIn} exists only under exactly {@code dev} or exactly {@code test}, and fails
 * every call as the road network being unreachable, so a route on {@code just dev} has no line until
 * #221, never a made-up one (ADR-187 decision 8).
 */
class RouteShapesStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(RouteShapesStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /** No profile, a deployment's own, and either stand-in profile beside it. */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoRouteShapesStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RouteShapes.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {StandInProfiles.DEV, StandInProfiles.TEST})
    void GivenOnlyAStandInProfile_WhenTheContextStarts_ThenTheRouteShapesStandInExists(String profile) {
        under(profile).run(context -> assertThat(context).hasNotFailed().hasSingleBean(RouteShapesStandIn.class));
    }

    @Test
    void GivenTwoPoints_WhenTheirLineIsAsked_ThenRoadNetworkUnavailableNamesTheTicketAndNoPoint() {
        List<GeoPoint> points = List.of(GeoPoint.of(31.25, 34.79), GeoPoint.of(31.26, 34.80));

        assertThatThrownBy(() -> new RouteShapesStandIn().along(points))
                .isInstanceOf(RoadNetworkUnavailable.class)
                .hasMessage(RouteShapesStandIn.NO_ROAD_NETWORK);
    }
}
