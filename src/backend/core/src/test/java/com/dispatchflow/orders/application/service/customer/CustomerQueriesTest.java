package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.TestActors;
import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.RecipientContactFact;
import com.dispatchflow.orders.application.api.StopOrderFact;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.CustomerView;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.application.port.out.ImportPreviewView;
import com.dispatchflow.orders.application.port.out.OrderDetail;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The customer screens' reads, against a view that answers what it was given: the use case hands on
 * the view's answer as it is, in the view's order (FR-63, FR-149).
 */
class CustomerQueriesTest {

    private static final Instant NOW = Instant.parse("2027-03-10T08:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 10);

    private static FlaggedCustomer aFlaggedCustomer(String name, AddressFlag flag) {
        return new FlaggedCustomer(
                CustomerId.of(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8))),
                ContactName.of(name),
                Address.of("Herzl 30, Be'er Sheva"),
                new Location.Geocoded(GeoPoint.of(31.25, 34.79), MatchQuality.PARTIAL),
                Set.of(flag),
                Version.of(3));
    }

    private static CustomerQueries queriesOver(List<FlaggedCustomer> flagged) {
        return new CustomerQueries(new FlaggedOnlyViews(flagged), new FixedClock(NOW, TODAY));
    }

    @Test
    void GivenTwoFlaggedCustomersOutOfNameOrder_WhenListing_ThenBothComeInTheViewsOrder() {
        FlaggedCustomer dana = aFlaggedCustomer("Dana", AddressFlag.PARTIAL_MATCH);
        FlaggedCustomer avi = aFlaggedCustomer("Avi", AddressFlag.NO_MATCH);

        // The view orders the list; the use case neither sorts it again nor reverses it.
        List<FlaggedCustomer> listed =
                queriesOver(List.of(dana, avi)).flagged(TestActors.dispatcher()).customers();

        assertThat(listed).containsExactly(dana, avi);
    }

    @Test
    void GivenNoFlaggedCustomer_WhenListing_ThenTheListIsEmpty() {
        List<FlaggedCustomer> listed =
                queriesOver(List.of()).flagged(TestActors.dispatcher()).customers();

        assertThat(listed).isEmpty();
    }

    /** Answers the flagged customers it was given; every other read is outside these tests. */
    private record FlaggedOnlyViews(List<FlaggedCustomer> flagged) implements OrdersViews {

        private static final String NOT_READ = "Not read by these tests";

        @Override
        public List<FlaggedCustomer> flaggedCustomers() {
            return flagged;
        }

        @Override
        public List<OrderFact> uncancelledOn(DeliveryDate date) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public OrderChanges changesSince(DeliveryDate date, Instant since) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<StopOrderFact> stopOrders(List<OrderId> orders) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<RecipientContactFact> recipientContacts(List<OrderId> orders) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<CustomerSummary> customersMatching(String text, int limit) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<CustomerView> customer(CustomerId customer, DeliveryDate today) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<CustomerSummary> likelyDuplicatesOf(
                PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public GeocodingBacklog geocodingBacklog(LocalDate today) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<OrderRow> ordersOn(DeliveryDate date) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<OrderDetail> order(OrderId order) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<ImportPreviewView> importPreview(ImportBatchId batch) {
            throw new UnsupportedOperationException(NOT_READ);
        }
    }
}
