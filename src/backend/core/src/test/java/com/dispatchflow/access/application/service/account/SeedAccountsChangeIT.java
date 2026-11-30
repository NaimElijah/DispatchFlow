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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * One seeded entry stored by two cores that start at once on one database, such as {@code just
 * dev}'s core and one run from the IDE: the second waits for the first's transaction, then finds the
 * account and skips it, instead of failing its start on the primary key (ADR-133 guard 2). It runs
 * on one thread per core and waits on the database's own lock table, never a sleep.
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
    private static final CallContext CALL =
            CallContext.serverStep("seedAccountsRaceTest", "5eedc0de5eedc0de5eedc0de5eedc0de");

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

        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() -> transactions.inTransaction(() -> {
            boolean storedNow = change.store(ENTRY, CALL);
            stored.countDown();
            await(release);
            return storedNow;
        }));
        await(stored);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> change.store(ENTRY, CALL));
        awaitOneSessionWaitingOnALock();
        release.countDown();

        assertThat(resultOf(first)).isTrue();
        assertThat(resultOf(second)).isFalse();
        assertThat(jdbc.sql("SELECT count(*) FROM access.user_account WHERE id = ?")
                        .param(ENTRY.id().value())
                        .query(Integer.class)
                        .single())
                .isOne();
    }

    /** Waits a bounded time, polling, until one session waits for a lock another holds. */
    private void awaitOneSessionWaitingOnALock() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (sessionsWaitingOnALock() < 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no session waited for a lock within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Each statement runs in a transaction of its own, so it reads the lock table afresh. */
    private int sessionsWaitingOnALock() {
        return jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND datname = current_database()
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

    private static boolean resultOf(CompletableFuture<Boolean> step) {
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
