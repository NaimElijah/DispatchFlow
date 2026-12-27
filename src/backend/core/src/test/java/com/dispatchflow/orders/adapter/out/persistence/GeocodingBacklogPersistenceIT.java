package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link OrdersViews#geocodingBacklog} against PostgreSQL, as {@code app} (NFR-135, FR-64, #396):
 * how many requests wait in the geocoding outbox, and whether the given day's tries reached the cap.
 * Each test starts with an empty outbox and no tries, since the count is over every customer's
 * requests and other tests' customers write them too.
 */
@IntegrationTest
class GeocodingBacklogPersistenceIT {

    private static final LocalDate TODAY = LocalDate.of(2043, 3, 11);
    private static final Instant REQUESTED_AT = Instant.parse("2043-03-11T08:00:00Z");
    private static final Instant TRIED_AT = REQUESTED_AT.plusSeconds(60);
    private static final Address ADDRESS = Address.of("הרצל 5, באר שבע");
    private static final OrderDefaults DEFAULTS =
            new OrderDefaults(DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.empty());

    @Autowired
    private OrdersViews views;

    @Autowired
    private GeocodeRequests requests;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private Transactions transactions;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void emptyTheOutbox() {
        owner.sql("DELETE FROM orders.geocode_request").update();
        owner.sql("DELETE FROM orders.geocode_tries").update();
    }

    @Test
    void GivenThreeWaitingRequests_WhenReadingTheBacklog_ThenThreeWait() {
        waitingRequests(3);

        assertThat(views.geocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(3, false));
    }

    @Test
    void GivenARequestTriedOnce_WhenReadingTheBacklog_ThenItStillWaits() {
        waitingRequests(1);
        transactions.inTransaction(() -> requests.due(TRIED_AT, 1));

        // It waits for its next try, 15 minutes later (FR-64).
        assertThat(views.geocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(1, false));
    }

    @Test
    void GivenAnEmptyOutbox_WhenReadingTheBacklog_ThenNoneWaitsAndTheCapIsNotReached() {
        assertThat(views.geocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(0, false));
    }

    @Test
    void GivenTodaysTriesAt999_WhenReadingTheBacklog_ThenCapReachedIsFalse() {
        triedOn(TODAY, GeocodeRequests.DAILY_LOOKUPS - 1);

        assertThat(views.geocodingBacklog(TODAY).capReached()).isFalse();
    }

    @Test
    void GivenTodaysTriesAt1000_WhenReadingTheBacklog_ThenCapReachedIsTrue() {
        waitingRequests(2);
        triedOn(TODAY, GeocodeRequests.DAILY_LOOKUPS);

        assertThat(views.geocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(2, true));
    }

    @Test
    void GivenYesterdaysTriesAt1000_WhenReadingTheBacklog_ThenCapReachedIsFalse() {
        triedOn(TODAY.minusDays(1), GeocodeRequests.DAILY_LOOKUPS);

        assertThat(views.geocodingBacklog(TODAY).capReached()).isFalse();
    }

    /** Registers customers of their own, each with a request in the outbox, as a use case writes it. */
    private void waitingRequests(int count) {
        for (int n = 0; n < count; n++) {
            CustomerId id = CustomerId.of(UUID.randomUUID());
            transactions.inTransaction(() -> {
                customers.add(Customer.register(
                        id,
                        ContactName.of("לקוח בדוי"),
                        PhoneNumber.parse("052-345-6780"),
                        ADDRESS,
                        Optional.empty(),
                        DEFAULTS,
                        REQUESTED_AT));
                requests.request(id, NormalizedAddress.of(ADDRESS), REQUESTED_AT);
            });
        }
    }

    private void triedOn(LocalDate day, int tried) {
        owner.sql("INSERT INTO orders.geocode_tries (day, tried) VALUES (?, ?)")
                .param(day)
                .param(tried)
                .update();
    }
}
