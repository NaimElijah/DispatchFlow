package com.dispatchflow.orders.application.service.order;

import static com.dispatchflow.orders.application.spi.PlacementFact.PlanStatus.ABANDONED;
import static com.dispatchflow.orders.application.spi.PlacementFact.PlanStatus.CANCELLED;
import static com.dispatchflow.orders.application.spi.PlacementFact.PlanStatus.PUBLISHED;
import static com.dispatchflow.orders.application.spi.PlacementFact.PlanStatus.UNPUBLISHED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.orders.application.port.out.DateOrdersView;
import com.dispatchflow.orders.application.port.out.OrderFilter;
import com.dispatchflow.orders.application.port.out.OrderLine;
import com.dispatchflow.orders.application.port.out.OrderList;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@link OrderQueries#listForDate} and {@link OrderQueries#search} over a fake {@code OrdersViews}
 * and fakes of Planning's {@link OrderPlacement} and Live Operations' {@link StopProgress} (FR-76,
 * BR-33, DL §9.6): it reads each of the three once for the date, keeps the view's rows in the
 * view's order, and derives each order's status from them, for each kind of placement and stop
 * fact, on the first attempt and a later one. A search cuts the page at its limit, says whether
 * more follow and hands its filters to the view, both reads refuse a year outside 1 to 9999 before
 * they read anything, and the search text is never printed. Both sides answer no entry until their
 * reads are built (ADR-214), so every order not cancelled is then unplanned.
 */
class OrderQueriesTest {

    private static final LocalDate DAY = LocalDate.of(2035, 5, 7);
    private static final DeliveryDate DATE = DeliveryDate.of(DAY);

    /** A search that narrows nothing. */
    private static final OrderQueries.Search NO_SEARCH =
            new OrderQueries.Search(Optional.empty(), Optional.empty(), Optional.empty(), false);

    @Test
    void GivenTheViewsAnswerTwoOrders_WhenTheDatesOrdersAreListed_ThenBothComeBackWithTheirRows() {
        OrderRow located = row(1, false, Optional.of(GeoPoint.of(31.25, 34.79)), Set.of());
        OrderRow cancelledAndFlagged =
                row(2, true, Optional.empty(), Set.of(AddressFlag.NO_MATCH, AddressFlag.CREATED_BY_IMPORT));
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), List.of(located, cancelledAndFlagged));
        Placements placements = new Placements(List.of());
        Progress progress = new Progress(List.of());

        DateOrdersView view = new OrderQueries(views, placements, progress).listForDate(TestActors.dispatcher(), DAY);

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
    void GivenPlanningAndLiveOperationsAnswerFacts_WhenTheDatesOrdersAreListed_ThenEachOrdersStatusIsDerivedFromThem() {
        OrderRow planned = row(1, false, Optional.empty(), Set.of());
        OrderRow droppedByAnAbandonedPlan = row(2, false, Optional.empty(), Set.of());
        OrderRow delivered = row(3, false, Optional.empty(), Set.of());
        OrderRow failedThoughCancelled = row(4, true, Optional.empty(), Set.of());
        FixedOrdersViews views = new FixedOrdersViews(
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

        DateOrdersView view = new OrderQueries(views, placements, progress).listForDate(TestActors.dispatcher(), DAY);

        assertThat(view.orders())
                .extracting(OrderLine::status)
                .containsExactly(OrderStatus.PLANNED, OrderStatus.UNPLANNED, OrderStatus.DELIVERED, OrderStatus.FAILED);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("factsAndStatuses")
    void GivenOnePlacementAndOneStopFact_WhenTheDatesOrdersAreListed_ThenTheOrdersStatusIsDerivedFromBoth(
            String name, Attempt current, PlacementFact placement, StopProgressFact progress, OrderStatus expected) {
        OrderRow order = row(1, current, false);
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), List.of(order));
        Placements placements = new Placements(List.of(new OrderPlacementFact(order.order(), placement)));
        Progress stops = new Progress(List.of(new OrderStopProgress(order.order(), progress)));

        DateOrdersView view = new OrderQueries(views, placements, stops).listForDate(TestActors.dispatcher(), DAY);

        assertThat(view.orders()).extracting(OrderLine::status).containsExactly(expected);
    }

    static Stream<Arguments> factsAndStatuses() {
        Attempt first = Attempt.FIRST;
        Attempt second = Attempt.FIRST.next();
        StopProgressFact none = new StopProgressFact.NoFact();
        return Stream.of(
                Arguments.of("not placed", first, new PlacementFact.NotPlaced(), none, OrderStatus.UNPLANNED),
                Arguments.of(
                        "planned on an unpublished plan",
                        first,
                        planned(first, UNPUBLISHED),
                        none,
                        OrderStatus.PLANNED),
                Arguments.of(
                        "planned on a published plan", first, planned(first, PUBLISHED), none, OrderStatus.PLANNED),
                Arguments.of(
                        "planned on an abandoned plan", first, planned(first, ABANDONED), none, OrderStatus.UNPLANNED),
                Arguments.of(
                        "planned on a cancelled plan", first, planned(first, CANCELLED), none, OrderStatus.UNPLANNED),
                Arguments.of(
                        "dropped by an unpublished plan",
                        first,
                        dropped(first, UNPUBLISHED),
                        none,
                        OrderStatus.DROPPED),
                Arguments.of(
                        "dropped by a published plan", first, dropped(first, PUBLISHED), none, OrderStatus.DROPPED),
                Arguments.of(
                        "dropped by a cancelled plan", first, dropped(first, CANCELLED), none, OrderStatus.UNPLANNED),
                Arguments.of(
                        "arrived, not yet delivered",
                        first,
                        planned(first, PUBLISHED),
                        new StopProgressFact.Arrived(first),
                        OrderStatus.PLANNED),
                Arguments.of(
                        "delivered",
                        first,
                        planned(first, PUBLISHED),
                        new StopProgressFact.Delivered(first),
                        OrderStatus.DELIVERED),
                Arguments.of(
                        "failed",
                        first,
                        planned(first, PUBLISHED),
                        new StopProgressFact.Failed(first),
                        OrderStatus.FAILED),
                Arguments.of(
                        "the first attempt planned, the second current",
                        second,
                        planned(first, PUBLISHED),
                        none,
                        OrderStatus.UNPLANNED),
                Arguments.of(
                        "the first attempt failed, the second planned",
                        second,
                        planned(second, PUBLISHED),
                        new StopProgressFact.Failed(first),
                        OrderStatus.PLANNED),
                Arguments.of(
                        "the first attempt delivered, the second dropped",
                        second,
                        dropped(second, UNPUBLISHED),
                        new StopProgressFact.Delivered(first),
                        OrderStatus.DROPPED),
                Arguments.of(
                        "the second attempt delivered",
                        second,
                        planned(second, PUBLISHED),
                        new StopProgressFact.Delivered(second),
                        OrderStatus.DELIVERED));
    }

    private static PlacementFact planned(Attempt attempt, PlacementFact.PlanStatus status) {
        return new PlacementFact.Planned(attempt, status);
    }

    private static PlacementFact dropped(Attempt attempt, PlacementFact.PlanStatus status) {
        return new PlacementFact.Dropped(attempt, status);
    }

    @Test
    void GivenADateWithNoOrder_WhenTheDatesOrdersAreListed_ThenTheListIsEmpty() {
        FixedOrdersViews views =
                new FixedOrdersViews(DATE, List.of(), List.of(row(1, false, Optional.empty(), Set.of())));
        LocalDate other = DAY.plusDays(1);

        DateOrdersView view = new OrderQueries(views, new Placements(List.of()), new Progress(List.of()))
                .listForDate(TestActors.dispatcher(), other);

        assertThat(view.date()).isEqualTo(DeliveryDate.of(other));
        assertThat(view.orders()).isEmpty();
    }

    @Test
    void GivenAYearOutsideOneTo9999_WhenTheDatesOrdersAreListed_ThenTheDateIsRefusedBeforeAnyRead() {
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), List.of());
        Placements placements = new Placements(List.of());
        Progress progress = new Progress(List.of());

        assertThatThrownBy(() -> new OrderQueries(views, placements, progress)
                        .listForDate(TestActors.dispatcher(), LocalDate.of(10_000, 1, 1)))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isInstanceOf(SharedKernelError.DateOutOfRange.class));
        assertThat(views.asked()).isEmpty();
        assertThat(placements.asked()).isEmpty();
        assertThat(progress.asked()).isEmpty();
    }

    // --- a page of every order (FR-421)

    @Test
    void GivenMoreOrdersThanTheLimit_WhenSearched_ThenThePageIsCutAndMoreIsSet() {
        List<OrderRow> three = List.of(
                row(1, false, Optional.empty(), Set.of()),
                row(2, false, Optional.empty(), Set.of()),
                row(3, false, Optional.empty(), Set.of()));
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), three);

        OrderList page = queries(views).search(TestActors.dispatcher(), NO_SEARCH, 0, 2);

        assertThat(page.orders()).containsExactly(three.get(0), three.get(1));
        assertThat(page.hasMore()).isTrue();
    }

    @Test
    void GivenAsManyOrdersAsTheLimit_WhenSearched_ThenTheWholePageComesBackAndMoreIsNotSet() {
        List<OrderRow> two =
                List.of(row(1, false, Optional.empty(), Set.of()), row(2, true, Optional.empty(), Set.of()));
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), two);

        OrderList page = queries(views).search(TestActors.dispatcher(), NO_SEARCH, 0, 2);

        assertThat(page.orders()).containsExactlyElementsOf(two);
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void GivenATextBothDatesAndTheAddressFilter_WhenSearched_ThenTheViewIsAskedWithEachAsADeliveryDate() {
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), List.of());

        queries(views)
                .search(
                        TestActors.dispatcher(),
                        new OrderQueries.Search(
                                Optional.of("כהן"), Optional.of(DAY), Optional.of(DAY.plusDays(6)), true),
                        0,
                        50);

        assertThat(views.searched())
                .containsExactly(new OrderFilter(
                        Optional.of("כהן"), Optional.of(DATE), Optional.of(DeliveryDate.of(DAY.plusDays(6))), true));
    }

    @ParameterizedTest(name = "the {0} date")
    @MethodSource("searchesWithAYearOutsideOneTo9999")
    void GivenAYearOutsideOneTo9999_WhenSearched_ThenTheDateIsRefusedBeforeAnyRead(
            String which, OrderQueries.Search search) {
        FixedOrdersViews views = new FixedOrdersViews(DATE, List.of(), List.of());

        assertThatThrownBy(() -> queries(views).search(TestActors.dispatcher(), search, 0, 50))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isInstanceOf(SharedKernelError.DateOutOfRange.class));
        assertThat(views.searched()).isEmpty();
    }

    static Stream<Arguments> searchesWithAYearOutsideOneTo9999() {
        Optional<LocalDate> past9999 = Optional.of(LocalDate.of(10_000, 1, 1));
        return Stream.of(
                Arguments.of("first", new OrderQueries.Search(Optional.empty(), past9999, Optional.empty(), false)),
                Arguments.of("last", new OrderQueries.Search(Optional.empty(), Optional.empty(), past9999, false)),
                Arguments.of(
                        "first, of year 0,",
                        new OrderQueries.Search(
                                Optional.empty(), Optional.of(LocalDate.of(0, 12, 31)), Optional.empty(), false)));
    }

    @Test
    void GivenASearchWithAText_WhenPrinted_ThenTheTextIsHidden() {
        OrderQueries.Search search =
                new OrderQueries.Search(Optional.of("052-555-1234"), Optional.empty(), Optional.empty(), false);

        assertThat(search.toString()).doesNotContain("052").isEqualTo("Search[redacted]");
    }

    @Test
    void GivenAFilterAndAPageOfOrders_WhenPrinted_ThenBothAreRedacted() {
        OrderFilter filter = new OrderFilter(Optional.of("כהן"), Optional.empty(), Optional.empty(), false);

        assertThat(filter).hasToString("OrderFilter[redacted]");
        assertThat(new OrderList(List.of(row(1, false, Optional.empty(), Set.of())), false))
                .hasToString("OrderList[redacted]");
    }

    private static OrderQueries queries(FixedOrdersViews views) {
        return new OrderQueries(views, new Placements(List.of()), new Progress(List.of()));
    }

    private static OrderRow row(int n, Attempt attempt, boolean cancelled) {
        return row(n, attempt, cancelled, Optional.empty(), Set.of());
    }

    private static OrderRow row(int n, boolean cancelled, Optional<GeoPoint> location, Set<AddressFlag> flags) {
        return row(n, Attempt.FIRST, cancelled, location, flags);
    }

    private static OrderRow row(
            int n, Attempt attempt, boolean cancelled, Optional<GeoPoint> location, Set<AddressFlag> flags) {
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
                attempt,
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
        public PlacementFact getPlacement(OrderId order, DeliveryDate date, Attempt attempt) {
            throw new UnsupportedOperationException("Not read by these tests");
        }

        @Override
        public List<OrderPlacementFact> listPlacementsOn(DeliveryDate date) {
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
        public StopProgressFact getState(OrderId order, Attempt attempt) {
            throw new UnsupportedOperationException("Not read by these tests");
        }

        @Override
        public List<OrderStopProgress> listStatesOn(DeliveryDate date) {
            asked.add(date);
            return facts;
        }
    }
}
