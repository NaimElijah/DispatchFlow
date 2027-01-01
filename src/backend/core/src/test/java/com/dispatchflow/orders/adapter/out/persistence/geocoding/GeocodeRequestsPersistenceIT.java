package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * {@link GeocodeRequests} against a real PostgreSQL, as {@code app} and in a transaction of its own,
 * as the geocoding job's: what a request stores, when it comes due, that two runs never claim one
 * request, and that the day's count follows Israel's calendar (FR-64, NFR-135). It also covers the
 * refusal to claim or count with no transaction, a damaged row, and a try dated before its request.
 * Each test starts with an empty outbox, since other tests' customers write requests too, and with
 * no counted tries.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class GeocodeRequestsPersistenceIT {

    /** 21 December 2026 at 10:00 in Israel. */
    private static final Instant MORNING = toIsraelInstant(LocalDateTime.of(2026, 12, 21, 10, 0));

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final OrderDefaults DEFAULTS =
            new OrderDefaults(DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.empty());

    @Autowired
    private GeocodeRequests requests;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void emptyTheOutbox() {
        owner.sql("DELETE FROM orders.geocode_request").update();
        owner.sql("DELETE FROM orders.geocode_tries").update();
    }

    @Test
    void GivenNoTransaction_WhenClaiming_ThenItIsRefusedBeforeAnyLock() {
        addWaitingRequest("הרצל 5, באר שבע", MORNING);

        assertThatThrownBy(() -> requests.claimDue(MORNING, 10)).isInstanceOf(IllegalTransactionStateException.class);
        assertThat(claim(MORNING, 10)).hasSize(1);
    }

    @Test
    void GivenNoTransaction_WhenCountingADay_ThenItIsRefused() {
        assertThatThrownBy(() -> requests.countTriesUnderLock(LocalDate.of(2026, 12, 21)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void GivenARequestForAnAddressWithAGeresh_WhenClaimed_ThenItComesBackWhole() {
        GeocodeRequest written = addWaitingRequest("רח' ז'בוטינסקי 7, באר שבע", MORNING);

        List<GeocodeRequest> claimed = claim(MORNING, 10);

        assertThat(claimed).singleElement().satisfies(request -> {
            assertThat(request.customer()).isEqualTo(written.customer());
            assertThat(request.address()).isEqualTo(written.address());
            assertThat(request.requestedAt()).isEqualTo(written.requestedAt());
        });
    }

    @Test
    void GivenANewRequest_WhenClaimed_ThenItIsMarkedTriedAndNotDueAgainAtOnce() {
        addWaitingRequest("הרצל 1, באר שבע", MORNING);

        assertThat(claim(MORNING, 10)).hasSize(1);
        assertThat(claim(MORNING.plusSeconds(10), 10)).isEmpty();
    }

    @Test
    void GivenARequestTriedTenMinutesAgo_WhenClaiming_ThenItIsNotDue() {
        addWaitingRequest("הרצל 2, באר שבע", MORNING);
        claim(MORNING, 10);

        assertThat(claim(MORNING.plus(Duration.ofMinutes(10)), 10)).isEmpty();
    }

    @Test
    void GivenARequestMadeAfterTheRunsNow_WhenClaiming_ThenItIsLeftForTheNextRun() {
        addWaitingRequest("הרצל 20, באר שבע", MORNING.plusMillis(5));

        assertThat(claim(MORNING, 10)).isEmpty();
        assertThat(claim(MORNING.plusSeconds(10), 10)).hasSize(1);
    }

    @Test
    void GivenARequestTriedJustUnderFifteenMinutesAgo_WhenClaiming_ThenItIsNotDue() {
        addWaitingRequest("הרצל 21, באר שבע", MORNING);
        claim(MORNING, 10);

        assertThat(claim(MORNING.plus(Duration.ofMinutes(14).plusSeconds(59)), 10))
                .isEmpty();
    }

    @Test
    void GivenTheOlderRequestWrittenSecond_WhenClaimingOne_ThenTheOlderIsClaimed() {
        addWaitingRequest("הרצל 22, באר שבע", MORNING.minusSeconds(10));
        GeocodeRequest older = addWaitingRequest("הרצל 23, באר שבע", MORNING.minusSeconds(30));

        assertThat(claim(MORNING, 1)).extracting(GeocodeRequest::customer).containsExactly(older.customer());
    }

    @Test
    void GivenARunHoldingARow_WhenAnotherClaimsOnTheNextIsraelDay_ThenItSkipsTheRowWithoutWaiting() throws Exception {
        CustomerId held =
                addWaitingRequest("הרצל 24, באר שבע", MORNING.minusSeconds(20)).customer();
        CustomerId free =
                addWaitingRequest("הרצל 25, באר שבע", MORNING.minusSeconds(10)).customer();
        Instant nextDay = MORNING.plus(Duration.ofDays(1));
        try (ExecutorService secondRun = Executors.newSingleThreadExecutor()) {
            ClaimedWhileHeld claims = transactions.inTransaction(() -> {
                List<GeocodeRequest> claimedFirst = requests.claimDue(MORNING, 1);
                // On another day the second run takes no lock this one holds but the row's, which it must skip.
                Future<List<GeocodeRequest>> claimedSecond = secondRun.submit(() -> claim(nextDay, 10));
                awaitDone(claimedSecond);
                return new ClaimedWhileHeld(claimedFirst, claimedSecond);
            });

            assertThat(claims.first()).extracting(GeocodeRequest::customer).containsExactly(held);
            assertThat(claims.second().get())
                    .extracting(GeocodeRequest::customer)
                    .containsExactly(free);
        }
    }

    @Test
    void GivenARegistrationThatRollsBack_WhenItsRequestWasWritten_ThenNoRequestIsLeft() {
        CustomerId id = CustomerId.of(UUID.randomUUID());
        Address address = Address.of("הרצל 26, באר שבע");

        transactions.inRolledBackTransaction(() -> {
            customers.add(Customer.register(
                    id,
                    ContactName.of("לקוח בדוי"),
                    PhoneNumber.parse("052-345-6780"),
                    address,
                    Optional.empty(),
                    DEFAULTS,
                    MORNING));
            requests.add(id, NormalizedAddress.of(address), MORNING);
        });

        assertThat(owner.sql("SELECT count(*) FROM orders.geocode_request WHERE customer_id = ?")
                        .param(id.value())
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenARequestTriedFifteenMinutesAgo_WhenClaiming_ThenItIsDueAgain() {
        addWaitingRequest("הרצל 3, באר שבע", MORNING);
        claim(MORNING, 10);

        assertThat(claim(MORNING.plus(Duration.ofMinutes(15)), 10)).hasSize(1);
    }

    @Test
    void GivenMoreRequestsThanTheMost_WhenClaiming_ThenTheOldestAreClaimed() {
        GeocodeRequest oldest = addWaitingRequest("הרצל 4, באר שבע", MORNING.minusSeconds(30));
        GeocodeRequest middle = addWaitingRequest("הרצל 5, באר שבע", MORNING.minusSeconds(20));
        addWaitingRequest("הרצל 6, באר שבע", MORNING.minusSeconds(10));

        assertThat(claim(MORNING, 2))
                .extracting(GeocodeRequest::customer)
                .containsExactly(oldest.customer(), middle.customer());
    }

    @Test
    void GivenTwoRunsAtOnce_WhenClaiming_ThenEachRequestGoesToOneRun() throws Exception {
        List<CustomerId> all = List.of(
                addWaitingRequest("הרצל 7, באר שבע", MORNING.minusSeconds(30)).customer(),
                addWaitingRequest("הרצל 8, באר שבע", MORNING.minusSeconds(20)).customer(),
                addWaitingRequest("הרצל 9, באר שבע", MORNING.minusSeconds(10)).customer());
        List<GeocodeRequest> first;
        List<GeocodeRequest> second;
        try (ExecutorService secondRun = Executors.newSingleThreadExecutor()) {
            ClaimedWhileHeld held = transactions.inTransaction(() -> {
                List<GeocodeRequest> claimedFirst = requests.claimDue(MORNING, 2);
                // The second run skips the rows this one holds, then waits for this one's count of the day.
                Future<List<GeocodeRequest>> claimedSecond = secondRun.submit(() -> claim(MORNING, 10));
                awaitASessionBlockedByThisOne();
                return new ClaimedWhileHeld(claimedFirst, claimedSecond);
            });
            first = held.first();
            second = held.second().get(WAIT.toSeconds(), TimeUnit.SECONDS);
        }

        assertThat(first).extracting(GeocodeRequest::customer).containsExactly(all.get(0), all.get(1));
        assertThat(second).extracting(GeocodeRequest::customer).containsExactly(all.get(2));
        assertThat(countTriesOn(LocalDate.of(2026, 12, 21))).isEqualTo(3);
    }

    /** What the first run claimed, and the second run's claim, still running. */
    private record ClaimedWhileHeld(List<GeocodeRequest> first, Future<List<GeocodeRequest>> second) {}

    @Test
    void GivenAClaimedRequest_WhenDeleted_ThenItIsGoneAndNotClaimedAgain() {
        addWaitingRequest("הרצל 10, באר שבע", MORNING);
        GeocodeRequest claimed = claim(MORNING, 10).getFirst();

        transactions.inTransaction(() -> requests.delete(claimed));

        assertThat(claim(MORNING.plus(Duration.ofHours(1)), 10)).isEmpty();
    }

    @Test
    void GivenTwoRequestsForOneCustomer_WhenOneIsDone_ThenTheOtherStays() {
        GeocodeRequest older = addWaitingRequest("הרצל 11, באר שבע", MORNING.minusSeconds(60));
        GeocodeRequest newer =
                new GeocodeRequest(older.customer(), NormalizedAddress.of(Address.of("הרצל 12, באר שבע")), MORNING);
        transactions.inTransaction(() -> requests.add(newer.customer(), newer.address(), newer.requestedAt()));

        transactions.inTransaction(() -> requests.delete(older));

        assertThat(claim(MORNING, 10))
                .singleElement()
                .satisfies(left -> assertThat(left.address()).isEqualTo(newer.address()));
    }

    @Test
    void GivenTriesBeforeMidnightInIsrael_WhenCountingToday_ThenTheyDontCount() {
        Instant justBeforeMidnight = toIsraelInstant(LocalDateTime.of(2026, 12, 21, 23, 59));
        Instant justAfterMidnight = toIsraelInstant(LocalDateTime.of(2026, 12, 22, 0, 1));
        addWaitingRequest("הרצל 13, באר שבע", justBeforeMidnight.minusSeconds(60));
        claim(justBeforeMidnight, 10);
        addWaitingRequest("הרצל 14, באר שבע", justBeforeMidnight);
        addWaitingRequest("הרצל 15, באר שבע", justBeforeMidnight);
        claim(justAfterMidnight, 10);

        assertThat(countTriesOn(LocalDate.of(2026, 12, 21))).isEqualTo(1);
        assertThat(countTriesOn(LocalDate.of(2026, 12, 22))).isEqualTo(2);
    }

    @Test
    void GivenTriesBeforeMidnightInIsraelInSummer_WhenCountingToday_ThenTheyDontCount() {
        Instant justBeforeMidnight = toIsraelInstant(LocalDateTime.of(2027, 7, 14, 23, 59));
        Instant justAfterMidnight = toIsraelInstant(LocalDateTime.of(2027, 7, 15, 0, 1));
        addWaitingRequest("הרצל 27, באר שבע", justBeforeMidnight.minusSeconds(60));
        claim(justBeforeMidnight, 10);
        addWaitingRequest("הרצל 28, באר שבע", justBeforeMidnight);
        claim(justAfterMidnight, 10);

        assertThat(countTriesOn(LocalDate.of(2027, 7, 14))).isEqualTo(1);
        assertThat(countTriesOn(LocalDate.of(2027, 7, 15))).isEqualTo(1);
    }

    @Test
    void GivenNoTriesOnADay_WhenCounting_ThenItIsZero() {
        assertThat(countTriesOn(LocalDate.of(2026, 12, 25))).isZero();
    }

    @Test
    void GivenOneStoredAddressNotInNormalFormAmongThree_WhenClaimed_ThenTheOtherTwoAreClaimedAndItIsLoggedByItsCustomer(
            CapturedOutput output) {
        GeocodeRequest before = addWaitingRequest("הרצל 18, באר שבע", MORNING.minusSeconds(30));
        GeocodeRequest damaged = addWaitingRequest("הרצל 16, באר שבע", MORNING.minusSeconds(20));
        GeocodeRequest after = addWaitingRequest("הרצל 19, באר שבע", MORNING.minusSeconds(10));
        owner.sql("UPDATE orders.geocode_request SET address_norm = 'הרצל, 16' WHERE customer_id = ?")
                .param(damaged.customer().value())
                .update();

        List<GeocodeRequest> claimed = claim(MORNING, 10);

        assertThat(claimed).extracting(GeocodeRequest::customer).containsExactly(before.customer(), after.customer());
        assertThat(countTriesOn(LocalDate.of(2026, 12, 21))).isEqualTo(2);
        assertThat(claim(MORNING.plusSeconds(10), 10)).isEmpty();
        assertThat(output.getAll().lines().filter(line -> line.contains("could not be rebuilt")))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line)
                        .contains("\"level\":\"ERROR\"")
                        .contains("\"customer\":\"" + damaged.customer().value() + "\""));
        assertThat(output.getAll()).doesNotContain("הרצל");
    }

    @Test
    void GivenATryBeforeItsRequest_WhenWritten_ThenItIsRefused() {
        GeocodeRequest written = addWaitingRequest("הרצל 17, באר שבע", MORNING);

        assertThatThrownBy(() -> owner.sql(
                                "UPDATE orders.geocode_request SET tried_at = requested_at - interval '1 second' WHERE customer_id = ?")
                        .param(written.customer().value())
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("geocode_request_tried_after_requested");
    }

    /** Registers a customer of its own at {@code typed}, and writes its request in that transaction. */
    private GeocodeRequest addWaitingRequest(String typed, Instant at) {
        CustomerId id = CustomerId.of(UUID.randomUUID());
        Address address = Address.of(typed);
        transactions.inTransaction(() -> {
            customers.add(Customer.register(
                    id,
                    ContactName.of("לקוח בדוי"),
                    PhoneNumber.parse("052-345-6780"),
                    address,
                    Optional.empty(),
                    DEFAULTS,
                    at));
            requests.add(id, NormalizedAddress.of(address), at);
        });
        return new GeocodeRequest(id, NormalizedAddress.of(address), at);
    }

    private List<GeocodeRequest> claim(Instant now, int max) {
        return transactions.inTransaction(() -> requests.claimDue(now, max));
    }

    private int countTriesOn(LocalDate day) {
        return transactions.inTransaction(() -> requests.countTriesUnderLock(day));
    }

    /** Waits a bounded time, polling, until another run's claim has returned. */
    private static void awaitDone(Future<?> run) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!run.isDone()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("the second run waited for this one's rows for " + WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Waits a bounded time, polling, until another session waits for a lock this one holds. */
    private void awaitASessionBlockedByThisOne() {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid))
                        """).query(Integer.class).single() == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no second run waited for this one within " + WAIT);
            }
            Thread.onSpinWait();
        }
    }

    private static Instant toIsraelInstant(LocalDateTime local) {
        return local.atZone(IsraelDateTime.ZONE).toInstant();
    }
}
