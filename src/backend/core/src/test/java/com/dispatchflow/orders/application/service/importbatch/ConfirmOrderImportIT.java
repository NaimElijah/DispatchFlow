package com.dispatchflow.orders.application.service.importbatch;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.Transactions;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport.ImportOutcome;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Two confirmations at once, against PostgreSQL (#460 review item 2, ADR-162 decision 6): a
 * confirmation takes the confirmations' lock before it loads its import, so one that waits reads
 * what the holder stored once it commits.
 *
 * <p>It calls the use case, as {@code PlaceOrderIT} does: below the call wrapper, which would re-run
 * a refused attempt, so the test sees whether the waiting call read before or after the lock.
 */
@IntegrationTest
class ConfirmOrderImportIT {

    private static final FileHash HASH =
            new FileHash("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae");
    private static final PhoneNumber PHONE = PhoneNumber.ofStored("+972523456780");

    /** Longer than the 2-second lock timeout, so a wait that ends early is the lock's, not this test's. */
    private static final Duration RACE_WAIT = Duration.ofSeconds(10);

    @Autowired
    private PreviewOrderImport previewOrderImport;

    @Autowired
    private ConfirmOrderImport confirmOrderImport;

    @Autowired
    private ConfirmOrderImportChange confirmOrderImportChange;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    private final Actor dispatcher = TestActors.dispatcher();

    @Test
    void GivenAConfirmationHoldingTheLock_WhenTheSameImportIsConfirmedAgain_ThenStaleVersionAndNoSecondOrder() {
        LocalDate date = DaysAhead.of(170);
        ImportBatchId batch = previewRows(row(2, "רחוב המרוץ 1, באר שבע", date, "RACE-CLICK-1"));

        Throwable second = whileAConfirmationHoldsTheLock(
                batch, () -> confirmOrderImport.confirm(dispatcher, batch, false, Version.of(0)));

        assertThat(second).isInstanceOf(StaleVersion.class);
        assertThat(countOrdersOn(date)).isOne();
    }

    @Test
    void GivenTwoImportsAtOneNewAddress_WhenConfirmedAtOnce_ThenOneCustomerIsCreatedAndBothOrdersAreItsOwn() {
        LocalDate date = DaysAhead.of(171);
        String address = "רחוב המרוץ 2, באר שבע";
        ImportBatchId first = previewRows(row(2, address, date, "RACE-ADDRESS-1"));
        ImportBatchId second = previewRows(row(2, address, date, "RACE-ADDRESS-2"));

        Throwable waited = whileAConfirmationHoldsTheLock(first, () -> {
            ImportOutcome outcome = confirmOrderImport.confirm(dispatcher, second, false, Version.of(0));
            assertThat(outcome.orders()).hasSize(1);
            assertThat(outcome.newCustomers()).isEmpty();
            return null;
        });

        assertThat(waited).isNull();
        assertThat(jdbc.sql("SELECT count(*) FROM orders.customer WHERE normalized_address = ?")
                        .param(NormalizedAddress.of(Address.of(address)).text())
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(jdbc.sql("SELECT count(DISTINCT customer) FROM orders.customer_order WHERE date = ?")
                        .param(date)
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(countOrdersOn(date)).isEqualTo(2);
    }

    /**
     * Confirms {@code held} in a transaction that holds the lock until the other call waits for it,
     * then commits, and answers what the other call threw, or null when it returned.
     */
    private Throwable whileAConfirmationHoldsTheLock(ImportBatchId held, Supplier<?> other) {
        CountDownLatch confirmed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(3)) {
            CompletableFuture<Void> holder = CompletableFuture.runAsync(
                    () -> transactions.inTransaction(() -> {
                        confirmOrderImportChange.apply(dispatcher, held, false, Version.of(0));
                        confirmed.countDown();
                        await(release);
                    }),
                    threads);
            // A holder that fails before its step fails the test with its own cause, not a timeout.
            resultOf(CompletableFuture.anyOf(holder, CompletableFuture.runAsync(() -> await(confirmed), threads)));
            CompletableFuture<Throwable> waiting = CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            other.get();
                            return null;
                        } catch (RuntimeException | AssertionError thrown) {
                            return thrown;
                        }
                    },
                    threads);
            awaitOneSessionWaitingOnAnAdvisoryLock();
            release.countDown();
            resultOf(holder);
            return resultOf(waiting);
        }
    }

    private ImportBatchId previewRows(ImportRow... rows) {
        return previewOrderImport.preview(dispatcher, HASH, FileEncoding.UTF_8, List.of(rows));
    }

    private static ImportRow row(int number, String address, LocalDate date, String reference) {
        OrderDetails details = new OrderDetails(
                Optional.empty(),
                Weight.kilograms(BigDecimal.ONE),
                Volume.litres(BigDecimal.ONE),
                Optional.of(ServiceTime.ofSeconds(300)),
                Priority.byDefault(),
                false,
                ExternalReference.of(reference),
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
        return new ImportRow.Parsed(
                RowNumber.of(number),
                new ImportLine(
                        Address.of(address),
                        Optional.of(ContactName.of("Race buyer")),
                        Optional.of(PHONE),
                        DeliveryDate.of(date),
                        details));
    }

    private int countOrdersOn(LocalDate date) {
        return jdbc.sql("SELECT count(*) FROM orders.customer_order WHERE date = ?")
                .param(date)
                .query(Integer.class)
                .single();
    }

    /** Waits a bounded time, polling, until another session waits for an advisory lock. */
    private void awaitOneSessionWaitingOnAnAdvisoryLock() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (countSessionsWaitingOnAdvisoryLock() < 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no confirmation waited for the lock within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Each statement runs in a transaction of its own, so it reads the lock table afresh. */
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
