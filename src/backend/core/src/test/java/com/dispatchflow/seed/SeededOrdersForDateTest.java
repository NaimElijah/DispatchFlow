package com.dispatchflow.seed;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.TimeWindow;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SeededOrdersForDate}: it places each seeded order's window on the asked date and keeps its
 * fixed instants, and a window that ends before it starts fails loading, naming the order (#113).
 */
class SeededOrdersForDateTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final DeliveryDate A_DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final Instant SEEDED_INSTANT = Instant.parse("2026-01-05T06:00:00Z");

    private static SeededOrdersForDate standIn() {
        return new SeededOrdersForDate(SeedDay.fromClasspath(MAPPER));
    }

    @Test
    void GivenAnyDate_WhenTheOrdersAreRead_ThenTheSeededWindowsArePlacedOnThatDate() {
        List<OrderFact> orders = standIn().uncancelledOn(A_DATE);

        assertThat(orders).hasSize(20).allSatisfy(order -> {
            assertThat(order.window().date()).isEqualTo(A_DATE);
            assertThat(order.location()).isPresent();
            assertThat(order.attempt()).isEqualTo(Attempt.FIRST);
            assertThat(order.outsideServiceArea()).isFalse();
            assertThat(order.leaveAtDoor()).isFalse();
            assertThat(order.placedAt()).isEqualTo(SEEDED_INSTANT);
            assertThat(order.lastChangedAt()).isEqualTo(SEEDED_INSTANT);
        });
        assertThat(orders.getFirst().window())
                .isEqualTo(TimeWindow.on(A_DATE, LocalTime.of(9, 0), LocalTime.of(12, 0)));
    }

    @Test
    void GivenASeedOrderWhoseWindowEndsBeforeItStarts_WhenLoaded_ThenLoadingFailsNamingTheOrder() {
        String json = """
                {
                  "placedAt": "2026-01-05T06:00:00Z",
                  "lastChangedAt": "2026-01-05T06:00:00Z",
                  "depot": {"id": "11111111-1111-1111-1111-111111111111", "latitude": 31.25, "longitude": 34.79, "opens": "08:00", "closes": "18:00"},
                  "vehicles": [],
                  "drivers": [],
                  "orders": [
                    {"id": "44444444-4444-4444-4444-444444440001", "latitude": 31.25, "longitude": 34.79, "windowStart": "12:00", "windowEnd": "10:00", "weightKg": 12, "volumeL": 60, "serviceMinutes": 8, "priority": 3}
                  ]
                }
                """;

        assertThatThrownBy(() -> SeedDay.read(MAPPER, json.getBytes(UTF_8), "test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("44444444-4444-4444-4444-444444440001")
                .hasMessageContaining("window");
    }
}
