package com.dispatchflow.access.application.service.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.access.application.service.account.SeedAccounts.Entry;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import java.time.Duration;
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
 * One seeded entry stored by two cores that start at once on one database, such as {@code just
 * dev}'s core and one run from the IDE: the second waits for the first's transaction, then finds the
 * account and skips it, instead of failing its start on the primary key (ADR-133 guard 2). It runs
 * on one thread of its own per core and polls {@code pg_stat_activity} until the database shows the
 * second waiting for the lock, never a sleep. The second core's wait would end at the pool's
 * 2-second {@code lock_timeout} (ADR-136), so its transaction lifts it to the test's own bound, and
 * a slow runner can't fail the test for nothing.
 */
@IntegrationTest
class SeedAccountsChangeIT {

    private static final Duration RACE_WAIT = Duration.ofSeconds(10);
    private static final Entry ENTRY = new Entry(
            AccountId.of(UUID.fromString("0198c3a0-5d1e-7a01-8a00-0000000c0001")),
            RoleSet.of(Role.DRIVER),
            EmailAddress.parse("race@seed-it.example"),
            Language.HEBREW);

    /** Not the seed's own step name, so the seed's tests that count its records never see this one. */
    private static final String STEP = "seedAccountsRaceTest";

    private static final CallContext CALL = CallContext.serverStep(STEP, "5eedc0de5eedc0de5eedc0de5eedc0de");

    @Autowired
    private SeedAccountsChange change;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenTwoStartsStoringOneEntryAtOnce_WhenTheFirstCommits_ThenTheSecondSkipsIt() {
        CountDownLatch stored = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try (ExecutorService cores = Executors.newFixedThreadPool(2)) {
            CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(
                    () -> transactions.inTransaction(() -> {
                        boolean storedNow = change.storeIfNew(ENTRY, CALL);
                        stored.countDown();
                        await(release);
                        return storedNow;
                    }),
                    cores);
            await(stored);
            CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(
                    () -> transactions.inTransaction(() -> {
                        // RACE_WAIT's 10 seconds, written out: SET takes no bound value.
                        jdbc.sql("SET LOCAL lock_timeout = '10s'").update();
                        return change.storeIfNew(ENTRY, CALL);
                    }),
                    cores);
            awaitOneSessionWaitingOnTheSeedsLock();
            release.countDown();

            assertThat(awaitResult(first)).isTrue();
            assertThat(awaitResult(second)).isFalse();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM access.user_account WHERE id = ?")
                        .param(ENTRY.id().value())
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM audit.audit_record WHERE operation = ?")
                        .param(STEP)
                        .query(Integer.class)
                        .single())
                .isOne();
    }

    /** Waits a bounded time, polling, until another session waits for an advisory lock. */
    private void awaitOneSessionWaitingOnTheSeedsLock() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (countSessionsWaitingOnAdvisoryLock() < 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no session waited for the seed's lock within " + RACE_WAIT);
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

    private static boolean awaitResult(CompletableFuture<Boolean> step) {
        try {
            return step.get(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted while waiting for the other thread", interrupted);
        } catch (ExecutionException | TimeoutException failed) {
            throw new AssertionError("the other thread's store failed or never came", failed);
        }
    }
}
