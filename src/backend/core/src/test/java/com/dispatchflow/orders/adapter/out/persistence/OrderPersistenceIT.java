package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.CapacityDescription;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderChange;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDescription;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.Placement;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.orders.domain.StopState;
import com.dispatchflow.orders.events.OrderCancelled;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * {@link OrderRepository} against a real PostgreSQL (ADR-126, ADR-127): what an order stores and
 * loads as, the version and its events, a date's capacity and its lock, the orders due for
 * anonymization, a date's uncancelled orders, a customer's orders not yet anonymized, and the
 * stored states the load check and the schema refuse.
 *
 * <p>The database is shared with other test classes and a test's orders stay in it, and the
 * retention lookup reads every order. So test {@code n} keys its own orders and customers ({@code
 * orderId(n, o)}, {@code customerId(n)}), works on its own delivery date, {@code dateOf(n)}, whose
 * neighbouring days no other test uses, and reads only its own orders out of a lookup's answer.
 * The retention test takes {@code dateOf(n)} as today and dates its orders 89 to 100 days before
 * it.
 */
@IntegrationTest
class OrderPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6f72_6472L;
    private static final LocalDate FIRST_DAY = LocalDate.of(2032, 1, 5);
    private static final int DAYS_APART = 3;
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final ExternalReference REFERENCE =
            ExternalReference.of("SHOP-1001").orElseThrow();
    private static final Recipient RECIPIENT =
            new Recipient(Optional.of(ContactName.of("דנה לוי")), Optional.of(PhoneNumber.ofStored("+972523456789")));
    private static final AccessDetails ACCESS = AccessDetails.of("3", "12", "1234#");
    private static final DriverNote NOTE = DriverNote.of("לא לצלצל").orElseThrow();
    private static final StopState NO_FACT = new StopState.NoFact();

    @Autowired
    private OrderRepository repository;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private RecordedEvents events;

    @BeforeEach
    void forgetEarlierEvents() {
        events.clear();
    }

    // --- round trips (ADR-127 decision 1)

    /** The states an order stores and loads in, reached through commands. */
    enum Scenario {
        PLACED,
        PLACED_BARE,
        CHANGED,
        RESCHEDULED,
        PUT_BACK,
        CANCELLED,
        ANONYMIZED
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void GivenAnOrder_WhenAddedAndLoadedInAnotherTransaction_ThenEveryPartComesBackAsAdded(Scenario scenario) {
        int n = 1 + scenario.ordinal();
        Order added = transactions.inTransaction(() -> {
            Order order = switch (scenario) {
                case PLACED -> placedOrder(n, 1);
                case PLACED_BARE -> placedOrderWith(n, 1, dateOf(n), bareDetails());
                case CHANGED -> changedOrder(n);
                case RESCHEDULED -> rescheduledOrder(n);
                case PUT_BACK -> putBackOrder(n);
                case CANCELLED -> cancelledOrder(n, 1);
                case ANONYMIZED -> anonymizedOrder(n, 1);
            };
            repository.add(order);
            return order;
        });

        Order loaded =
                transactions.inTransaction(() -> repository.find(orderId(n, 1)).orElseThrow());

        assertThat(OrderDescription.of(loaded)).isEqualTo(OrderDescription.of(added));
        assertThat(loaded.id()).isEqualTo(orderId(n, 1));
        assertThat(loaded.date()).isEqualTo(added.date());
        assertThat(loaded.window()).isEqualTo(added.window());
        assertThat(loaded.attempt()).isEqualTo(added.attempt());
        assertThat(loaded.isCancelled()).isEqualTo(added.isCancelled());
        assertThat(loaded.reference()).isEqualTo(added.reference());
        assertThat(loaded.placedAt()).isEqualTo(added.placedAt());
        assertThat(loaded.version()).isEqualTo(Version.of(0));
        assertThat(loaded.pendingEvents()).isEmpty();
    }

    @Test
    void GivenNoOrderWithAnId_WhenItIsLoaded_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> repository.find(orderId(8, 1))))
                .isEmpty();
    }

    // --- versions, events and conflicts

    @Test
    void GivenAnAddedOrder_WhenItChangesAndIsThenCancelled_ThenTheVersionIsZeroThenOneThenTwoAndTheEventCarriesIt() {
        int n = 9;
        transactions.inTransaction(() -> repository.add(placedOrder(n, 1)));
        long added = storedVersion(n, 1);

        transactions.inTransaction(() -> {
            Order order = repository.find(orderId(n, 1)).orElseThrow();
            order.change(orderChangeOn(dateOf(n)), NO_FACT, minutesAfterEight(n, 1));
            repository.save(order);
        });
        long changed = storedVersion(n, 1);
        transactions.inTransaction(() -> {
            Order order = repository.find(orderId(n, 1)).orElseThrow();
            order.cancel(NO_FACT, minutesAfterEight(n, 2));
            repository.save(order);
        });

        assertThat(List.of(added, changed, storedVersion(n, 1))).containsExactly(0L, 1L, 2L);
        assertThat(events.committed())
                .containsExactly(new OrderCancelled(
                        new EventId("OrderCancelled", orderId(n, 1).value(), Version.of(2), 0),
                        minutesAfterEight(n, 2),
                        orderId(n, 1),
                        dateOf(n),
                        1));
    }

    @Test
    void GivenTwoTransactionsOnOneOrder_WhenTheLaterOneSaves_ThenStaleVersionAndTheFirstChangeStands() {
        int n = 10;
        transactions.inTransaction(() -> repository.add(placedOrder(n, 1)));

        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    Order mine = repository.find(orderId(n, 1)).orElseThrow();
                    transactions.inANewTransaction(() -> {
                        Order theirs = repository.find(orderId(n, 1)).orElseThrow();
                        theirs.change(orderChangeOn(dateOf(n)), NO_FACT, minutesAfterEight(n, 1));
                        repository.save(theirs);
                    });
                    mine.cancel(NO_FACT, minutesAfterEight(n, 2));
                    repository.save(mine);
                }))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("Order");
                    assertThat(stale.id()).isEqualTo(orderId(n, 1).value());
                });

        Order stored =
                transactions.inTransaction(() -> repository.find(orderId(n, 1)).orElseThrow());
        assertThat(stored.version()).isEqualTo(Version.of(1));
        assertThat(stored.isCancelled()).isFalse();
        assertThat(stored.lastChangedAt()).isEqualTo(minutesAfterEight(n, 1));
    }

    @Test
    void GivenAStoredOrder_WhenRescheduledAndSaved_ThenTheTimeItJoinedTheNewDateIsStored() {
        int n = 11;
        transactions.inTransaction(() -> repository.add(placedOrder(n, 1)));
        DeliveryDate next = DeliveryDate.of(dateOf(n).value().plusDays(1));

        transactions.inTransaction(() -> {
            Order stored = repository.find(orderId(n, 1)).orElseThrow();
            stored.reschedule(
                    tenToNoon(next),
                    repository.readCapacityUnderLock(next),
                    NO_FACT,
                    dateOf(n).value(),
                    minutesAfterEight(n, 5));
            repository.save(stored);
        });

        Order loaded =
                transactions.inTransaction(() -> repository.find(orderId(n, 1)).orElseThrow());
        assertThat(loaded.date()).isEqualTo(next);
        assertThat(loaded.placedAt()).isEqualTo(minutesAfterEight(n, 5));
        assertThat(loaded.lastChangedAt()).isEqualTo(minutesAfterEight(n, 5));
    }

    // --- a date's capacity under its lock (BR-101, BR-113, FR-211)

    @Test
    void GivenADatesOrdersOneOfThemCancelled_WhenItsCapacityIsRead_ThenItCountsTheUncancelledAndTheirReferences() {
        int n = 20;
        ExternalReference cancelledReference =
                ExternalReference.of("SHOP-CANCELLED").orElseThrow();
        ExternalReference otherDatesReference =
                ExternalReference.of("SHOP-ELSEWHERE").orElseThrow();
        transactions.inTransaction(() -> {
            repository.add(placedOrder(n, 1));
            repository.add(placedOrderWith(n, 2, dateOf(n), bareDetails()));
            Order cancelled = placedOrderWith(n, 3, dateOf(n), detailsWithReference(cancelledReference));
            cancelled.cancel(NO_FACT, minutesAfterEight(n, 1));
            repository.add(cancelled);
            repository.add(
                    placedOrderWith(n, 4, dateOf(n).value().plusDays(1), detailsWithReference(otherDatesReference)));
        });

        CapacityDescription capacity = transactions.inTransaction(() -> CapacityDescription.of(
                repository.readCapacityUnderLock(dateOf(n)),
                List.of(orderId(n, 1), orderId(n, 2), orderId(n, 3), orderId(n, 4)),
                List.of(REFERENCE, cancelledReference, otherDatesReference)));

        assertThat(capacity)
                .isEqualTo(
                        new CapacityDescription(dateOf(n), 2, Set.of(orderId(n, 1), orderId(n, 2)), Set.of(REFERENCE)));
    }

    @Test
    void GivenADateWithNoOrder_WhenItsCapacityIsRead_ThenItCountsNone() {
        int n = 21;

        assertThat(transactions.inTransaction(() ->
                        CapacityDescription.of(repository.readCapacityUnderLock(dateOf(n)), List.of(), List.of())))
                .isEqualTo(new CapacityDescription(dateOf(n), 0, Set.of(), Set.of()));
    }

    /** A lock taken in a transaction of the call's own would be gone before the caller acts. */
    @Test
    void GivenNoTransaction_WhenADatesCapacityIsReadUnderLock_ThenTheCallIsRefused() {
        assertThatThrownBy(() -> repository.readCapacityUnderLock(dateOf(23)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void GivenATransactionHoldingADatesCapacity_WhenAnotherReadsIt_ThenItCannotTakeTheDatesLockButAnotherDatesIsFree() {
        int n = 22;

        transactions.inTransaction(() -> {
            repository.readCapacityUnderLock(dateOf(n));
            assertThatThrownBy(() -> transactions.inANewTransaction(() -> {
                        setShortLockTimeout();
                        repository.readCapacityUnderLock(dateOf(n));
                    }))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            transactions.inANewTransaction(() -> {
                setShortLockTimeout();
                assertThat(repository
                                .readCapacityUnderLock(
                                        DeliveryDate.of(dateOf(n).value().plusDays(1)))
                                .date())
                        .isEqualTo(DeliveryDate.of(dateOf(n).value().plusDays(1)));
            });
        });

        // The lock went with the transaction that held it.
        transactions.inTransaction(() -> {
            setShortLockTimeout();
            assertThat(repository.readCapacityUnderLock(dateOf(n)).date()).isEqualTo(dateOf(n));
        });
    }

    // --- the orders due for anonymization (NFR-257, ADR-075)

    @Test
    void
            GivenOrdersDatedAroundNinetyDaysAgo_WhenTheDueOnesAreListed_ThenThoseNinetyDaysOldOrMoreAndNotAnonymizedAreDue() {
        int n = 30;
        LocalDate today = dateOf(n).value();
        transactions.inTransaction(() -> {
            repository.add(placedOrderWith(n, 1, today.minusDays(Order.RETENTION_DAYS), bareDetails()));
            repository.add(placedOrderWith(n, 2, today.minusDays(Order.RETENTION_DAYS - 1), bareDetails()));
            Order cancelled = placedOrderWith(n, 3, today.minusDays(Order.RETENTION_DAYS + 5), bareDetails());
            cancelled.cancel(NO_FACT, minutesAfterEight(n, 1));
            repository.add(cancelled);
            Order anonymized = placedOrderWith(n, 4, today.minusDays(Order.RETENTION_DAYS + 10), bareDetails());
            anonymized.anonymize(today);
            repository.add(anonymized);
        });
        Set<OrderId> ours = Set.of(orderId(n, 1), orderId(n, 2), orderId(n, 3), orderId(n, 4));

        List<OrderId> due = transactions.inTransaction(() -> repository.listIdsDueForAnonymization(today));

        assertThat(due).filteredOn(ours::contains).containsExactlyInAnyOrder(orderId(n, 1), orderId(n, 3));
    }

    // --- a date's uncancelled orders (FR-62)

    @Test
    void GivenADatesOrdersOneOfThemCancelled_WhenItsUncancelledOrdersAreRead_ThenTheOthersComeWhole() {
        int n = 40;
        List<Order> added = transactions.inTransaction(() -> {
            Order first = placedOrder(n, 1);
            Order second = placedOrderWith(n, 2, dateOf(n), bareDetails());
            Order cancelled = cancelledOrder(n, 3);
            repository.add(first);
            repository.add(second);
            repository.add(cancelled);
            repository.add(placedOrderWith(n, 4, dateOf(n).value().plusDays(1), bareDetails()));
            return List.of(first, second);
        });

        List<Order> uncancelled = transactions.inTransaction(() -> repository.listUncancelledOn(dateOf(n)));

        assertThat(uncancelled.stream().map(OrderDescription::of))
                .containsExactlyInAnyOrderElementsOf(
                        added.stream().map(OrderDescription::of).toList());
    }

    @Test
    void GivenADateWithNoOrder_WhenItsUncancelledOrdersAreRead_ThenThereAreNone() {
        assertThat(transactions.inTransaction(() -> repository.listUncancelledOn(dateOf(41))))
                .isEmpty();
    }

    // --- a customer's orders not yet anonymized (FR-305)

    @Test
    void GivenACustomersOrdersInEveryState_WhenThoseNotAnonymizedAreRead_ThenTheCancelledOnesAreAmongThem() {
        int n = 50;
        transactions.inTransaction(() -> {
            // Only order 1 carries the reference: a date's uncancelled orders never share one
            // (FR-211).
            repository.add(placedOrder(n, 1));
            Order cancelled = placedOrderWith(n, 2, dateOf(n), bareDetails());
            cancelled.cancel(NO_FACT, minutesAfterEight(n, 1));
            repository.add(cancelled);
            Order anonymized = placedOrderWith(n, 3, dateOf(n), bareDetails());
            anonymized.anonymize(dateOf(n).value().plusDays(Order.RETENTION_DAYS));
            repository.add(anonymized);
            repository.add(placedOrderFor(100 + n, n, 4, dateOf(n), bareDetails()));
        });

        assertThat(transactions.inTransaction(() -> repository.listIdsNotAnonymizedOf(customerId(n))))
                .containsExactlyInAnyOrder(orderId(n, 1), orderId(n, 2));
        assertThat(transactions.inTransaction(() -> repository.listIdsNotAnonymizedOf(customerId(200 + n))))
                .isEmpty();
    }

    // --- the load check (ADR-127 decision 1): the damaged stored states it refuses

    static Stream<Arguments> damagedRows() {
        return Stream.of(
                Arguments.of(
                        "a window off the order's date",
                        1_001,
                        Base.PLACED,
                        "starts_at = starts_at + interval '7 days', ends_at = ends_at + interval '7 days'",
                        "the window lies off the order's date"),
                Arguments.of(
                        "a cancellation after the last change",
                        1_006,
                        Base.CANCELLED,
                        "cancelled_at = last_changed_at + interval '1 second'",
                        "the order was cancelled after its last change"),
                Arguments.of(
                        "a join to its date after the last change",
                        1_008,
                        Base.PLACED,
                        "placed_at = last_changed_at + interval '1 second'",
                        "the order joined its date after its last change"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedRows")
    void GivenAStoredOrderBreakingAnInvariantAtRest_WhenLoaded_ThenStoredStateInvalid(
            String broken, int n, Base base, String damage, String detail) {
        transactions.inTransaction(() -> repository.add(build(base, n)));

        // The damage and the load share a transaction, which the refused load rolls back.
        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    damage(jdbc, n, damage);
                    return repository.find(orderId(n, 1));
                }))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo("Order");
                    assertThat(invalid.detail()).isEqualTo(detail);
                });
        assertThat(transactions.inTransaction(() -> repository.find(orderId(n, 1))))
                .isPresent();
    }

    @Test
    void GivenAStoredReferenceTheRuleRefuses_WhenLoaded_ThenTheConvertersStoredStateInvalidIsTheCause() {
        int n = 1_007;
        transactions.inTransaction(() -> repository.add(placedOrder(n, 1)));

        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    damage(jdbc, n, "reference = ' '");
                    return repository.find(orderId(n, 1));
                }))
                .satisfies(thrown -> assertThat(StoredStates.findStoredStateInvalid(thrown))
                        .hasValueSatisfying(
                                invalid -> assertThat(invalid.subject()).isEqualTo("ExternalReference")));
    }

    static Stream<Arguments> damageTheSchemaForbids() {
        return Stream.of(
                Arguments.of(
                        "an active order with a cancellation time",
                        1_101,
                        Base.PLACED,
                        "cancelled_at = TIMESTAMPTZ '2032-01-05 08:00:00+00'"),
                Arguments.of(
                        "a cancelled order with no cancellation time", 1_102, Base.CANCELLED, "cancelled_at = NULL"),
                Arguments.of("an unknown state", 1_103, Base.PLACED, "state = 'HELD'"),
                Arguments.of("an order with no window", 1_104, Base.PLACED, "starts_at = NULL"),
                Arguments.of("an order with no time it joined its date", 1_106, Base.PLACED, "placed_at = NULL"),
                Arguments.of(
                        "an anonymized order with a recipient",
                        1_002,
                        Base.ANONYMIZED,
                        "recipient_name = 'דנה לוי', recipient_phone = '+972523456789'"),
                Arguments.of("an anonymized order with a note", 1_003, Base.ANONYMIZED, "note = 'לא לצלצל'"),
                Arguments.of(
                        "an anonymized order with access details",
                        1_004,
                        Base.ANONYMIZED,
                        "floor = '3', apartment = '12', entrance_code = '1234#'"),
                Arguments.of(
                        "an anonymized order with a reference", 1_005, Base.ANONYMIZED, "reference = 'SHOP-1001'"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damageTheSchemaForbids")
    void GivenAStoredOrder_WhenTheRowIsDamagedAsTheSchemaForbids_ThenTheDatabaseRefusesTheWrite(
            String broken, int n, Base base, String damage) {
        transactions.inTransaction(() -> repository.add(build(base, n)));

        assertThatThrownBy(() -> damage(owner, n, damage)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(transactions.inTransaction(() -> repository.find(orderId(n, 1))))
                .isPresent();
    }

    @Test
    void GivenTwoUncancelledOrdersOnADate_WhenOneIsGivenTheOthersReference_ThenTheDatabaseRefusesTheWrite() {
        int n = 1_105;
        transactions.inTransaction(() -> {
            repository.add(placedOrderWith(n, 1, dateOf(n), bareDetails()));
            repository.add(placedOrder(n, 2));
        });

        assertThatThrownBy(() -> damage(owner, n, "reference = 'SHOP-1001'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(transactions.inTransaction(
                        () -> repository.find(orderId(n, 1)).orElseThrow().reference()))
                .isEmpty();
    }

    /**
     * FR-211 counts only a date's uncancelled orders (ADR-102), so the schema's backstop lets an
     * order take a reference that a cancelled order of its date, or an order of another date, holds.
     */
    @Test
    void GivenAReferenceHeldByACancelledOrderAndByAnotherDatesOrder_WhenAnOrderOnTheDateTakesIt_ThenItIsStored() {
        int n = 60;
        DeliveryDate nextDay = DeliveryDate.of(dateOf(n).value().plusDays(1));
        transactions.inTransaction(() -> {
            repository.add(cancelledOrder(n, 1));
            repository.add(placedOrderWith(n, 2, nextDay, fullDetails(nextDay)));
        });

        transactions.inTransaction(() -> repository.add(placedOrder(n, 3)));

        assertThat(transactions.inTransaction(
                        () -> repository.find(orderId(n, 3)).orElseThrow().reference()))
                .contains(REFERENCE);
    }

    /** The valid states the damage cases start from, each order {@code orderId(n, 1)}. */
    enum Base {
        PLACED,
        CANCELLED,
        ANONYMIZED
    }

    // --- states, reached through the domain's commands

    /** Builds a damage case's base order, {@code orderId(n, 1)}. */
    private Order build(Base base, int n) {
        return switch (base) {
            case PLACED -> placedOrder(n, 1);
            case CANCELLED -> cancelledOrder(n, 1);
            case ANONYMIZED -> anonymizedOrder(n, 1);
        };
    }

    /** Placed on {@code dateOf(n)} with every optional part. */
    private Order placedOrder(int n, int o) {
        return placedOrderWith(n, o, dateOf(n), fullDetails(dateOf(n)));
    }

    private Order placedOrderWith(int n, int o, LocalDate date, OrderDetails details) {
        return placedOrderWith(n, o, DeliveryDate.of(date), details);
    }

    private Order placedOrderWith(int n, int o, DeliveryDate date, OrderDetails details) {
        return placedOrderFor(n, n, o, date, details);
    }

    /** Order {@code o} of test {@code n}, for customer {@code c}, placed on its date that day. */
    private Order placedOrderFor(int c, int n, int o, DeliveryDate date, OrderDetails details) {
        return Order.place(
                orderId(n, o),
                customerId(c),
                details,
                DEFAULTS,
                repository.readCapacityUnderLock(date),
                date.value(),
                minutesAfterEight(n, 0));
    }

    private Order changedOrder(int n) {
        Order order = placedOrder(n, 1);
        order.change(orderChangeOn(dateOf(n)), NO_FACT, minutesAfterEight(n, 1));
        return order;
    }

    private Order rescheduledOrder(int n) {
        Order order = placedOrder(n, 1);
        DeliveryDate next = DeliveryDate.of(dateOf(n).value().plusDays(1));
        order.reschedule(
                tenToNoon(next),
                repository.readCapacityUnderLock(next),
                NO_FACT,
                dateOf(n).value(),
                minutesAfterEight(n, 1));
        return order;
    }

    /** Dropped from its plan, and put back onto the next day as its second attempt. */
    private Order putBackOrder(int n) {
        Order order = placedOrder(n, 1);
        DeliveryDate next = DeliveryDate.of(dateOf(n).value().plusDays(1));
        order.putBack(
                new Placement.Dropped(Attempt.FIRST, Placement.PlanStatus.IN_FORCE),
                NO_FACT,
                tenToNoon(next),
                repository.readCapacityUnderLock(next),
                dateOf(n).value(),
                minutesAfterEight(n, 1));
        return order;
    }

    private Order cancelledOrder(int n, int o) {
        Order order = placedOrderWith(n, o, dateOf(n), fullDetails(dateOf(n)));
        order.cancel(NO_FACT, minutesAfterEight(n, 1));
        return order;
    }

    /** Placed with every personal part, and anonymized when its 90 days are over. */
    private Order anonymizedOrder(int n, int o) {
        Order order = placedOrderWith(n, o, dateOf(n), fullDetails(dateOf(n)));
        order.anonymize(dateOf(n).value().plusDays(Order.RETENTION_DAYS));
        return order;
    }

    private static OrderDetails fullDetails(DeliveryDate date) {
        return new OrderDetails(
                Optional.of(tenToNoon(date)),
                Weight.kilograms(new BigDecimal("12.5")),
                Volume.litres(new BigDecimal("40")),
                Optional.of(ServiceTime.ofSeconds(180)),
                Priority.of(2),
                true,
                Optional.of(REFERENCE),
                RECIPIENT,
                Optional.of(NOTE),
                ACCESS);
    }

    /** No window, service time, reference, recipient, note or access details: the defaults decide. */
    private static OrderDetails bareDetails() {
        return new OrderDetails(
                Optional.empty(),
                Weight.kilograms(BigDecimal.ONE),
                Volume.litres(BigDecimal.ONE),
                Optional.empty(),
                Priority.byDefault(),
                false,
                Optional.empty(),
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
    }

    private static OrderDetails detailsWithReference(ExternalReference reference) {
        OrderDetails base = bareDetails();
        return new OrderDetails(
                base.window(),
                base.weight(),
                base.volume(),
                base.serviceTime(),
                base.priority(),
                base.leaveAtDoor(),
                Optional.of(reference),
                base.recipient(),
                base.note(),
                base.access());
    }

    private static OrderChange orderChangeOn(DeliveryDate date) {
        return new OrderChange(
                TimeWindow.on(date, LocalTime.of(14, 0), LocalTime.of(16, 0)),
                Weight.kilograms(new BigDecimal("3.25")),
                Volume.litres(new BigDecimal("8")),
                ServiceTime.ofSeconds(600),
                Priority.of(1),
                false,
                new Recipient(Optional.empty(), Optional.of(PhoneNumber.ofStored("+972524444444"))),
                Optional.empty(),
                AccessDetails.of("", "7", ""));
    }

    private static TimeWindow tenToNoon(DeliveryDate date) {
        return TimeWindow.on(date, LocalTime.of(10, 0), LocalTime.of(12, 0));
    }

    // --- keys, dates and stored rows

    private static OrderId orderId(int n, int o) {
        return OrderId.of(new UUID(KEY_PREFIX, 100L * n + o));
    }

    private static CustomerId customerId(int c) {
        return CustomerId.of(new UUID(KEY_PREFIX + 1, c));
    }

    private static DeliveryDate dateOf(int n) {
        return DeliveryDate.of(FIRST_DAY.plusDays((long) DAYS_APART * n));
    }

    /** {@code minutes} after 08:00 in Israel on test {@code n}'s date. */
    private static Instant minutesAfterEight(int n, int minutes) {
        return IsraelDateTime.of(dateOf(n), LocalTime.of(8, 0)).toInstant().plusSeconds(60L * minutes);
    }

    private void setShortLockTimeout() {
        jdbc.sql("SET LOCAL lock_timeout = '200ms'").update();
    }

    /**
     * Sets columns of order {@code (n, 1)}'s row; the assignments are the test's own constant SQL.
     * App's client runs the damage a load shares a transaction with, and the owner's the writes the
     * database must refuse, so a refusal comes from the schema and never from a missing grant.
     */
    private void damage(JdbcClient client, int n, String assignments) {
        client.sql("UPDATE orders.customer_order SET " + assignments + " WHERE id = ?")
                .param(orderId(n, 1).value())
                .update();
    }

    private long storedVersion(int n, int o) {
        return jdbc.sql("SELECT version FROM orders.customer_order WHERE id = ?")
                .param(orderId(n, o).value())
                .query(Long.class)
                .single();
    }
}
