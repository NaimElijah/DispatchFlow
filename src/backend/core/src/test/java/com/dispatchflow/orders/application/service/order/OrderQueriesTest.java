package com.dispatchflow.orders.application.service.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.orders.application.port.out.DateOrdersView;
import com.dispatchflow.orders.application.port.out.OrderLine;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.spi.OrderPlacement;
import com.dispatchflow.orders.application.spi.OrderPlacementFact;
import com.dispatchflow.orders.application.spi.OrderStopProgress;
import com.dispatchflow.orders.application.spi.PlacementFact;
import com.dispatchflow.orders.application.spi.StopProgress;
import com.dispatchflow.orders.application.spi.StopProgressFact;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.OrderStatus;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SharedKernelError;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * {@link OrderQueries#ofDate} over a fake {@code OrdersViews} and fakes of Planning's {@link
 * OrderPlacement} and Live Operations' {@link StopProgress} (FR-76, BR-33, DL §9.6): it reads each
 * of the three once for the date, keeps the view's rows in the view's order, and derives each
 * order's status from them. Both sides answer no entry until their reads are built (#211), so every
 * order not cancelled is then unplanned.
 */
class OrderQueriesTest {

    private static final LocalDate DAY = LocalDate.of(2035, 5, 7);
    private static final DeliveryDate DATE = DeliveryDate.of(DAY);

    @Test
    void GivenTheViewsAnswerTwoOrders_WhenOfDateIsAsked_ThenBothComeBackWithTheirRows() {
        OrderRow located = row(1, false, Optional.of(GeoPoint.of(31.25, 34.79)), Set.of());
        OrderRow cancelledAndFlagged =
                row(2, true, Optional.empty(), Set.of(AddressFlag.NO_MATCH, AddressFlag.CREATED_BY_IMPORT));
        DateOrdersViews views = new DateOrdersViews(DATE, List.of(), List.of(located, cancelledAndFlagged));
        Placements placements = new Placements(List.of());
        Progress progress = new Progress(List.of());

        DateOrdersView view = new OrderQueries(views, placements, progress).ofDate(TestActors.dispatcher(), DAY);

        assertThat(view.date()).isEqualTo(DATE);
        assertThat(view.orders())
                .containsExactly(
                        new OrderLine(located, OrderStatus.UNPLANNED),
                        new OrderLine(cancelledAndFlagged, OrderStatus.CANCELLED));
        assertThat(views.asked()).containsExactly(DATE);
        assertThat(placements.asked()).containsExactly(DATE);
        assertThat(progress.asked()).containsExactly(DATE);
    }

    @Test
    void GivenPlanningAndLiveOperationsAnswerFacts_WhenOfDateIsAsked_ThenEachOrdersStatusIsDerivedFromThem() {
        OrderRow planned = row(1, false, Optional.empty(), Set.of());
        OrderRow droppedByAnAbandonedPlan = row(2, false, Optional.empty(), Set.of());
        OrderRow delivered = row(3, false, Optional.empty(), Set.of());
        OrderRow failedThoughCancelled = row(4, true, Optional.empty(), Set.of());
        DateOrdersViews views = new DateOrdersViews(
                DATE, List.of(), List.of(planned, droppedByAnAbandonedPlan, delivered, failedThoughCancelled));
        Placements placements = new Placements(List.of(
                new OrderPlacementFact(
                        planned.order(), new PlacementFact.Planned(Attempt.FIRST, PlacementFact.PlanStatus.PUBLISHED)),
                new OrderPlacementFact(
                        droppedByAnAbandonedPlan.order(),
                        new PlacementFact.Dropped(Attempt.FIRST, PlacementFact.PlanStatus.ABANDONED))));
        Progress progress = new Progress(List.of(
                new OrderStopProgress(delivered.order(), new StopProgressFact.Delivered(Attempt.FIRST)),
                new OrderStopProgress(failedThoughCancelled.order(), new StopProgressFact.Failed(Attempt.FIRST))));

        DateOrdersView view = new OrderQueries(views, placements, progress).ofDate(TestActors.dispatcher(), DAY);

        assertThat(view.orders())
                .extracting(OrderLine::status)
                .containsExactly(OrderStatus.PLANNED, OrderStatus.UNPLANNED, OrderStatus.DELIVERED, OrderStatus.FAILED);
    }

    @Test
    void GivenADateWithNoOrder_WhenOfDateIsAsked_ThenTheListIsEmpty() {
        DateOrdersViews views =
                new DateOrdersViews(DATE, List.of(), List.of(row(1, false, Optional.empty(), Set.of())));
        LocalDate other = DAY.plusDays(1);

        DateOrdersView view = new OrderQueries(views, new Placements(List.of()), new Progress(List.of()))
                .ofDate(TestActors.dispatcher(), other);

        assertThat(view.date()).isEqualTo(DeliveryDate.of(other));
        assertThat(view.orders()).isEmpty();
    }

    @Test
    void GivenAYearOutsideOneTo9999_WhenOfDateIsAsked_ThenTheDateIsRefusedBeforeAnyRead() {
        DateOrdersViews views = new DateOrdersViews(DATE, List.of(), List.of());
        Placements placements = new Placements(List.of());
        Progress progress = new Progress(List.of());

        assertThatThrownBy(() -> new OrderQueries(views, placements, progress)
                        .ofDate(TestActors.dispatcher(), LocalDate.of(10_000, 1, 1)))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isInstanceOf(SharedKernelError.DateOutOfRange.class));
        assertThat(views.asked()).isEmpty();
        assertThat(placements.asked()).isEmpty();
        assertThat(progress.asked()).isEmpty();
    }

    private static OrderRow row(int n, boolean cancelled, Optional<GeoPoint> location, Set<AddressFlag> flags) {
        return new OrderRow(
                OrderId.of(new UUID(0x0211_0002L, n)),
                CustomerId.of(new UUID(0x0211_0003L, n)),
                Optional.of(ContactName.of("Customer " + n)),
                Optional.of(Address.of("הרצל " + n + ", באר שבע")),
                TimeWindow.on(DATE, LocalTime.of(9, 0), LocalTime.of(12, 0)),
                Weight.kilograms(BigDecimal.TEN),
                Volume.litres(BigDecimal.valueOf(50)),
                Priority.byDefault(),
                false,
                Optional.empty(),
                Attempt.FIRST,
                cancelled,
                location,
                flags);
    }

    /** Planning's placements of one date's orders, recording each date asked. */
    private record Placements(List<OrderPlacementFact> facts, List<DeliveryDate> asked) implements OrderPlacement {

        Placements(List<OrderPlacementFact> facts) {
            this(facts, new ArrayList<>());
        }

        @Override
        public PlacementFact placementOf(OrderId order, DeliveryDate date, Attempt attempt) {
            throw new UnsupportedOperationException("Not read by these tests");
        }

        @Override
        public List<OrderPlacementFact> placementsOn(DeliveryDate date) {
            asked.add(date);
            return facts;
        }
    }

    /** Live Operations' stop facts of one date's orders, recording each date asked. */
    private record Progress(List<OrderStopProgress> facts, List<DeliveryDate> asked) implements StopProgress {

        Progress(List<OrderStopProgress> facts) {
            this(facts, new ArrayList<>());
        }

        @Override
        public StopProgressFact stateOf(OrderId order, Attempt attempt) {
            throw new UnsupportedOperationException("Not read by these tests");
        }

        @Override
        public List<OrderStopProgress> statesOn(DeliveryDate date) {
            asked.add(date);
            return facts;
        }
    }
}
