package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.RecipientContactFact;
import com.dispatchflow.orders.application.api.StopOrderFact;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.CustomerView;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.application.port.out.ImportPreviewView;
import com.dispatchflow.orders.application.port.out.ImportRejectedRowsView;
import com.dispatchflow.orders.application.port.out.OrderDetail;
import com.dispatchflow.orders.application.port.out.OrderFilter;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.application.port.out.customer.CustomerList;
import com.dispatchflow.orders.application.port.out.customer.LikelyDuplicate;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.FixedClock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The customer screens' reads over fake {@link OrdersViews}. {@link CustomerQueries#search} asks
 * for one more than the limit, so an extra match sets {@code hasMore} and the extra one is dropped
 * from the answer (FR-134). {@link CustomerQueries#listFlaggedAddresses} hands on the view's answer
 * as it is, in the view's order (FR-63, FR-149). {@link CustomerQueries#getGeocodingBacklog} asks
 * for Israel's today (NFR-135). {@link CustomerQueries#list} cuts a page the way the search cuts
 * its answer (FR-56), and {@link CustomerQueries#listLikelyDuplicates} refuses a bad phone or
 * address on its field and says which of the two each match shares (FR-212).
 */
class CustomerQueriesTest {

    private static final long ID_PREFIX = 0x0190a5e200007000L;
    private static final PhoneNumber PHONE = PhoneNumber.parse("052-345-6780");
    private static final Address ADDRESS = Address.of("הנביאים 10, ירושלים");

    private final Actor dispatcher = TestActors.dispatcher();
    private final Clock clock = new FixedClock(Instant.parse("2027-06-15T06:00:00Z"), LocalDate.of(2027, 6, 15));

    @Test
    void GivenFiftyOneMatches_WhenSearchedWithLimit50_ThenFiftyComeBackWithMore() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(51)), clock);

        CustomerList found = queries.search(dispatcher, "לקוח", CustomerQueries.MAX_SEARCH_RESULTS);

        assertThat(found.hasMore()).isTrue();
        // The first 50 come back, not rows 2 to 51: the extra one is dropped from the end.
        assertThat(found.customers())
                .containsExactlyElementsOf(summaries(51).subList(0, CustomerQueries.MAX_SEARCH_RESULTS));
    }

    @Test
    void GivenExactlyFiftyMatches_WhenSearchedWithLimit50_ThenFiftyComeBackWithoutMore() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(50)), clock);

        CustomerList found = queries.search(dispatcher, "לקוח", CustomerQueries.MAX_SEARCH_RESULTS);

        assertThat(found.customers()).hasSize(CustomerQueries.MAX_SEARCH_RESULTS);
        assertThat(found.hasMore()).isFalse();
    }

    @Test
    void GivenNoMatch_WhenSearched_ThenAnEmptyListWithoutMore() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(List.of()), clock);

        CustomerList found = queries.search(dispatcher, "לקוח", CustomerQueries.MAX_SEARCH_RESULTS);

        assertThat(found.customers()).isEmpty();
        assertThat(found.hasMore()).isFalse();
    }

    @Test
    void GivenAnInvalidPhone_WhenChecked_ThenItIsRefusedOnThePhone() {
        CustomerQueries queries = new CustomerQueries(new FixedCustomerViews(List.of(), Map.of()), clock);

        RuleViolation refusal = catchThrowableOfType(
                RuleViolation.class,
                () -> queries.listLikelyDuplicates(dispatcher, "12", ADDRESS.text(), Optional.empty()));

        assertThat(refusal.error().code()).isEqualTo("INVALID_PHONE_NUMBER");
        assertThat(refusal.field()).contains("phone");
    }

    @Test
    void GivenABlankAddress_WhenChecked_ThenItIsRefusedOnTheAddress() {
        CustomerQueries queries = new CustomerQueries(new FixedCustomerViews(List.of(), Map.of()), clock);

        RuleViolation refusal = catchThrowableOfType(
                RuleViolation.class,
                () -> queries.listLikelyDuplicates(dispatcher, "052-345-6780", " , ", Optional.empty()));

        assertThat(refusal.error().code()).isEqualTo("BLANK_ADDRESS");
        assertThat(refusal.field()).contains("address");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "the phone only, typed in another form | +972 52-345-6780 | הרצל 1, באר שבע | true | false",
                "the address only, punctuated otherwise | 03-111-2222 | הנביאים  10 / ירושלים | false | true",
                "both | 0523456780 | הנביאים 10, ירושלים | true | true"
            })
    void GivenAMatch_WhenChecked_ThenItSaysWhichOfTheTwoItShares(
            String shared, String phone, String address, boolean samePhone, boolean sameAddress) {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(1)), clock);

        List<LikelyDuplicate> found = queries.listLikelyDuplicates(dispatcher, phone, address, Optional.empty());

        assertThat(found)
                .extracting(LikelyDuplicate::hasSamePhone, LikelyDuplicate::hasSameAddress)
                .containsExactly(tuple(samePhone, sameAddress));
    }

    @Test
    void GivenMoreCustomersThanTheLimit_WhenListed_ThenTheFirstPageIsCutAndMoreIsSet() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(51)), clock);

        CustomerList page = queries.list(dispatcher, 0, CustomerQueries.MAX_LIST_PAGE);

        assertThat(page.hasMore()).isTrue();
        assertThat(page.customers()).containsExactlyElementsOf(summaries(51).subList(0, CustomerQueries.MAX_LIST_PAGE));
    }

    @Test
    void GivenExactlyOnePageOfCustomers_WhenListed_ThenAllComeBackWithoutMore() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(50)), clock);

        CustomerList page = queries.list(dispatcher, 0, CustomerQueries.MAX_LIST_PAGE);

        assertThat(page.customers()).containsExactlyElementsOf(summaries(50));
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void GivenAnOffset_WhenListed_ThenTheListStartsAfterIt() {
        CustomerQueries queries = new CustomerQueries(new MatchingCustomers(summaries(51)), clock);

        CustomerList page = queries.list(dispatcher, CustomerQueries.MAX_LIST_PAGE, CustomerQueries.MAX_LIST_PAGE);

        // Customer 51 alone follows the first 50, so nothing more does.
        assertThat(page.customers()).containsExactlyElementsOf(summaries(51).subList(50, 51));
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void GivenTwoFlaggedCustomersOutOfNameOrder_WhenListing_ThenBothComeInTheViewsOrder() {
        FlaggedCustomer dana = aFlaggedCustomer("Dana", AddressFlag.PARTIAL_MATCH);
        FlaggedCustomer avi = aFlaggedCustomer("Avi", AddressFlag.NO_MATCH);

        // The view orders the list; the use case neither sorts it again nor reverses it.
        List<FlaggedCustomer> listed = queriesOver(List.of(dana, avi))
                .listFlaggedAddresses(TestActors.dispatcher())
                .customers();

        assertThat(listed).containsExactly(dana, avi);
    }

    @Test
    void GivenNoFlaggedCustomer_WhenListing_ThenTheListIsEmpty() {
        List<FlaggedCustomer> listed = queriesOver(List.of())
                .listFlaggedAddresses(TestActors.dispatcher())
                .customers();

        assertThat(listed).isEmpty();
    }

    @Test
    void GivenAClockAt2230UtcOn10March_WhenReadingTheBacklog_ThenTheViewIsAskedFor11March() {
        // 00:30 on 11 March in Israel, whose day the cap counts, while UTC is still on the 10th.
        Clock pastMidnight = new FixedClock(Instant.parse("2027-03-10T22:30:00Z"), LocalDate.of(2027, 3, 11));
        GeocodingBacklog onThe11th = new GeocodingBacklog(4, true);
        CustomerQueries queries = new CustomerQueries(
                new FixedCustomerViews(List.of(), Map.of(LocalDate.of(2027, 3, 11), onThe11th)), pastMidnight);

        assertThat(queries.getGeocodingBacklog(dispatcher)).isEqualTo(onThe11th);
    }

    private static FlaggedCustomer aFlaggedCustomer(String name, AddressFlag flag) {
        return new FlaggedCustomer(
                CustomerId.of(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8))),
                ContactName.of(name),
                Address.of("Herzl 30, Be'er Sheva"),
                new Location.Geocoded(GeoPoint.of(31.25, 34.79), MatchQuality.PARTIAL),
                Set.of(flag),
                Version.of(3));
    }

    private CustomerQueries queriesOver(List<FlaggedCustomer> flagged) {
        return new CustomerQueries(new FixedCustomerViews(flagged, Map.of()), clock);
    }

    private static List<CustomerSummary> summaries(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(n -> new CustomerSummary(
                        CustomerId.of(new UUID(ID_PREFIX, n)),
                        ContactName.of("לקוח " + n),
                        PHONE,
                        ADDRESS,
                        new Customer.State.Active()))
                .toList();
    }

    /**
     * An {@link OrdersViews} that answers a search or a page of the list from its customers, and a
     * likely-duplicate check with all of them.
     */
    private record MatchingCustomers(List<CustomerSummary> all) implements OrdersViews {

        @Override
        public List<CustomerSummary> listCustomersMatching(String text, int limit) {
            return all.subList(0, Math.min(limit, all.size()));
        }

        @Override
        public List<CustomerSummary> listCustomers(int offset, int limit) {
            return all.subList(Math.min(offset, all.size()), Math.min(offset + limit, all.size()));
        }

        @Override
        public List<OrderFact> listUncancelledOn(DeliveryDate date) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OrderChanges changesSince(DeliveryDate date, Instant since) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<StopOrderFact> listStopOrders(List<OrderId> orders) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<RecipientContactFact> listRecipientContacts(List<OrderId> orders) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CustomerView> findCustomer(CustomerId customer, DeliveryDate today) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<CustomerSummary> listLikelyDuplicates(
                PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
            return all;
        }

        @Override
        public List<FlaggedCustomer> listFlaggedCustomers() {
            throw new UnsupportedOperationException();
        }

        @Override
        public GeocodingBacklog getGeocodingBacklog(LocalDate today) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<OrderRow> listOrdersOn(DeliveryDate date) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<OrderRow> listOrders(OrderFilter filter, int offset, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<OrderDetail> findOrder(OrderId order) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ImportPreviewView> findImportPreview(ImportBatchId batch) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ImportRejectedRowsView> findRejectedRows(ImportBatchId batch) {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * Answers the flagged customers and each day's backlog it was given, and refuses a day it has
     * none for; every other read is outside these tests.
     */
    private record FixedCustomerViews(List<FlaggedCustomer> flagged, Map<LocalDate, GeocodingBacklog> backlogs)
            implements OrdersViews {

        private static final String NOT_READ = "Not read by these tests";

        @Override
        public List<FlaggedCustomer> listFlaggedCustomers() {
            return flagged;
        }

        @Override
        public List<OrderFact> listUncancelledOn(DeliveryDate date) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public OrderChanges changesSince(DeliveryDate date, Instant since) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<StopOrderFact> listStopOrders(List<OrderId> orders) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<RecipientContactFact> listRecipientContacts(List<OrderId> orders) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<CustomerSummary> listCustomersMatching(String text, int limit) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<CustomerSummary> listCustomers(int offset, int limit) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<CustomerView> findCustomer(CustomerId customer, DeliveryDate today) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<CustomerSummary> listLikelyDuplicates(
                PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public GeocodingBacklog getGeocodingBacklog(LocalDate today) {
            return Optional.ofNullable(backlogs.get(today)).orElseThrow(() -> new AssertionError("Asked for " + today));
        }

        @Override
        public List<OrderRow> listOrdersOn(DeliveryDate date) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public List<OrderRow> listOrders(OrderFilter filter, int offset, int limit) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<OrderDetail> findOrder(OrderId order) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<ImportPreviewView> findImportPreview(ImportBatchId batch) {
            throw new UnsupportedOperationException(NOT_READ);
        }

        @Override
        public Optional<ImportRejectedRowsView> findRejectedRows(ImportBatchId batch) {
            throw new UnsupportedOperationException(NOT_READ);
        }
    }
}
