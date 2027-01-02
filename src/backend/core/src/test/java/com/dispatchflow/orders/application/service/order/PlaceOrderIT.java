package com.dispatchflow.orders.application.service.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Two placings on one date at once, against PostgreSQL (BR-101, FR-211, ADR-060): {@link PlaceOrder}
 * reads the date's orders only once it holds the date's advisory lock, so a placing that waits for
 * the lock sees what the holder added once it commits.
 *
 * <p>It calls the use case, not the operation, so it sees the domain's own refusal. A placing that
 * read the date's orders before it held the lock would miss the added reference, and the database's
 * unique index would then refuse its insert with a persistence error instead.
 */
@IntegrationTest
class PlaceOrderIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6f72_6c6bL;
    private static final LocalDate DATE = DaysAhead.of(100);
    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final String REFERENCE = "SHOP-RACE-1";

    /** Longer than the 2-second lock timeout, so a wait that ends early is the lock's, not this test's. */
    private static final Duration RACE_WAIT = Duration.ofSeconds(10);

    @Autowired
    private PlaceOrder placeOrder;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void
            GivenATransactionHoldingTheDatesLockThatAddedAReference_WhenAnotherPlacesItThere_ThenDuplicateOrderReference() {
        CustomerId customer = saveCustomer();
        DeliveryDate date = DeliveryDate.of(DATE);
        CountDownLatch added = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            CompletableFuture<Void> holder = CompletableFuture.runAsync(
                    () -> transactions.inTransaction(() -> {
                        Order first = Order.place(
                                OrderId.of(new UUID(KEY_PREFIX, 1)),
                                customer,
                                detailsWithReference(),
                                DEFAULTS,
                                orders.readCapacityUnderLock(date),
                                DATE.minusDays(1),
                                CREATED);
                        orders.add(first);
                        added.countDown();
                        await(release);
                    }),
                    threads);
            await(added);
            CompletableFuture<Throwable> second = CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            placeOrder.place(TestActors.dispatcher(), commandWithReference(customer));
                            return new AssertionError("the second placing was stored");
                        } catch (RuntimeException refused) {
                            return refused;
                        }
                    },
                    threads);
            awaitOneSessionWaitingOnAnAdvisoryLock();
            release.countDown();
            resultOf(holder);

            assertThat(resultOf(second))
                    .isInstanceOfSatisfying(
                            RuleViolation.class,
                            refused -> assertThat(refused.error()).isEqualTo(new DuplicateOrderReference(date)));
        }
        assertThat(jdbc.sql("SELECT count(*) FROM orders.customer_order WHERE date = ? AND reference = ?")
                        .param(DATE)
                        .param(REFERENCE)
                        .query(Integer.class)
                        .single())
                .isOne();
    }

    private CustomerId saveCustomer() {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, 100)),
                ContactName.of("Race customer"),
                PhoneNumber.ofStored("+972529000001"),
                Address.of("רגר 1, באר שבע"),
                Optional.empty(),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));
        return customer.id();
    }

    private static OrderDetails detailsWithReference() {
        return new OrderDetails(
                Optional.empty(),
                Weight.kilograms(BigDecimal.ONE),
                Volume.litres(BigDecimal.ONE),
                Optional.empty(),
                Priority.byDefault(),
                false,
                ExternalReference.of(REFERENCE),
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
    }

    private static PlaceOrder.Command commandWithReference(CustomerId customer) {
        return new PlaceOrder.Command(
                customer,
                DATE,
                Optional.empty(),
                BigDecimal.ONE,
                BigDecimal.ONE,
                Optional.empty(),
                Optional.empty(),
                Optional.of(REFERENCE),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /** Waits a bounded time, polling, until another session waits for an advisory lock. */
    private void awaitOneSessionWaitingOnAnAdvisoryLock() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (countSessionsWaitingOnAdvisoryLock() < 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no placing waited for the date's lock within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Each statement runs in a transaction of its own, so it reads the sessions' waits afresh. */
    private int countSessionsWaitingOnAdvisoryLock() {
        return jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND wait_event = 'advisory'
                          AND datname = current_database() AND pid <> pg_backend_pid()
                        """).query(Integer.class).single();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new AssertionError("the other thread's step never came within " + RACE_WAIT);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted while waiting for the other thread", interrupted);
        }
    }

    private static <T> T resultOf(CompletableFuture<T> step) {
        try {
            return step.get(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted while waiting for the other thread", interrupted);
        } catch (ExecutionException | TimeoutException failed) {
            throw new AssertionError("the other thread failed or never came", failed);
        }
    }
}
