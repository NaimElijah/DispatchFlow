package com.dispatchflow.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link SeedConfiguration}: in the running application the seed stand-ins win over the production
 * {@code FleetFactsService} and {@code OrdersForDateService}, so Planning reads the seeded register,
 * roster and orders before #210 and #211 build the real reads (#113). The same stand-ins serve
 * {@code just core-run}, through {@code TestcontainersConfiguration}.
 */
@IntegrationTest
class SeedConfigurationIT {

    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final DepotId THE_DEPOT = DepotId.of(UUID.fromString("11111111-1111-1111-1111-111111111111"));

    @Autowired
    private FleetFacts fleetFacts;

    @Autowired
    private OrdersForDate ordersForDate;

    @Test
    void GivenTheApplication_WhenFleetFactsReadsTheRegister_ThenItAnswersTheSeededDepot() {
        RegisterFacts register = fleetFacts.register();

        assertThat(register.depots()).hasSize(1);
        assertThat(register.depots().getFirst().depot()).isEqualTo(THE_DEPOT);
        assertThat(register.vehicles()).hasSize(5);
        assertThat(fleetFacts.rosterOn(A_DATE).drivers()).hasSize(5);
        assertThat(ordersForDate.uncancelledOn(A_DATE)).hasSize(20);
    }
}
