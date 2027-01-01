package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The geocoding job's transactions against a real PostgreSQL, as {@code app} (NFR-135, FR-64, DL
 * §12): two claims at once never take more than the day has left, because the second counts the
 * day only once the first's tries are committed; and an answer's customer, its audit record and the
 * request's removal commit or roll back together.
 */
@IntegrationTest
class GeocodeCustomersChangeIT {

    /** 21 December 2026 at 10:00 in Israel. */
    private static final Instant MORNING =
            LocalDateTime.of(2026, 12, 21, 10, 0).atZone(IsraelDateTime.ZONE).toInstant();

    private static final LocalDate DAY = LocalDate.of(2026, 12, 21);
    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final OrderDefaults DEFAULTS =
            new OrderDefaults(DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.empty());
    private static final GeoPoint FOUND = GeoPoint.of(31.2518, 34.7913);

    @Autowired
    private GeocodeCustomersChange change;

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
    void GivenTwoOverlappingClaimsAt999LookupsToday_WhenBothClaim_ThenOneRequestIsClaimedInAll() throws Exception {
        addWaitingRequest("הרצל 30, באר שבע", MORNING.minusSeconds(20));
        addWaitingRequest("הרצל 31, באר שבע", MORNING.minusSeconds(10));
        owner.sql("INSERT INTO orders.geocode_tries (day, tried) VALUES (?, 999)")
                .param(DAY)
                .update();
        try (ExecutorService secondRun = Executors.newSingleThreadExecutor()) {
            ClaimsAtOnce claims = transactions.inTransaction(() -> {
                GeocodeCustomersChange.Claim first = change.claimDue(MORNING);
                // The second claim waits for this one's lock of the day, and counts the day after it commits.
                Future<GeocodeCustomersChange.Claim> second = secondRun.submit(() -> change.claimDue(MORNING));
                awaitASessionBlockedByThisOne();
                return new ClaimsAtOnce(first, second);
            });

            int claimedInAll = claims.first().requests().size()
                    + claims.second()
                            .get(WAIT.toSeconds(), TimeUnit.SECONDS)
                            .requests()
                            .size();
            assertThat(claimedInAll).isEqualTo(1);
        }
        assertThat(transactions.inTransaction(() -> requests.countTriesUnderLock(DAY)))
                .isEqualTo(1_000);
    }

    /** The first claim, and the second, still running when the first commits. */
    private record ClaimsAtOnce(GeocodeCustomersChange.Claim first, Future<GeocodeCustomersChange.Claim> second) {}

    @Test
    void GivenAnAnswer_WhenItsRecordCommits_ThenTheCustomerItsAuditRecordAndTheRequestsRemovalAllCommit() {
        GeocodeRequest request = addWaitingRequest("הרצל 32, באר שבע", MORNING.minusSeconds(10));
        CallContext call = CallContext.serverStep("geocodeCustomers", "0c0ffee00c0ffee00c0ffee00c0ffee0");

        transactions.inTransaction(() -> change.record(request, foundResult(request), MORNING, call));

        assertThat(customers.find(request.customer()).orElseThrow().location())
                .isEqualTo(new Location.Geocoded(FOUND, MatchQuality.EXACT));
        assertThat(countAuditRecordsOf("0c0ffee00c0ffee00c0ffee00c0ffee0")).isEqualTo(1);
        assertThat(countRequestsOf(request.customer())).isZero();
    }

    @Test
    void GivenAnAnswer_WhenItsRecordRollsBack_ThenTheCustomerItsAuditRecordAndTheRequestAllStayAsTheyWere() {
        GeocodeRequest request = addWaitingRequest("הרצל 33, באר שבע", MORNING.minusSeconds(10));
        CallContext call = CallContext.serverStep("geocodeCustomers", "0dead0000dead0000dead0000dead000");

        transactions.inRolledBackTransaction(() -> change.record(request, foundResult(request), MORNING, call));

        assertThat(customers.find(request.customer()).orElseThrow().location()).isEqualTo(new Location.Missing());
        assertThat(countAuditRecordsOf("0dead0000dead0000dead0000dead000")).isZero();
        assertThat(countRequestsOf(request.customer())).isEqualTo(1);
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

    private static GeocodeResult foundResult(GeocodeRequest request) {
        return new GeocodeResult.Found(request.address(), FOUND, MatchQuality.EXACT, 0);
    }

    private int countAuditRecordsOf(String traceId) {
        return owner.sql("SELECT count(*) FROM audit.audit_record WHERE trace_id = ?")
                .param(traceId)
                .query(Integer.class)
                .single();
    }

    private int countRequestsOf(CustomerId customer) {
        return owner.sql("SELECT count(*) FROM orders.geocode_request WHERE customer_id = ?")
                .param(customer.value())
                .query(Integer.class)
                .single();
    }

    /** Waits a bounded time, polling, until another session waits for a lock this one holds. */
    private void awaitASessionBlockedByThisOne() {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (jdbc.sql("""
                        SELECT count(*) FROM pg_catalog.pg_locks
                        WHERE NOT granted AND pg_backend_pid() = ANY (pg_blocking_pids(pid))
                        """).query(Integer.class).single() == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no second claim waited for this one within " + WAIT);
            }
            Thread.onSpinWait();
        }
    }
}
