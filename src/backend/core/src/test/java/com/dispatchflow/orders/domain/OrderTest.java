package com.dispatchflow.orders.domain;

import static com.dispatchflow.orders.domain.OrderBuilder.anOrder;
import static com.dispatchflow.orders.domain.OrdersTestData.A_YEAR_AHEAD;
import static com.dispatchflow.orders.domain.OrdersTestData.CUSTOMER;
import static com.dispatchflow.orders.domain.OrdersTestData.DEFAULTS;
import static com.dispatchflow.orders.domain.OrdersTestData.LATER;
import static com.dispatchflow.orders.domain.OrdersTestData.NEXT_WEEK;
import static com.dispatchflow.orders.domain.OrdersTestData.NINE_TO_FIVE;
import static com.dispatchflow.orders.domain.OrdersTestData.NOW;
import static com.dispatchflow.orders.domain.OrdersTestData.NO_DEFAULT_SERVICE_TIME;
import static com.dispatchflow.orders.domain.OrdersTestData.ORDER;
import static com.dispatchflow.orders.domain.OrdersTestData.OVER_A_YEAR_AHEAD;
import static com.dispatchflow.orders.domain.OrdersTestData.REFERENCE;
import static com.dispatchflow.orders.domain.OrdersTestData.TODAY;
import static com.dispatchflow.orders.domain.OrdersTestData.TODAY_DATE;
import static com.dispatchflow.orders.domain.OrdersTestData.TOMORROW;
import static com.dispatchflow.orders.domain.OrdersTestData.YESTERDAY;
import static com.dispatchflow.orders.domain.OrdersTestData.bareDetails;
import static com.dispatchflow.orders.domain.OrdersTestData.dateWithOrders;
import static com.dispatchflow.orders.domain.OrdersTestData.dateWithOrdersAnd;
import static com.dispatchflow.orders.domain.OrdersTestData.dateWithReference;
import static com.dispatchflow.orders.domain.OrdersTestData.details;
import static com.dispatchflow.orders.domain.OrdersTestData.emptyDate;
import static com.dispatchflow.orders.domain.OrdersTestData.kilograms;
import static com.dispatchflow.orders.domain.OrdersTestData.litres;
import static com.dispatchflow.orders.domain.OrdersTestData.tenToNoon;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.OrdersError.AlreadyOnThatDate;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.OrdersError.NoServiceTime;
import com.dispatchflow.orders.domain.OrdersError.OnlyFailedOrDroppedOrdersArePutBack;
import com.dispatchflow.orders.domain.OrdersError.OrderAlreadyCancelled;
import com.dispatchflow.orders.domain.OrdersError.OrderAnonymized;
import com.dispatchflow.orders.domain.OrdersError.RetentionNotOver;
import com.dispatchflow.orders.domain.OrdersError.StopAlreadyHasFact;
import com.dispatchflow.orders.domain.OrdersError.WindowNotOnDate;
import com.dispatchflow.orders.domain.Placement.PlanStatus;
import com.dispatchflow.orders.events.OrderCancelled;
import com.dispatchflow.orders.events.OrderPutBack;
import com.dispatchflow.orders.events.OrderRescheduled;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** {@link Order}'s invariants (DL §4.3) and its REQ-wins rows (ADR-102 and the plan's Appendix A). */
class OrderTest {

    private static final StopState NO_FACT = new StopState.NoFact();
    private static final Placement NOT_PLACED = new Placement.NotPlaced();
    private static final Placement DROPPED_IN_FORCE = new Placement.Dropped(Attempt.FIRST, PlanStatus.IN_FORCE);
    private static final StopState FAILED_FIRST = new StopState.Failed(Attempt.FIRST);

    /** A second before {@code NOW}, the time the built orders joined their date: a clock that stepped back. */
    private static final Instant STEPPED_BACK = NOW.minusSeconds(1);

    /** A refused call leaves the order and its pending events as they were. */
    private static void assertRefusedUnchanged(Order order, ThrowingCallable call, DomainError expected) {
        OrderDescription before = OrderDescription.of(order);
        assertRefused(call, expected);
        assertThat(OrderDescription.of(order)).isEqualTo(before);
        assertThat(order.pendingEvents()).isEmpty();
    }

    private static OrderChange changeOn(DeliveryDate date) {
        return new OrderChange(
                TimeWindow.on(date, LocalTime.of(13, 0), LocalTime.of(15, 0)),
                kilograms("3"),
                litres("4"),
                ServiceTime.ofSeconds(60),
                Priority.of(5),
                false,
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
    }

    @Nested
    class Placing {

        @Test
        void GivenValidDetails_WhenPlaced_ThenTheOrderHoldsThemAtTheFirstAttemptWithNoEvent() {
            Order order = Order.place(ORDER, CUSTOMER, details(TOMORROW), DEFAULTS, emptyDate(TOMORROW), TODAY, NOW);

            assertThat(order.date()).isEqualTo(TOMORROW);
            assertThat(order.window()).isEqualTo(tenToNoon(TOMORROW));
            assertThat(order.serviceTime()).isEqualTo(ServiceTime.ofSeconds(180));
            assertThat(order.attempt()).isEqualTo(Attempt.FIRST);
            assertThat(order.state()).isEqualTo(new Order.State.Active());
            assertThat(order.placedAt()).isEqualTo(NOW);
            assertThat(order.lastChangedAt()).isEqualTo(NOW);
            assertThat(order.savedVersion()).isEmpty();
            assertThat(order.pendingEvents()).isEmpty();
        }

        @Test
        void GivenTodayItself_WhenPlaced_ThenTheDateIsNotPast() {
            Order order =
                    Order.place(ORDER, CUSTOMER, details(TODAY_DATE), DEFAULTS, emptyDate(TODAY_DATE), TODAY, NOW);

            assertThat(order.date()).isEqualTo(TODAY_DATE);
        }

        @Test
        void GivenNoWindowAndNoServiceTime_WhenPlaced_ThenTheCustomersDefaultsApply() {
            Order order = Order.place(ORDER, CUSTOMER, bareDetails(), DEFAULTS, emptyDate(TOMORROW), TODAY, NOW);

            assertThat(order.window()).isEqualTo(NINE_TO_FIVE.on(TOMORROW));
            assertThat(order.serviceTime()).isEqualTo(OrdersTestData.FIVE_MINUTES);
        }

        @Test
        void GivenNoServiceTimeAndNoDefaultOne_WhenPlaced_ThenNoServiceTime() {
            assertRefused(
                    () -> Order.place(
                            ORDER, CUSTOMER, bareDetails(), NO_DEFAULT_SERVICE_TIME, emptyDate(TOMORROW), TODAY, NOW),
                    new NoServiceTime());
        }

        @Test
        void GivenAPastDate_WhenPlaced_ThenDateInPast() {
            assertRefused(
                    () -> Order.place(ORDER, CUSTOMER, details(YESTERDAY), DEFAULTS, emptyDate(YESTERDAY), TODAY, NOW),
                    new DateInPast(YESTERDAY));
        }

        @Test
        void GivenADateOneYearAhead_WhenPlaced_ThenItIsPlaced() {
            Order order =
                    Order.place(ORDER, CUSTOMER, details(A_YEAR_AHEAD), DEFAULTS, emptyDate(A_YEAR_AHEAD), TODAY, NOW);

            assertThat(order.date()).isEqualTo(A_YEAR_AHEAD);
        }

        @Test
        void GivenADateOneYearAndADayAhead_WhenPlaced_ThenDateTooFarAhead() {
            assertRefused(
                    () -> Order.place(
                            ORDER,
                            CUSTOMER,
                            details(OVER_A_YEAR_AHEAD),
                            DEFAULTS,
                            emptyDate(OVER_A_YEAR_AHEAD),
                            TODAY,
                            NOW),
                    new DateTooFarAhead(OVER_A_YEAR_AHEAD, A_YEAR_AHEAD));
        }

        /** The next year has no 29 February, so its 28th is the same day a year on. */
        @Test
        void GivenLeapDayToday_WhenPlacedOn28FebruaryNextYear_ThenItIsPlaced() {
            LocalDate leapDay = LocalDate.of(2028, 2, 29);
            DeliveryDate latest = DeliveryDate.of(LocalDate.of(2029, 2, 28));

            Order order = Order.place(ORDER, CUSTOMER, details(latest), DEFAULTS, emptyDate(latest), leapDay, NOW);

            assertThat(order.date()).isEqualTo(latest);
        }

        @Test
        void GivenLeapDayToday_WhenPlacedOn1MarchNextYear_ThenDateTooFarAhead() {
            LocalDate leapDay = LocalDate.of(2028, 2, 29);
            DeliveryDate latest = DeliveryDate.of(LocalDate.of(2029, 2, 28));
            DeliveryDate dayAfter = DeliveryDate.of(LocalDate.of(2029, 3, 1));

            assertRefused(
                    () -> Order.place(ORDER, CUSTOMER, details(dayAfter), DEFAULTS, emptyDate(dayAfter), leapDay, NOW),
                    new DateTooFarAhead(dayAfter, latest));
        }

        @Test
        void GivenAWindowOnAnotherDate_WhenPlaced_ThenWindowNotOnDate() {
            OrderDetails offDate = details(NEXT_WEEK);

            assertRefused(
                    () -> Order.place(ORDER, CUSTOMER, offDate, DEFAULTS, emptyDate(TOMORROW), TODAY, NOW),
                    new WindowNotOnDate(tenToNoon(NEXT_WEEK), TOMORROW));
        }

        @Test
        void GivenADefaultWindowInTheSkippedHour_WhenPlaced_ThenNonexistentLocalTime() {
            DeliveryDate springForward = DeliveryDate.of(LocalDate.of(2027, 3, 26));
            OrderDefaults earlyHours =
                    new OrderDefaults(DailyWindow.of(LocalTime.of(2, 30), LocalTime.of(4, 0)), Optional.empty());

            assertRefused(
                    () -> Order.place(
                            ORDER,
                            CUSTOMER,
                            bareDetails(),
                            earlyHours,
                            emptyDate(springForward),
                            LocalDate.of(2027, 3, 1),
                            NOW),
                    new NonexistentLocalTime(LocalDate.of(2027, 3, 26).atTime(2, 30)));
        }

        @Test
        void GivenAReferenceAnotherOrderCarriesOnTheDate_WhenPlaced_ThenDuplicateOrderReference() {
            assertRefused(
                    () -> Order.place(
                            ORDER,
                            CUSTOMER,
                            details(TOMORROW),
                            DEFAULTS,
                            dateWithReference(TOMORROW, REFERENCE),
                            TODAY,
                            NOW),
                    new DuplicateOrderReference(TOMORROW));
        }

        @Test
        void GivenADateHolding199Orders_WhenPlaced_ThenThe200thIsPlaced() {
            Order order = Order.place(
                    ORDER, CUSTOMER, details(TOMORROW), DEFAULTS, dateWithOrders(TOMORROW, 199), TODAY, NOW);

            assertThat(order.date()).isEqualTo(TOMORROW);
        }

        @Test
        void GivenADateHolding200Orders_WhenPlaced_ThenDateFull() {
            assertRefused(
                    () -> Order.place(
                            ORDER, CUSTOMER, details(TOMORROW), DEFAULTS, dateWithOrders(TOMORROW, 200), TODAY, NOW),
                    new DateFull(TOMORROW, 200));
        }

        @Test
        void GivenAPastDateAndNoServiceTime_WhenPlaced_ThenThePastDateIsRefusedFirst() {
            assertRefused(
                    () -> Order.place(
                            ORDER, CUSTOMER, bareDetails(), NO_DEFAULT_SERVICE_TIME, emptyDate(YESTERDAY), TODAY, NOW),
                    new DateInPast(YESTERDAY));
        }

        @Test
        void GivenADateTooFarAheadAndAWindowOffIt_WhenPlaced_ThenTheDateIsRefusedFirst() {
            assertRefused(
                    () -> Order.place(
                            ORDER,
                            CUSTOMER,
                            details(TOMORROW),
                            NO_DEFAULT_SERVICE_TIME,
                            emptyDate(OVER_A_YEAR_AHEAD),
                            TODAY,
                            NOW),
                    new DateTooFarAhead(OVER_A_YEAR_AHEAD, A_YEAR_AHEAD));
        }
    }

    @Nested
    class Changing {

        @Test
        void GivenAClockThatSteppedBack_WhenChanged_ThenTheChangeIsRecordedAtTheJoinTime() {
            Order order = anOrder().build();

            order.change(changeOn(TOMORROW), NO_FACT, STEPPED_BACK);

            assertThat(order.lastChangedAt()).isEqualTo(NOW);
            assertThat(order.placedAt()).isEqualTo(NOW);
        }

        @Test
        void GivenAnActiveOrder_WhenChanged_ThenItHoldsTheNewValuesAndTheChangeTime() {
            Order order = anOrder().build();

            OrderDescription before = OrderDescription.of(order);
            OrderChange change = changeOn(TOMORROW);

            order.change(change, NO_FACT, LATER);

            assertThat(OrderDescription.of(order))
                    .isEqualTo(new OrderDescription(
                            before.id(),
                            before.customer(),
                            before.date(),
                            change.window(),
                            change.weight(),
                            change.volume(),
                            change.serviceTime(),
                            change.priority(),
                            change.leaveAtDoor(),
                            before.reference(),
                            change.recipient(),
                            change.note(),
                            change.access(),
                            before.attempt(),
                            before.state(),
                            false,
                            before.placedAt(),
                            LATER));
            assertThat(order.pendingEvents()).isEmpty();
        }

        @Test
        void GivenAWindowOnAnotherDate_WhenChanged_ThenWindowNotOnDate() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.change(changeOn(NEXT_WEEK), NO_FACT, LATER),
                    new WindowNotOnDate(changeOn(NEXT_WEEK).window(), TOMORROW));
        }

        @Test
        void GivenAnArrivedStop_WhenChanged_ThenStopAlreadyHasFact() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.change(changeOn(TOMORROW), new StopState.Arrived(Attempt.FIRST), LATER),
                    new StopAlreadyHasFact(ORDER));
        }

        @Test
        void GivenAFactOnlyOnAnEarlierAttempt_WhenChanged_ThenItIsChanged() {
            Order order = anOrder().atAttempt(2).build();

            order.change(changeOn(TOMORROW), new StopState.Failed(Attempt.FIRST), LATER);

            assertThat(order.lastChangedAt()).isEqualTo(LATER);
        }
    }

    @Nested
    class Rescheduling {

        @Test
        void GivenAnActiveOrder_WhenRescheduled_ThenItMovesAndRaisesOrderRescheduled() {
            Order order = anOrder().build();

            order.reschedule(tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), NO_FACT, TODAY, LATER);

            assertThat(order.date()).isEqualTo(NEXT_WEEK);
            assertThat(order.window()).isEqualTo(tenToNoon(NEXT_WEEK));
            assertThat(order.attempt()).isEqualTo(Attempt.FIRST);
            assertThat(order.lastChangedAt()).isEqualTo(LATER);
            assertThat(order.pendingEvents())
                    .containsExactly(new OrderRescheduled(
                            new EventId("OrderRescheduled", ORDER.value(), Version.of(1), 0),
                            LATER,
                            ORDER,
                            TOMORROW,
                            NEXT_WEEK,
                            1));
        }

        @Test
        void GivenAnOrderPlacedThenRescheduled_WhenItsJoinTimeIsRead_ThenItIsTheRescheduleTime() {
            Order order = anOrder().build();

            order.reschedule(tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), NO_FACT, TODAY, LATER);

            assertThat(order.placedAt()).isEqualTo(LATER);
        }

        @Test
        void GivenItsOwnDate_WhenRescheduled_ThenAlreadyOnThatDate() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(tenToNoon(TOMORROW), emptyDate(TOMORROW), NO_FACT, TODAY, LATER),
                    new AlreadyOnThatDate(TOMORROW));
        }

        @Test
        void GivenAPastDate_WhenRescheduled_ThenDateInPast() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(tenToNoon(YESTERDAY), emptyDate(YESTERDAY), NO_FACT, TODAY, LATER),
                    new DateInPast(YESTERDAY));
        }

        @Test
        void GivenADateOneYearAhead_WhenRescheduled_ThenItMoves() {
            Order order = anOrder().build();

            order.reschedule(tenToNoon(A_YEAR_AHEAD), emptyDate(A_YEAR_AHEAD), NO_FACT, TODAY, LATER);

            assertThat(order.date()).isEqualTo(A_YEAR_AHEAD);
        }

        @Test
        void GivenADateOneYearAndADayAhead_WhenRescheduled_ThenDateTooFarAhead() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(
                            tenToNoon(OVER_A_YEAR_AHEAD), emptyDate(OVER_A_YEAR_AHEAD), NO_FACT, TODAY, LATER),
                    new DateTooFarAhead(OVER_A_YEAR_AHEAD, A_YEAR_AHEAD));
        }

        @Test
        void GivenAWindowOffTheNewDate_WhenRescheduled_ThenWindowNotOnDate() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(tenToNoon(TOMORROW), emptyDate(NEXT_WEEK), NO_FACT, TODAY, LATER),
                    new WindowNotOnDate(tenToNoon(TOMORROW), NEXT_WEEK));
        }

        @Test
        void GivenItsReferenceTakenOnTheNewDate_WhenRescheduled_ThenDuplicateOrderReference() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(
                            tenToNoon(NEXT_WEEK), dateWithReference(NEXT_WEEK, REFERENCE), NO_FACT, TODAY, LATER),
                    new DuplicateOrderReference(NEXT_WEEK));
        }

        @Test
        void GivenAFullNewDate_WhenRescheduled_ThenDateFull() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(tenToNoon(NEXT_WEEK), dateWithOrders(NEXT_WEEK, 200), NO_FACT, TODAY, LATER),
                    new DateFull(NEXT_WEEK, 200));
        }

        @Test
        void GivenADeliveredStop_WhenRescheduled_ThenStopAlreadyHasFact() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.reschedule(
                            tenToNoon(NEXT_WEEK),
                            emptyDate(NEXT_WEEK),
                            new StopState.Delivered(Attempt.FIRST),
                            TODAY,
                            LATER),
                    new StopAlreadyHasFact(ORDER));
        }
    }

    @Nested
    class Cancelling {

        @Test
        void GivenAClockThatSteppedBack_WhenCancelled_ThenTheCancellationIsRecordedAtTheJoinTime() {
            Order order = anOrder().build();

            order.cancel(NO_FACT, STEPPED_BACK);

            assertThat(order.state()).isEqualTo(new Order.State.Cancelled(NOW));
            assertThat(order.lastChangedAt()).isEqualTo(NOW);
            assertThat(order.pendingEvents())
                    .containsExactly(new OrderCancelled(
                            new EventId("OrderCancelled", ORDER.value(), Version.of(1), 0), NOW, ORDER, TOMORROW, 1));
        }

        @Test
        void GivenAnActiveOrder_WhenCancelled_ThenItIsCancelledAndRaisesOrderCancelled() {
            Order order = anOrder().build();

            order.cancel(NO_FACT, LATER);

            assertThat(order.isCancelled()).isTrue();
            assertThat(order.state()).isEqualTo(new Order.State.Cancelled(LATER));
            assertThat(order.lastChangedAt()).isEqualTo(LATER);
            assertThat(order.pendingEvents())
                    .containsExactly(new OrderCancelled(
                            new EventId("OrderCancelled", ORDER.value(), Version.of(1), 0), LATER, ORDER, TOMORROW, 1));
        }

        @Test
        void GivenACancelledOrder_WhenCancelled_ThenOrderAlreadyCancelled() {
            Order order = anOrder().cancelledAt(NOW).build();

            assertRefusedUnchanged(order, () -> order.cancel(NO_FACT, LATER), new OrderAlreadyCancelled(ORDER));
        }

        @Test
        void GivenAnArrivedStop_WhenCancelled_ThenStopAlreadyHasFact() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.cancel(new StopState.Arrived(Attempt.FIRST), LATER),
                    new StopAlreadyHasFact(ORDER));
        }
    }

    @Nested
    class PuttingBack {

        @Test
        void GivenAClockThatSteppedBack_WhenPutBackOnItsOwnDate_ThenThePutBackIsRecordedAtTheJoinTime() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(TOMORROW), emptyDate(TOMORROW), TODAY, STEPPED_BACK);

            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.lastChangedAt()).isEqualTo(NOW);
            assertThat(order.placedAt()).isEqualTo(NOW);
        }

        @Test
        void GivenAFailedOrder_WhenPutBackOnAnotherDate_ThenItStartsTheNextAttemptThereAndRaisesOrderPutBack() {
            Order order = anOrder().build();

            order.putBack(
                    new Placement.Planned(Attempt.FIRST, PlanStatus.IN_FORCE),
                    FAILED_FIRST,
                    tenToNoon(NEXT_WEEK),
                    emptyDate(NEXT_WEEK),
                    TODAY,
                    LATER);

            assertThat(order.date()).isEqualTo(NEXT_WEEK);
            assertThat(order.window()).isEqualTo(tenToNoon(NEXT_WEEK));
            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.lastChangedAt()).isEqualTo(LATER);
            assertThat(order.pendingEvents())
                    .containsExactly(new OrderPutBack(
                            new EventId("OrderPutBack", ORDER.value(), Version.of(1), 0),
                            LATER,
                            ORDER,
                            TOMORROW,
                            NEXT_WEEK,
                            1));
        }

        @Test
        void GivenADroppedOrder_WhenPutBackOnAnotherDate_ThenItStartsTheNextAttemptAndRaisesOrderPutBack() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), TODAY, LATER);

            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.date()).isEqualTo(NEXT_WEEK);
            assertThat(order.pendingEvents())
                    .containsExactly(new OrderPutBack(
                            new EventId("OrderPutBack", ORDER.value(), Version.of(1), 0),
                            LATER,
                            ORDER,
                            TOMORROW,
                            NEXT_WEEK,
                            1));
        }

        @Test
        void GivenAnOrderOnItsSecondAttempt_WhenPutBackOnAnotherDate_ThenOrderPutBackNamesTheSecondAttempt() {
            Order order = anOrder().atAttempt(2).build();

            order.putBack(
                    new Placement.Dropped(Attempt.of(2), PlanStatus.IN_FORCE),
                    NO_FACT,
                    tenToNoon(NEXT_WEEK),
                    emptyDate(NEXT_WEEK),
                    TODAY,
                    LATER);

            assertThat(order.attempt()).isEqualTo(Attempt.of(3));
            assertThat(order.pendingEvents())
                    .extracting(event -> ((OrderPutBack) event).attempt())
                    .containsExactly(2);
        }

        @Test
        void GivenADroppedOrder_WhenPutBackOnAnotherDate_ThenItsJoinTimeIsThePutBackTime() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), TODAY, LATER);

            assertThat(order.placedAt()).isEqualTo(LATER);
        }

        @Test
        void GivenADroppedOrder_WhenPutBackOnItsOwnDate_ThenItKeepsTheTimeItJoinedTheDate() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(TOMORROW), emptyDate(TOMORROW), TODAY, LATER);

            assertThat(order.placedAt()).isEqualTo(NOW);
            assertThat(order.lastChangedAt()).isEqualTo(LATER);
        }

        @Test
        void GivenADroppedOrder_WhenPutBackOnItsOwnDate_ThenItStartsTheNextAttemptWithNoEvent() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(TOMORROW), emptyDate(TOMORROW), TODAY, LATER);

            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.date()).isEqualTo(TOMORROW);
            assertThat(order.pendingEvents()).isEmpty();
        }

        @Test
        void GivenADroppedOrderOnAFullDate_WhenPutBackOnItsOwnDate_ThenItDoesNotCountAgain() {
            Order order = anOrder().build();

            order.putBack(
                    DROPPED_IN_FORCE,
                    NO_FACT,
                    tenToNoon(TOMORROW),
                    dateWithOrdersAnd(TOMORROW, 199, ORDER),
                    TODAY,
                    LATER);

            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.date()).isEqualTo(TOMORROW);
        }

        @Test
        void GivenADroppedOrderWithAReference_WhenPutBackOnItsOwnDate_ThenItsOwnReferenceDoesNotCount() {
            Order order = anOrder().build();
            DateCapacity holdingItself = DateCapacity.readUnderLock(
                    TOMORROW, List.of(new DateCapacity.DatedOrder(ORDER, Optional.of(REFERENCE))));

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(TOMORROW), holdingItself, TODAY, LATER);

            assertThat(order.attempt()).isEqualTo(Attempt.of(2));
            assertThat(order.reference()).contains(REFERENCE);
        }

        @Test
        void GivenADroppedOrderOnAFullOtherDate_WhenPutBack_ThenDateFull() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(
                            DROPPED_IN_FORCE,
                            NO_FACT,
                            tenToNoon(NEXT_WEEK),
                            dateWithOrders(NEXT_WEEK, 200),
                            TODAY,
                            LATER),
                    new DateFull(NEXT_WEEK, 200));
        }

        @Test
        void GivenItsReferenceTakenOnTheTargetDate_WhenPutBack_ThenDuplicateOrderReference() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(
                            DROPPED_IN_FORCE,
                            NO_FACT,
                            tenToNoon(NEXT_WEEK),
                            dateWithReference(NEXT_WEEK, REFERENCE),
                            TODAY,
                            LATER),
                    new DuplicateOrderReference(NEXT_WEEK));
        }

        static Stream<Arguments> statusesThatAreNotPutBack() {
            return Stream.of(
                    Arguments.of(
                            new Placement.Planned(Attempt.FIRST, PlanStatus.IN_FORCE), NO_FACT, OrderStatus.PLANNED),
                    Arguments.of(NOT_PLACED, NO_FACT, OrderStatus.UNPLANNED),
                    Arguments.of(
                            new Placement.Planned(Attempt.FIRST, PlanStatus.IN_FORCE),
                            new StopState.Delivered(Attempt.FIRST),
                            OrderStatus.DELIVERED),
                    Arguments.of(
                            new Placement.Dropped(Attempt.FIRST, PlanStatus.CANCELLED),
                            NO_FACT,
                            OrderStatus.UNPLANNED));
        }

        @ParameterizedTest(name = "{2}")
        @MethodSource("statusesThatAreNotPutBack")
        void GivenAnOrderNeitherFailedNorDropped_WhenPutBack_ThenOnlyFailedOrDroppedOrdersArePutBack(
                Placement placement, StopState progress, OrderStatus status) {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(placement, progress, tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), TODAY, LATER),
                    new OnlyFailedOrDroppedOrdersArePutBack(status));
        }

        @Test
        void GivenAPastTargetDate_WhenPutBack_ThenDateInPast() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(
                            DROPPED_IN_FORCE, NO_FACT, tenToNoon(YESTERDAY), emptyDate(YESTERDAY), TODAY, LATER),
                    new DateInPast(YESTERDAY));
        }

        @Test
        void GivenATargetDateOneYearAhead_WhenPutBack_ThenItMoves() {
            Order order = anOrder().build();

            order.putBack(DROPPED_IN_FORCE, NO_FACT, tenToNoon(A_YEAR_AHEAD), emptyDate(A_YEAR_AHEAD), TODAY, LATER);

            assertThat(order.date()).isEqualTo(A_YEAR_AHEAD);
        }

        @Test
        void GivenATargetDateOneYearAndADayAhead_WhenPutBack_ThenDateTooFarAhead() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(
                            DROPPED_IN_FORCE,
                            NO_FACT,
                            tenToNoon(OVER_A_YEAR_AHEAD),
                            emptyDate(OVER_A_YEAR_AHEAD),
                            TODAY,
                            LATER),
                    new DateTooFarAhead(OVER_A_YEAR_AHEAD, A_YEAR_AHEAD));
        }

        @Test
        void GivenAWindowOffTheTargetDate_WhenPutBack_ThenWindowNotOnDate() {
            Order order = anOrder().build();

            assertRefusedUnchanged(
                    order,
                    () -> order.putBack(
                            DROPPED_IN_FORCE, NO_FACT, tenToNoon(TOMORROW), emptyDate(NEXT_WEEK), TODAY, LATER),
                    new WindowNotOnDate(tenToNoon(TOMORROW), NEXT_WEEK));
        }
    }

    @Nested
    class Anonymizing {

        private final DeliveryDate longAgo = DeliveryDate.of(TODAY.minusDays(Order.RETENTION_DAYS));

        @Test
        void GivenAnOrder90DaysPastItsDate_WhenAnonymized_ThenItsPersonalFieldsAreGoneAndItsFiguresStay() {
            Order order = anOrder().on(longAgo).build();

            order.anonymize(TODAY);

            assertThat(order.isAnonymized()).isTrue();
            assertThat(order.recipient()).isEqualTo(Recipient.NONE);
            assertThat(order.note()).isEmpty();
            assertThat(order.access()).isEqualTo(AccessDetails.NONE);
            assertThat(order.reference()).isEmpty();
            assertThat(order.weight()).isEqualTo(kilograms("12.5"));
            assertThat(order.customer()).isEqualTo(CUSTOMER);
            assertThat(order.pendingEvents()).isEmpty();
        }

        @Test
        void GivenAnOrder89DaysPastItsDate_WhenAnonymized_ThenRetentionNotOver() {
            Order order = anOrder().on(longAgo).build();

            assertRefusedUnchanged(order, () -> order.anonymize(TODAY.minusDays(1)), new RetentionNotOver());
        }

        @Test
        void GivenAnAnonymizedOrder_WhenAnonymized_ThenOrderAnonymized() {
            Order order = anOrder().on(longAgo).anonymized().build();

            assertRefusedUnchanged(order, () -> order.anonymize(TODAY), new OrderAnonymized(ORDER));
        }
    }

    /** Each state × each command: the command is taken, or refused with the named error. */
    @Nested
    class Lifecycle {

        private static final DeliveryDate OLD = DeliveryDate.of(TODAY.minusDays(Order.RETENTION_DAYS));

        enum OrderState {
            ACTIVE,
            CANCELLED,
            ANONYMIZED
        }

        enum Command {
            CHANGE(order -> order.change(changeOn(OLD), NO_FACT, LATER), (before, order) -> {
                assertThat(order.window()).isEqualTo(changeOn(OLD).window());
                assertThat(order.lastChangedAt()).isEqualTo(LATER);
                assertThat(order.pendingEvents()).isEmpty();
            }),
            RESCHEDULE(
                    order -> order.reschedule(tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), NO_FACT, TODAY, LATER),
                    (before, order) -> {
                        assertThat(order.date()).isEqualTo(NEXT_WEEK);
                        assertThat(order.pendingEvents())
                                .containsExactly(new OrderRescheduled(
                                        new EventId("OrderRescheduled", ORDER.value(), Version.of(1), 0),
                                        LATER,
                                        ORDER,
                                        OLD,
                                        NEXT_WEEK,
                                        1));
                    }),
            CANCEL(order -> order.cancel(NO_FACT, LATER), (before, order) -> {
                assertThat(order.state()).isEqualTo(new Order.State.Cancelled(LATER));
                assertThat(order.pendingEvents())
                        .containsExactly(new OrderCancelled(
                                new EventId("OrderCancelled", ORDER.value(), Version.of(1), 0), LATER, ORDER, OLD, 1));
            }),
            PUT_BACK(
                    order -> order.putBack(
                            NOT_PLACED, FAILED_FIRST, tenToNoon(NEXT_WEEK), emptyDate(NEXT_WEEK), TODAY, LATER),
                    (before, order) -> {
                        assertThat(order.attempt()).isEqualTo(Attempt.of(2));
                        assertThat(order.date()).isEqualTo(NEXT_WEEK);
                        assertThat(order.pendingEvents())
                                .containsExactly(new OrderPutBack(
                                        new EventId("OrderPutBack", ORDER.value(), Version.of(1), 0),
                                        LATER,
                                        ORDER,
                                        OLD,
                                        NEXT_WEEK,
                                        1));
                    }),
            ANONYMIZE(order -> order.anonymize(TODAY), (before, order) -> {
                OrderDescription after = OrderDescription.of(order);
                assertThat(after.anonymized()).isTrue();
                assertThat(after.reference()).isEmpty();
                assertThat(after.state()).isEqualTo(before.state());
                assertThat(order.pendingEvents()).isEmpty();
            });

            private final Consumer<Order> call;
            private final BiConsumer<OrderDescription, Order> expected;

            Command(Consumer<Order> call, BiConsumer<OrderDescription, Order> expected) {
                this.call = call;
                this.expected = expected;
            }
        }

        private static Order orderInState(OrderState state) {
            OrderBuilder builder = anOrder().on(OLD);
            return switch (state) {
                case ACTIVE -> builder.build();
                case CANCELLED -> builder.cancelledAt(NOW).build();
                case ANONYMIZED -> builder.anonymized().build();
            };
        }

        static Stream<Arguments> matrix() {
            OrdersError cancelled = new OrderAlreadyCancelled(ORDER);
            OrdersError anonymized = new OrderAnonymized(ORDER);
            return Stream.of(
                    Arguments.of(OrderState.ACTIVE, Command.CHANGE, null),
                    Arguments.of(OrderState.ACTIVE, Command.RESCHEDULE, null),
                    Arguments.of(OrderState.ACTIVE, Command.CANCEL, null),
                    Arguments.of(OrderState.ACTIVE, Command.PUT_BACK, null),
                    Arguments.of(OrderState.ACTIVE, Command.ANONYMIZE, null),
                    Arguments.of(OrderState.CANCELLED, Command.CHANGE, cancelled),
                    Arguments.of(OrderState.CANCELLED, Command.RESCHEDULE, cancelled),
                    Arguments.of(OrderState.CANCELLED, Command.CANCEL, cancelled),
                    Arguments.of(OrderState.CANCELLED, Command.PUT_BACK, cancelled),
                    Arguments.of(OrderState.CANCELLED, Command.ANONYMIZE, null),
                    Arguments.of(OrderState.ANONYMIZED, Command.CHANGE, anonymized),
                    Arguments.of(OrderState.ANONYMIZED, Command.RESCHEDULE, anonymized),
                    Arguments.of(OrderState.ANONYMIZED, Command.CANCEL, anonymized),
                    Arguments.of(OrderState.ANONYMIZED, Command.PUT_BACK, anonymized),
                    Arguments.of(OrderState.ANONYMIZED, Command.ANONYMIZE, anonymized));
        }

        @ParameterizedTest(name = "{0} × {1} → {2}")
        @MethodSource("matrix")
        void GivenAnOrderInEachState_WhenEachCommandRuns_ThenItTakesItsResultOrIsRefusedByName(
                OrderState state, Command command, @Nullable OrdersError expected) {
            Order order = orderInState(state);

            if (expected == null) {
                OrderDescription before = OrderDescription.of(order);
                command.call.accept(order);
                command.expected.accept(before, order);
            } else {
                assertRefusedUnchanged(order, () -> command.call.accept(order), expected);
            }
        }
    }
}
