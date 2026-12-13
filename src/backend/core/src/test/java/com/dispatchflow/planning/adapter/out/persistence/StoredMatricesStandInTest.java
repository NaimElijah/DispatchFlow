package com.dispatchflow.planning.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link StoredMatricesStandIn} exists only under exactly {@code dev} or exactly {@code test}, keeps
 * nothing and finds nothing, so every daily solve builds its matrix until #191 (ADR-187 decision 8).
 */
class StoredMatricesStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(StoredMatricesStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoStoredMatricesStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(StoredMatrices.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheStoredMatricesStandInExists() {
        under(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(StoredMatricesStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheStoredMatricesStandInExists() {
        under(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(StoredMatricesStandIn.class));
    }

    @Test
    void GivenAStoredMatrix_WhenItIsLookedUp_ThenNoneIsFound() {
        StoredMatricesStandIn standIn = new StoredMatricesStandIn();
        PlanId plan = PlanId.of(new UUID(0, 1));
        List<GeoPoint> locations = List.of(GeoPoint.of(31.25, 34.79));
        standIn.store(plan, JobId.of(new UUID(0, 2)), new TravelMatrix(locations, List.of(0), List.of(0)));

        assertThat(standIn.of(plan)).isEmpty();
        assertThat(standIn.matching(plan, locations)).isEmpty();
        assertThat(standIn.dropLocationsDatedBefore(DeliveryDate.of(LocalDate.of(2027, 6, 15))))
                .isZero();
    }
}
