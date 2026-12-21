package com.dispatchflow.seed;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SeededOrdersForDate}: it places each seeded order's window on the asked date and keeps its
 * fixed instants (#113). The committed file's orders load whole, the read {@code OrderFact} carries
 * its entry's values, and the method the stand-in does not serve throws.
 */
class SeededOrdersForDateTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final Instant SEEDED_INSTANT = Instant.parse("2026-01-05T06:00:00Z");

    private static SeededOrdersForDate fromCommittedFile() {
        return new SeededOrdersForDate(SeedDay.fromClasspath(MAPPER));
    }

    @Test
    void GivenAnyDate_WhenTheOrdersAreRead_ThenTheSeededWindowsArePlacedOnThatDate() {
        List<OrderFact> orders = fromCommittedFile().uncancelledOn(A_DATE);

        assertThat(orders).hasSize(20).allSatisfy(order -> {
            assertThat(order.window().date()).isEqualTo(A_DATE);
            assertThat(order.location()).isPresent();
            assertThat(order.attempt()).isEqualTo(Attempt.FIRST);
            assertThat(order.outsideServiceArea()).isFalse();
            assertThat(order.leaveAtDoor()).isFalse();
            assertThat(order.placedAt()).isEqualTo(SEEDED_INSTANT);
            assertThat(order.lastChangedAt()).isEqualTo(SEEDED_INSTANT);
        });
    }

    @Test
    void GivenASeedDayWithOneOrder_WhenItsOrdersAreRead_ThenTheOrderFactCarriesItsEntrysValues() {
        String depot = "aaaaaaaa-0000-4000-8000-000000000001";
        String order = "dddddddd-0000-4000-8000-000000000001";
        String json = """
                {
                  "placedAt": "2026-01-05T06:00:00Z",
                  "lastChangedAt": "2026-01-07T09:30:00Z",
                  "depot": {"id": "%s", "latitude": 31.1, "longitude": 34.2, "opens": "07:15", "closes": "19:45"},
                  "vehicles": [],
                  "drivers": [],
                  "orders": [
                    {"id": "%s", "latitude": 31.3, "longitude": 34.4, "windowStart": "09:05", "windowEnd": "13:25", "weightKg": 12.5, "volumeL": 77, "serviceMinutes": 9, "priority": 2}
                  ]
                }
                """.formatted(depot, order);

        SeededOrdersForDate standIn = new SeededOrdersForDate(SeedDay.read(MAPPER, json.getBytes(UTF_8), "test"));

        assertThat(standIn.uncancelledOn(A_DATE))
                .containsExactly(new OrderFact(
                        OrderId.of(UUID.fromString(order)),
                        Attempt.FIRST,
                        Optional.of(GeoPoint.of(31.3, 34.4)),
                        false,
                        TimeWindow.on(A_DATE, LocalTime.of(9, 5), LocalTime.of(13, 25)),
                        Weight.kilograms(new BigDecimal("12.5")),
                        Volume.litres(new BigDecimal("77")),
                        Duration.ofMinutes(9),
                        Priority.of(2),
                        false,
                        Instant.parse("2026-01-05T06:00:00Z"),
                        Instant.parse("2026-01-07T09:30:00Z")));
    }

    @Test
    void GivenTheSeedStandIn_WhenAMethodItDoesNotServeIsCalled_ThenItThrowsUnsupported() {
        SeededOrdersForDate standIn = fromCommittedFile();

        assertThatThrownBy(() -> standIn.changesSince(A_DATE, Instant.EPOCH))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("The seed stand-in serves only uncancelledOn(date).");
    }
}
