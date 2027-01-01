package com.dispatchflow.orders.application.service.order;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * {@link OrdersForDateService#listUncancelledOn} over a fake {@code OrdersViews}: it hands on the
 * view's answer for the date it is asked, as it is (FR-15, BR-22). The read itself, the join to the
 * customer and each fact's fields, is {@code OrdersViewsPersistenceIT}'s.
 */
class OrdersForDateServiceTest {

    private static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2035, 5, 7));
    private static final Instant PLACED = Instant.parse("2035-05-01T09:00:00Z");

    @Test
    void GivenTheViewsAnswerTwoOrders_WhenTheDatesUncancelledOrdersAreListed_ThenBothComeBack() {
        OrderFact located = fact(1, Optional.of(GeoPoint.of(31.25, 34.79)), false);
        OrderFact missing = fact(2, Optional.empty(), false);
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(located, missing), List.of());

        List<OrderFact> facts = new OrdersForDateService(views).listUncancelledOn(DATE);

        assertThat(facts).containsExactly(located, missing);
        assertThat(views.asked()).containsExactly(DATE);
    }

    @Test
    void GivenTheViewsHoldNoOrderOnADate_WhenTheDatesUncancelledOrdersAreListed_ThenNoneComesBack() {
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(fact(1, Optional.empty(), false)), List.of());
        DeliveryDate other = DeliveryDate.of(LocalDate.of(2035, 5, 8));

        assertThat(new OrdersForDateService(views).listUncancelledOn(other)).isEmpty();
        assertThat(views.asked()).containsExactly(other);
    }

    private static OrderFact fact(int n, Optional<GeoPoint> location, boolean outside) {
        return new OrderFact(
                OrderId.of(new UUID(0x0211_0001L, n)),
                Attempt.FIRST,
                location,
                outside,
                TimeWindow.on(DATE, LocalTime.of(9, 0), LocalTime.of(12, 0)),
                Weight.kilograms(BigDecimal.TEN),
                Volume.litres(BigDecimal.valueOf(50)),
                Duration.ofMinutes(5),
                Priority.byDefault(),
                false,
                PLACED,
                PLACED);
    }
}
