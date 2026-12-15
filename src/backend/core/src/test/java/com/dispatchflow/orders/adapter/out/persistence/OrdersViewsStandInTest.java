package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link OrdersViewsStandIn} exists only under exactly {@code dev} or exactly {@code test}, and every
 * read throws until #196 builds the views (ADR-187 decision 8).
 */
class OrdersViewsStandInTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(OrdersViewsStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoOrdersViewsStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(OrdersViews.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheOrdersViewsStandInExists() {
        under(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(OrdersViewsStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheOrdersViewsStandInExists() {
        under(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(OrdersViewsStandIn.class));
    }

    @Test
    void GivenADate_WhenItsOrdersAreRead_ThenTheReadThrowsNamingTheTicket() {
        assertThatThrownBy(() -> new OrdersViewsStandIn().uncancelledOn(DeliveryDate.of(LocalDate.of(2027, 6, 15))))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("#196");
    }
}
