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
import com.dispatchflow.orders.domain.CustomerBuilder;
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
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link OrdersViews#getGeocodingBacklog} against PostgreSQL, as {@code app} (NFR-135, FR-64): how
 * many requests wait in the geocoding outbox, and whether the given day's tries reached
 * the cap. Each test starts with an empty outbox and no tries, since the count is over every
 * customer's requests and other tests' customers write them too.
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
        addWaitingRequests(3);

        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(3, false));
    }

    @Test
    void GivenARequestTriedOnce_WhenReadingTheBacklog_ThenItStillWaits() {
        addWaitingRequests(1);
        transactions.inTransaction(() -> requests.claimDue(TRIED_AT, 1));

        // It waits for its next try, 15 minutes later (FR-64).
        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(1, false));
    }

    @Test
    void GivenAnEmptyOutbox_WhenReadingTheBacklog_ThenNoneWaitsAndTheCapIsNotReached() {
        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(0, false));
    }

    @Test
    void GivenTodaysTriesAt999_WhenReadingTheBacklog_ThenCapReachedIsFalse() {
        addTries(TODAY, GeocodeRequests.DAILY_LOOKUPS - 1);

        assertThat(views.getGeocodingBacklog(TODAY).isCapReached()).isFalse();
    }

    @Test
    void GivenTodaysTriesAt1000_WhenReadingTheBacklog_ThenCapReachedIsTrue() {
        addWaitingRequests(2);
        addTries(TODAY, GeocodeRequests.DAILY_LOOKUPS);

        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(2, true));
    }

    @Test
    void GivenYesterdaysTriesAt1000_WhenReadingTheBacklog_ThenCapReachedIsFalse() {
        addTries(TODAY.minusDays(1), GeocodeRequests.DAILY_LOOKUPS);

        assertThat(views.getGeocodingBacklog(TODAY).isCapReached()).isFalse();
    }

    @Test
    void GivenACustomerPlacedByHandWhileItsRequestWaits_WhenReadingTheBacklog_ThenItDoesNotWait() {
        addWaitingRequests(1);
        change(addWaitingRequest(), customer -> customer.placeLocation(CustomerBuilder.INSIDE, CustomerBuilder.AREA));

        // The job drops the hand-placed customer's request with no lookup (BR-13), but drops none
        // once the day's cap is reached.
        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(1, false));
    }

    @Test
    void GivenACustomerWhoseAddressChangedWhileItsRequestWaits_WhenReadingTheBacklog_ThenTheOldRequestDoesNotWait() {
        change(addWaitingRequest(), customer -> customer.changeAddress(Address.of("הנביאים 2, באר שבע")));

        assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(0, false));
    }

    @Test
    void GivenAClaimHoldingTheDayAndItsRows_WhenReadingTheBacklog_ThenItIsReadWithoutWaiting() {
        addWaitingRequests(1);

        transactions.inTransaction(() -> {
            requests.countTriesUnderLock(TODAY);
            assertThat(requests.claimDue(TRIED_AT, 1)).hasSize(1);

            // A read that wanted a lock the claim holds would fail here, at the core's lock timeout (ADR-136).
            transactions.inANewTransaction(
                    () -> assertThat(views.getGeocodingBacklog(TODAY)).isEqualTo(new GeocodingBacklog(1, false)));
        });
    }

    /** Registers customers of their own, each with a request in the outbox, as a use case writes it. */
    private void addWaitingRequests(int count) {
        for (int n = 0; n < count; n++) {
            addWaitingRequest();
        }
    }

    private CustomerId addWaitingRequest() {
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
            requests.add(id, NormalizedAddress.of(ADDRESS), REQUESTED_AT);
        });
        return id;
    }

    /** Changes and saves a customer, without touching the request it has in the outbox. */
    private void change(CustomerId id, Consumer<Customer> change) {
        transactions.inTransaction(() -> {
            Customer customer = customers.find(id).orElseThrow();
            change.accept(customer);
            customers.save(customer);
        });
    }

    private void addTries(LocalDate day, int tried) {
        owner.sql("INSERT INTO orders.geocode_tries (day, tried) VALUES (?, ?)")
                .param(day)
                .param(tried)
                .update();
    }
}
