package com.dispatchflow.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.orders.domain.ServiceArea;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link SeedConfiguration}: in the running application the seed stand-in wins over the production
 * {@code FleetFactsService}, so Planning reads the seeded register and roster before #210 builds the
 * real reads (#113). The same stand-in serves {@code just core-run}, through {@code
 * TestcontainersConfiguration}. The seeded depot is checked against the service area here, since
 * nothing else checks a seeded value against it (#168).
 */
@IntegrationTest
class SeedConfigurationIT {

    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final DepotId THE_DEPOT = DepotId.of(UUID.fromString("11111111-1111-1111-1111-111111111111"));

    @Autowired
    private FleetFacts fleetFacts;

    @Autowired
    private ServiceAreas serviceAreas;

    @Test
    void GivenTheApplication_WhenFleetsFactsAreRead_ThenTheSeedStandInAnswers() {
        RegisterFacts register = fleetFacts.register();

        assertThat(register.depots()).hasSize(1);
        assertThat(register.depots().getFirst().depot()).isEqualTo(THE_DEPOT);
        assertThat(register.vehicles()).hasSize(5);
        assertThat(fleetFacts.rosterOn(A_DATE).drivers()).hasSize(5);
    }

    @Test
    void GivenTheApplication_WhenTheSeededDepotIsRead_ThenItLiesInsideTheServiceArea() {
        ServiceArea area = serviceAreas.current();

        assertThat(fleetFacts.register().depots().getFirst().location())
                .hasValueSatisfying(location -> assertThat(area.contains(location))
                        .as("the seeded depot is inside the service area")
                        .isTrue());
    }
}
