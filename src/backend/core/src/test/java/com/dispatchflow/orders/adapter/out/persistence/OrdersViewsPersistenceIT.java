package com.dispatchflow.orders.adapter.out.persistence;

import static com.dispatchflow.orders.domain.CustomerBuilder.AREA;
import static com.dispatchflow.orders.domain.CustomerBuilder.INSIDE;
import static com.dispatchflow.orders.domain.CustomerBuilder.OUTSIDE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.port.out.OrderFilter;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.Placement;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.orders.domain.StopState;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link JpaOrdersViews}, Orders' {@code *Views} read adapter, against PostgreSQL (ADR-178,
 * FR-134, FR-398, FR-63, FR-149): what its customer search and list, its likely duplicates, its
 * flagged list, a date's two reads and the search of every order read back of customers and orders
 * written through their commands and repositories. The customer search scans the table (ADR-192),
 * rebuilds each matching customer's whole summary through the rules that first made it, leaves
 * anonymized customers out, matches a phone in any form and an address through its normalized text,
 * and reports a damaged row as a {@code StoredStateInvalid} incident. The flagged list holds each
 * active customer with a flag once, with all its flags, ordered by name. The pooled connection's
 * reset to {@code READ COMMITTED} after a view's read-only transaction is covered by {@code
 * DispatchFlowApplicationIT} (ADR-178 decision 8). A date's two reads join each order to its
 * customer: {@code listUncancelledOn} answers each uncancelled order's fact, with the customer's
 * point and its outside-service-area flag, and {@code listOrdersOn} each order's row, cancelled
 * ones included, with the customer's point and flags, ordered by window. The search of every order
 * reads a page of them, the latest date first, narrowed by a text, dates and the address filter.
 *
 * <p>The database is shared with other test classes and a test's rows stay in it, so the customers
 * a test seeds are its own: for a test of the customer search or list under {@link
 * #SEARCH_KEY_PREFIX}, for a flagged-list test under {@link #FLAGGED_KEY_PREFIX} ({@code
 * customerId(n)}), which reads only its own out of the list, and for a date test under {@link
 * #DATED_KEY_PREFIX}, with orders on a date of its own ({@code dateOf(n)}). A test of the search of
 * every order keys its customers and orders under {@link #SEARCHED_KEY_PREFIX}, and narrows the
 * search to dates of its own ({@code searchDay(n)}), but for the tests of a search with no filter:
 * they place their orders in December 9998, later than any other test's, so they head the list's
 * first page, and read only their own out of it.
 */
@IntegrationTest
class OrdersViewsPersistenceIT {

    private static final long SEARCH_KEY_PREFIX = 0x0196f0a0_7669_6577L;
    private static final long FLAGGED_KEY_PREFIX = 0x0190a5e2_7669_6577L;
    private static final long DATED_KEY_PREFIX = 0x0211da7e_7669_6577L;
    private static final long SEARCHED_KEY_PREFIX = 0x0533f11d_7669_6577L;
    private static final LocalDate FIRST_SEARCH_DAY = LocalDate.of(2043, 1, 6);
    /** Later than any other test's order, and a year before the last date, so it can be placed. */
    private static final LocalDate LAST_DAY = LocalDate.of(9998, 12, 31);

    private static final LocalDate FIRST_DAY = LocalDate.of(2041, 3, 4);
    private static final LocalDate TODAY = FIRST_DAY.minusDays(10);
    private static final Instant PLACED_AT = Instant.parse("2041-02-20T07:30:00Z");
    private static final Instant CANCELLED_AT = PLACED_AT.plusSeconds(600);
    private static final Instant CREATED = Instant.parse("2025-01-01T08:00:00Z");
    private static final Instant RETIRED_AT = CREATED.plusSeconds(60);

    /** An ideographic space, a no-break space and a right-to-left mark. */
    private static final int[] RENDERS_AS_NOTHING = {0x3000, 0x00A0, 0x200F};

    /** A filter that narrows nothing. */
    private static final OrderFilter EVERY_ORDER =
            new OrderFilter(Optional.empty(), Optional.empty(), Optional.empty(), false);

    private static final Instant RETENTION_OVER = Instant.parse("2027-06-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));

    @Autowired
    private OrdersViews views;

    @Autowired
    private Transactions transactions;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private OrderRepository orders;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    // --- the customer search (FR-134, FR-398)

    @Test
    void GivenAnActiveAndARetiredCustomer_WhenSearched_ThenEachComesBackWholeWithItsState() {
        ContactName activeName = ContactName.of("QXWHOLE אקטיב");
        Address activeAddress = Address.of("הראשון 1, תל אביב");
        PhoneNumber activePhone = PhoneNumber.parse("03-111-1111");
        ContactName retiredName = ContactName.of("QXWHOLE רטייר");
        Address retiredAddress = Address.of("השני 2, תל אביב");
        PhoneNumber retiredPhone = PhoneNumber.parse("03-222-2222");
        CustomerId active = seed(1, activeName, activePhone, activeAddress);
        CustomerId retired = seed(2, retiredName, retiredPhone, retiredAddress);
        change(retired, customer -> customer.retire(InUse.NONE, RETIRED_AT));

        List<CustomerSummary> found = views.listCustomersMatching("QXWHOLE", 50);

        assertThat(found)
                .containsExactlyInAnyOrder(
                        new CustomerSummary(
                                active, activeName, activePhone, activeAddress, new Customer.State.Active()),
                        new CustomerSummary(
                                retired,
                                retiredName,
                                retiredPhone,
                                retiredAddress,
                                new Customer.State.Retired(RETIRED_AT)));
    }

    @Test
    void GivenARetiredAndAnAnonymizedCustomer_WhenSearched_ThenOnlyTheRetiredOneIsFound() {
        String token = "QXRETANON";
        CustomerId retired = seed(3, ContactName.of(token + " הדרום"), PhoneNumber.parse("03-111-1111"));
        change(retired, customer -> customer.retire(InUse.NONE, RETIRED_AT));
        CustomerId anonymized = seed(4, ContactName.of(token + " הצפון"), PhoneNumber.parse("03-222-2222"));
        change(anonymized, customer -> customer.anonymize(Optional.empty(), RETENTION_OVER));

        List<CustomerId> found = ids(views.listCustomersMatching(token, 50));

        // An anonymized row holds no name, phone or address (customer_anonymized_holds_nothing, V7),
        // so the token no longer matches it, even without the query's state <> 'ANONYMIZED'.
        assertThat(found).containsExactly(retired);
    }

    @Test
    void GivenAPhoneStoredInE164_WhenSearchedInAnyTypedForm_ThenTheCustomerIsFound() {
        // Stored E.164 is +972527654321; the dispatcher may type the national or international form.
        CustomerId customer = seed(5, ContactName.of("QXPHONE מרכז"), PhoneNumber.parse("052-765-4321"));

        for (String typed : List.of("052-765-4321", "+972 52 765 4321", "00972-52-765-4321")) {
            assertThat(ids(views.listCustomersMatching(typed, 50)))
                    .as("typed %s", typed)
                    .contains(customer);
        }
    }

    @Test
    void GivenAnAddressWrittenInFull_WhenSearchedWithItsAbbreviation_ThenTheCustomerIsFound() {
        CustomerId customer = seed(
                6,
                ContactName.of("בעל QXABBR"),
                PhoneNumber.parse("03-666-6666"),
                Address.of("רחוב QXABBR 7, תל אביב"));

        // "רח'" expands to "רחוב" in the normalized form both share (FR-398).
        assertThat(ids(views.listCustomersMatching("רח' QXABBR", 50))).contains(customer);
    }

    @Test
    void GivenAStoredStateOlderThanItsCreation_WhenSearched_ThenStoredStateInvalid() {
        CustomerId retired = seed(7, ContactName.of("QXDAMAGED הדרום"), PhoneNumber.parse("03-333-3333"));
        change(retired, customer -> customer.retire(InUse.NONE, RETIRED_AT));
        setStateSince(retired, CREATED.minusSeconds(1));

        try {
            assertThatThrownBy(() -> views.listCustomersMatching("QXDAMAGED", 50))
                    .isInstanceOf(StoredStateInvalid.class);
        } finally {
            // Every IT shares this database: a damaged row left behind fails any read of every
            // customer, such as the list of them all.
            setStateSince(retired, RETIRED_AT);
        }
    }

    /** Sets customer {@code id}'s state time as the owner, past every check of the domain. */
    private void setStateSince(CustomerId id, Instant since) {
        owner.sql("UPDATE orders.customer SET state_since = ? WHERE id = ?")
                .params(since.atOffset(ZoneOffset.UTC), id.value())
                .update();
    }

    @Test
    void GivenAPhoneEndingInDigitsThatStartWithZero_WhenSearchedByThoseDigits_ThenTheCustomerIsFound() {
        // Stored +972527650123; "0123" drops its leading 0 to "123", which the E.164 contains.
        CustomerId customer = seed(8, ContactName.of("QXZERO מרכז"), PhoneNumber.parse("052-765-0123"));

        assertThat(ids(views.listCustomersMatching("0123", 50))).contains(customer);
    }

    @Test
    void GivenATextOfUnicodeSpace_WhenSearched_ThenNoCustomerIsFound() {
        // Each passes the contract's \S but trims to empty, which must not match everyone.
        for (int nothingToSee : RENDERS_AS_NOTHING) {
            assertThat(views.listCustomersMatching(Character.toString(nothingToSee), 50))
                    .as("U+%04X", nothingToSee)
                    .isEmpty();
        }
    }

    @Test
    void GivenThreeCustomersSharingAToken_WhenSearched_ThenTheyComeBackInNameOrder() {
        CustomerId third = seed(10, ContactName.of("QXORDER 3"), PhoneNumber.parse("03-444-4444"));
        CustomerId first = seed(11, ContactName.of("QXORDER 1"), PhoneNumber.parse("03-555-5555"));
        CustomerId second = seed(12, ContactName.of("QXORDER 2"), PhoneNumber.parse("03-666-6666"));

        // Seeded out of name order; the SQL orders by name then ID (FR-134).
        assertThat(ids(views.listCustomersMatching("QXORDER", 50))).containsExactly(first, second, third);
    }

    @Test
    void GivenANameWithAnUnderscore_WhenSearchedForThatUnderscore_ThenOnlyTheLiteralMatchIsFound() {
        CustomerId underscore = seed(13, ContactName.of("QX_ESC אחד"), PhoneNumber.parse("03-777-7777"));
        seed(14, ContactName.of("QXAESC שני"), PhoneNumber.parse("03-888-8888"));

        // The underscore is escaped, so it matches itself, not any one character.
        assertThat(ids(views.listCustomersMatching("QX_ESC", 50))).containsExactly(underscore);
    }

    @Test
    void GivenASearchForPunctuationAlone_WhenSearched_ThenOnlyNamesHoldingItAreFound() {
        // A "-" has no digit and an empty normalized form, so only the name branch can match: the
        // query's <> '' tests stop the other two, which would otherwise match every customer. Holds
        // in the shared database.
        assertThat(views.listCustomersMatching("-", 50))
                .allSatisfy(summary -> assertThat(summary.name().text()).contains("-"));
    }

    @Test
    void GivenTwoCustomersWithOneName_WhenListedFromAnOffset_ThenTheLowerIdComesFirstAndTheOffsetSkipsIt() {
        CustomerId second = seed(16, ContactName.of("QXLISTED"), PhoneNumber.parse("03-111-1116"));
        CustomerId first = seed(15, ContactName.of("QXLISTED"), PhoneNumber.parse("03-111-1115"));

        // Every IT shares the database, so the two stand somewhere among its other customers.
        List<CustomerId> all = ids(views.listCustomers(0, 100_000));
        int at = all.indexOf(first);

        assertThat(all).containsSubsequence(first, second);
        assertThat(ids(views.listCustomers(at, 2))).containsExactly(first, second);
        assertThat(ids(views.listCustomers(at + 1, 1))).containsExactly(second);
    }

    @Test
    void
            GivenCustomersSharingThePhoneOrTheAddress_WhenLikelyDuplicatesAreRead_ThenEachComesOnceWithoutTheExceptedOne() {
        ContactName name = ContactName.of("QXLIKELY");
        PhoneNumber phone = PhoneNumber.parse("050-000-9217");
        Address address = Address.of("רחוב QXLIKELY 17, תל אביב");
        CustomerId byAddress = seed(18, name, PhoneNumber.parse("050-000-9218"), address);
        CustomerId byBoth = seed(17, name, phone, address);
        CustomerId retired = seed(19, name, phone, address);
        change(retired, customer -> customer.retire(InUse.NONE, RETIRED_AT));
        NormalizedAddress normalized = NormalizedAddress.of(address);

        List<CustomerSummary> found = views.listLikelyDuplicates(phone, normalized, Optional.empty());

        // One name, so the lower ID comes first (FR-212).
        assertThat(ids(found)).containsExactly(byBoth, byAddress);
        assertThat(ids(views.listLikelyDuplicates(phone, normalized, Optional.of(byBoth))))
                .containsExactly(byAddress);
    }

    private CustomerId seed(int n, ContactName name, PhoneNumber phone) {
        return seed(n, name, phone, Address.of("רחוב " + n + ", תל אביב"));
    }

    private CustomerId seed(int n, ContactName name, PhoneNumber phone, Address address) {
        CustomerId id = CustomerId.of(new UUID(SEARCH_KEY_PREFIX, n));
        transactions.inTransaction(
                () -> customers.add(Customer.register(id, name, phone, address, Optional.empty(), DEFAULTS, CREATED)));
        return id;
    }

    private void change(CustomerId id, Consumer<Customer> change) {
        transactions.inTransaction(() -> {
            Customer customer = customers.find(id).orElseThrow();
            change.accept(customer);
            customers.save(customer);
        });
    }

    private static List<CustomerId> ids(List<CustomerSummary> summaries) {
        return summaries.stream().map(CustomerSummary::customer).toList();
    }

    // --- flagged customers (FR-63, FR-149, FR-217)

    @Test
    void GivenAGeocodedCustomerWithTwoFlags_WhenListing_ThenItComesBackOnceWithItsPointQualityFlagsAndVersion() {
        int n = 1;
        saveCustomer(customerGeocodedOutsideAndPartly(n));

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.customer()).isEqualTo(customerId(n));
            assertThat(flagged.name()).isEqualTo(name(n));
            assertThat(flagged.address()).isEqualTo(address(n));
            assertThat(flagged.location()).isEqualTo(new Location.Geocoded(OUTSIDE, MatchQuality.PARTIAL));
            assertThat(flagged.flags()).containsExactly(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA);
            assertThat(flagged.version()).isEqualTo(Version.of(0));
        });
    }

    @Test
    void GivenACustomerGeocodingFoundNothingFor_WhenListing_ThenItComesBackWithNoLocationAndNoMatch() {
        int n = 2;
        saveCustomer(customerNotFoundByGeocoder(n));

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.location()).isEqualTo(new Location.Missing());
            assertThat(flagged.flags()).containsExactly(AddressFlag.NO_MATCH);
        });
    }

    @Test
    void GivenACustomerChangedSinceItWasAdded_WhenListing_ThenItCarriesItsCurrentVersion() {
        int n = 3;
        saveCustomer(customerNotFoundByGeocoder(n));
        transactions.inTransaction(() -> {
            Customer customer = customers.find(customerId(n)).orElseThrow();
            customer.recordGeocode(
                    new GeocodeResult.Found(NormalizedAddress.of(address(n)), OUTSIDE, MatchQuality.PARTIAL, 12.5),
                    AREA);
            customers.save(customer);
            return customer;
        });

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.version()).isEqualTo(Version.of(1));
            assertThat(flagged.location()).isEqualTo(new Location.Geocoded(OUTSIDE, MatchQuality.PARTIAL));
            assertThat(flagged.flags()).containsExactly(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA);
        });
    }

    @Test
    void GivenFlaggedCustomers_WhenListing_ThenTheyAreOrderedByName() {
        // "QXFLAG 41" sorts before "QXFLAG 5", so the name's order is not the key's.
        saveCustomer(customerNotFoundByGeocoder(5));
        saveCustomer(customerNotFoundByGeocoder(41));

        assertThat(flaggedAmong(5, 41))
                .extracting(FlaggedCustomer::customer)
                .containsExactly(customerId(41), customerId(5));
    }

    @Test
    void GivenThreeFlaggedCustomersWhoseNamesSortApartFromTheirKeysAndAddresses_WhenListing_ThenTheyAreOrderedByName() {
        // By key the order is 10, 11, 12, by address 10, 12, 11, and by a HashMap of their keys
        // 12, 10, 11: only the names give 11, 12, 10.
        saveCustomer(customerNotFoundByGeocoder(registeredCustomer(10, "Gal", "אחד העם 1, תל אביב")));
        saveCustomer(customerNotFoundByGeocoder(registeredCustomer(11, "Avi", "גורדון 1, תל אביב")));
        saveCustomer(customerNotFoundByGeocoder(registeredCustomer(12, "Dana", "בלפור 1, תל אביב")));

        assertThat(flaggedAmong(10, 11, 12))
                .extracting(FlaggedCustomer::customer)
                .containsExactly(customerId(11), customerId(12), customerId(10));
    }

    @Test
    void GivenTwoFlaggedCustomersWithOneName_WhenListing_ThenTheLowerIdComesFirstEachWithBothItsFlags() {
        saveCustomer(customerGeocodedOutsideAndPartly(registeredCustomer(14, "Noa", "ויצמן 14, תל אביב")));
        saveCustomer(customerGeocodedOutsideAndPartly(registeredCustomer(13, "Noa", "ויצמן 13, תל אביב")));

        assertThat(flaggedAmong(13, 14))
                .satisfiesExactly(
                        first -> {
                            assertThat(first.customer()).isEqualTo(customerId(13));
                            assertThat(first.flags())
                                    .containsExactly(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA);
                        },
                        second -> {
                            assertThat(second.customer()).isEqualTo(customerId(14));
                            assertThat(second.flags())
                                    .containsExactly(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA);
                        });
    }

    @Test
    void GivenACustomerAnImportCreated_WhenListing_ThenItComesBackWithNoLocationAndTheImportFlag() {
        int n = 15;
        saveCustomer(
                CustomerBuilder.registeredFromImport(customerId(n), name(n), phone(n), address(n), DEFAULTS, CREATED));

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.location()).isEqualTo(new Location.Missing());
            assertThat(flagged.flags()).containsExactly(AddressFlag.CREATED_BY_IMPORT);
        });
    }

    @Test
    void GivenARetiredFlaggedCustomer_WhenListing_ThenItIsLeftOut() {
        int n = 6;
        Customer customer = customerGeocodedOutsideAndPartly(n);
        customer.retire(InUse.NONE, RETIRED_AT);
        saveCustomer(customer);

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAHandPlacedCustomer_WhenListing_ThenItIsLeftOut() {
        int n = 7;
        Customer customer = customerNotFoundByGeocoder(n);
        customer.placeLocation(INSIDE, AREA);
        saveCustomer(customer);

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAnActiveCustomerWithNoFlag_WhenListing_ThenItIsLeftOut() {
        int n = 8;
        saveCustomer(registeredCustomer(n));

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAStoredNameTheNameRuleRefuses_WhenListing_ThenTheConvertersStoredStateInvalidIsTheCause() {
        int n = 9;
        saveCustomer(customerNotFoundByGeocoder(n));

        // The damage and the read share a transaction, which the refused read rolls back, so no other
        // test's list meets the damaged name.
        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    jdbc.sql("UPDATE orders.customer SET name = ' ' WHERE id = ?")
                            .param(customerId(n).value())
                            .update();
                    return views.listFlaggedCustomers();
                }))
                .satisfies(thrown -> assertThat(StoredStates.findStoredStateInvalid(thrown))
                        .hasValueSatisfying(
                                invalid -> assertThat(invalid.subject()).isEqualTo("ContactName")));
    }

    // --- states, reached through the domain's commands

    private void saveCustomer(Customer customer) {
        transactions.inTransaction(() -> {
            customers.add(customer);
            return customer;
        });
    }

    private static Customer registeredCustomer(int n) {
        return registeredCustomer(n, name(n).text(), address(n).text());
    }

    /** Customer {@code n} under a name and address of the test's choosing. */
    private static Customer registeredCustomer(int n, String name, String address) {
        return Customer.register(
                customerId(n),
                ContactName.of(name),
                phone(n),
                Address.of(address),
                DriverNote.of("הכניסה מהחצר " + n),
                DEFAULTS,
                CREATED);
    }

    /** Geocoded outside the service area with a partial match, so it carries two flags. */
    private static Customer customerGeocodedOutsideAndPartly(int n) {
        return customerGeocodedOutsideAndPartly(registeredCustomer(n));
    }

    private static Customer customerGeocodedOutsideAndPartly(Customer customer) {
        customer.recordGeocode(
                new GeocodeResult.Found(
                        NormalizedAddress.of(customer.address().orElseThrow()), OUTSIDE, MatchQuality.PARTIAL, 12.5),
                AREA);
        return customer;
    }

    private static Customer customerNotFoundByGeocoder(int n) {
        return customerNotFoundByGeocoder(registeredCustomer(n));
    }

    private static Customer customerNotFoundByGeocoder(Customer customer) {
        customer.recordGeocode(
                new GeocodeResult.NotFound(
                        NormalizedAddress.of(customer.address().orElseThrow())),
                AREA);
        return customer;
    }

    // --- reads and keys

    /** The flagged customers among this test's own, in the view's order. */
    private List<FlaggedCustomer> flaggedAmong(int... ns) {
        Set<CustomerId> ours =
                Arrays.stream(ns).mapToObj(OrdersViewsPersistenceIT::customerId).collect(Collectors.toSet());
        return transactions.inTransaction(() -> views.listFlaggedCustomers().stream()
                .filter(flagged -> ours.contains(flagged.customer()))
                .toList());
    }

    private static CustomerId customerId(int n) {
        return CustomerId.of(new UUID(FLAGGED_KEY_PREFIX, n));
    }

    private static ContactName name(int n) {
        return ContactName.of("QXFLAG " + n);
    }

    /** An Israeli mobile number of its own for each {@code n}, in a band no other test uses. */
    private static PhoneNumber phone(int n) {
        return PhoneNumber.ofStored("+97252%07d".formatted(6_000_000 + n));
    }

    private static Address address(int n) {
        return Address.of("ויצמן " + n + ", תל אביב");
    }

    // --- a date's orders (FR-15, FR-76, FR-320, BR-14, BR-22)

    @Test
    void GivenAnOrderWhoseCustomerHasNoLocation_WhenTheDatesUncancelledOrdersAreRead_ThenItsLocationIsEmpty() {
        int n = 1;
        saveCustomer(customerNotFoundByGeocoder(datedCustomer(n)));
        OrderId order = placeOrder(n, 1, bareDetails(false));

        assertThat(factsOn(n)).singleElement().satisfies(fact -> {
            assertThat(fact.order()).isEqualTo(order);
            assertThat(fact.location()).isEmpty();
            assertThat(fact.isOutsideServiceArea()).isFalse();
        });
    }

    @Test
    void GivenAHandPlacedCustomer_WhenTheDatesUncancelledOrdersAreRead_ThenItHasThePlacedPointAndIsNotOutside() {
        int n = 2;
        Customer customer = customerGeocodedOutsideAndPartly(datedCustomer(n));
        customer.placeLocation(INSIDE, AREA);
        saveCustomer(customer);
        OrderId order = placeOrder(n, 1, bareDetails(false));

        // Apart from the point and the outside flag, each part comes from the order's own columns.
        // Its window and service time are the customer's defaults, which placing copied (BR-49,
        // BR-124).
        assertThat(factsOn(n))
                .containsExactly(new OrderFact(
                        order,
                        Attempt.FIRST,
                        Optional.of(INSIDE),
                        false,
                        TimeWindow.on(dateOf(n), LocalTime.of(9, 0), LocalTime.of(17, 0)),
                        Weight.kilograms(new BigDecimal("12.5")),
                        Volume.litres(new BigDecimal("40")),
                        Duration.ofSeconds(300),
                        Priority.of(2),
                        false,
                        PLACED_AT,
                        PLACED_AT));
    }

    @Test
    void GivenACustomerFlaggedOutsideTheServiceArea_WhenTheDatesUncancelledOrdersAreRead_ThenTheOrderIsOutside() {
        int n = 3;
        saveCustomer(customerGeocodedOutsideAndPartly(datedCustomer(n)));
        placeOrder(n, 1, bareDetails(false));

        assertThat(factsOn(n)).singleElement().satisfies(fact -> {
            assertThat(fact.location()).contains(OUTSIDE);
            assertThat(fact.isOutsideServiceArea()).isTrue();
        });
    }

    @Test
    void GivenACancelledOrder_WhenTheDatesUncancelledOrdersAreRead_ThenItIsLeftOut() {
        int n = 4;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        OrderId kept = placeOrder(n, 1, bareDetails(false));
        OrderId cancelled = placeOrder(n, 2, bareDetails(false));
        cancel(cancelled);

        assertThat(factsOn(n)).extracting(OrderFact::order).containsExactly(kept);
    }

    @Test
    void GivenOrdersOnTwoDates_WhenOneDateIsRead_ThenOnlyItsOrdersComeBack() {
        int n = 5;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        OrderId first = placeOrder(n, 1, bareDetails(false));
        OrderId second = placeOrder(n, 2, bareDetails(false));
        placeOrderOn(n, 3, dateOf(n).value().plusDays(1), bareDetails(false));

        assertThat(factsOn(n)).extracting(OrderFact::order).containsExactlyInAnyOrder(first, second);
    }

    @Test
    void GivenAnImportedOrderWithDoorYes_WhenTheDatesUncancelledOrdersAreRead_ThenLeaveAtDoorIsTrue() {
        int n = 7;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        // An import row whose door column is "yes" carries leaveAtDoor into the order it places.
        placeOrder(n, 1, bareDetails(true));

        assertThat(factsOn(n))
                .singleElement()
                .satisfies(fact -> assertThat(fact.leaveAtDoor()).isTrue());
    }

    @Test
    void GivenADateWithNoOrder_WhenItsOrdersAreRead_ThenBothReadsAreEmpty() {
        int n = 8;

        assertThat(factsOn(n)).isEmpty();
        assertThat(rowsOn(n)).isEmpty();
    }

    @Test
    void
            GivenACancelledOrderAndACustomerWithAFlag_WhenOrdersOnTheDateAreRead_ThenTheCancelledOrderIsListedAsCancelledAndTheRowCarriesTheLocationAndFlags() {
        int n = 9;
        saveCustomer(customerGeocodedOutsideAndPartly(datedCustomer(n)));
        OrderId order = placeOrder(n, 1, withReference(bareDetails(false), "SHOP-9"));
        cancel(order);

        assertThat(rowsOn(n))
                .containsExactly(new OrderRow(
                        order,
                        datedCustomerId(n),
                        Optional.of(datedName(n)),
                        Optional.of(datedAddress(n)),
                        TimeWindow.on(dateOf(n), LocalTime.of(9, 0), LocalTime.of(17, 0)),
                        Weight.kilograms(new BigDecimal("12.5")),
                        Volume.litres(new BigDecimal("40")),
                        Priority.of(2),
                        false,
                        ExternalReference.of("SHOP-9"),
                        Attempt.FIRST,
                        true,
                        Optional.of(OUTSIDE),
                        Set.of(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA)));
    }

    @Test
    void GivenThreeOrdersPlacedOutOfWindowOrder_WhenOrdersOnTheDateAreRead_ThenTheyComeInWindowOrder() {
        int n = 10;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        OrderId afternoon = placeOrder(n, 1, detailsWithWindow(dateOf(n), LocalTime.of(14, 0), LocalTime.of(16, 0)));
        OrderId lateMorning = placeOrder(n, 2, detailsWithWindow(dateOf(n), LocalTime.of(9, 0), LocalTime.of(12, 0)));
        OrderId morning = placeOrder(n, 3, detailsWithWindow(dateOf(n), LocalTime.of(9, 0), LocalTime.of(11, 0)));

        // By start, then by end; by key the order would be 1, 2, 3.
        assertThat(rowsOn(n)).extracting(OrderRow::order).containsExactly(morning, lateMorning, afternoon);
    }

    @Test
    void GivenAnAnonymizedCustomer_WhenOrdersOnTheDateAreRead_ThenItsRowHasNoNameAddressOrLocation() {
        int n = 11;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        placeOrder(n, 1, bareDetails(false));
        change(datedCustomerId(n), customer -> customer.anonymize(Optional.empty(), RETENTION_OVER));

        assertThat(rowsOn(n)).singleElement().satisfies(row -> {
            assertThat(row.customerName()).isEmpty();
            assertThat(row.address()).isEmpty();
            assertThat(row.location()).isEmpty();
            assertThat(row.flags()).isEmpty();
        });
    }

    @Test
    void
            GivenAStoredCustomerNameTheNameRuleRefuses_WhenOrdersOnTheDateAreRead_ThenTheConvertersStoredStateInvalidIsTheCause() {
        int n = 12;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        placeOrder(n, 1, bareDetails(false));

        // The damage and the read share a transaction, which the refused read rolls back.
        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    jdbc.sql("UPDATE orders.customer SET name = ' ' WHERE id = ?")
                            .param(datedCustomerId(n).value())
                            .update();
                    return views.listOrdersOn(dateOf(n));
                }))
                .satisfies(thrown -> assertThat(StoredStates.findStoredStateInvalid(thrown))
                        .hasValueSatisfying(
                                invalid -> assertThat(invalid.subject()).isEqualTo("ContactName")));
    }

    @Test
    void
            GivenAnOrderWithItsOwnServiceTimePutBackOnItsDateAnHourLater_WhenBothReadsAreRead_ThenEachTakesItsOwnColumns() {
        int n = 13;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        // A service time of its own, unlike the customer's 300 seconds, and a door flag, set.
        OrderId order = placeOrder(n, 1, withServiceTime(bareDetails(true), ServiceTime.ofSeconds(240)));
        TimeWindow later = TimeWindow.on(dateOf(n), LocalTime.of(10, 0), LocalTime.of(13, 0));
        Instant anHourLater = PLACED_AT.plusSeconds(3_600);
        // Put back on its own date, it starts its second attempt and changes, but never left its
        // date, so the time it joined stays (BR-71): each time column differs from the other.
        transactions.inTransaction(() -> {
            Order placedOrder = orders.find(order).orElseThrow();
            placedOrder.putBack(
                    new Placement.Dropped(Attempt.FIRST, Placement.PlanStatus.IN_FORCE),
                    new StopState.NoFact(),
                    later,
                    orders.readCapacityUnderLock(dateOf(n)),
                    TODAY,
                    anHourLater);
            orders.save(placedOrder);
            return placedOrder;
        });

        assertThat(factsOn(n))
                .containsExactly(new OrderFact(
                        order,
                        Attempt.FIRST.next(),
                        Optional.of(INSIDE),
                        false,
                        later,
                        Weight.kilograms(new BigDecimal("12.5")),
                        Volume.litres(new BigDecimal("40")),
                        Duration.ofSeconds(240),
                        Priority.of(2),
                        true,
                        PLACED_AT,
                        anHourLater));
        assertThat(rowsOn(n)).singleElement().satisfies(row -> {
            assertThat(row.attempt()).isEqualTo(Attempt.FIRST.next());
            assertThat(row.window()).isEqualTo(later);
            assertThat(row.leaveAtDoor()).isTrue();
            assertThat(row.isCancelled()).isFalse();
        });
    }

    @Test
    void GivenTwoOrdersWithTheSameWindowPlacedOutOfKeyOrder_WhenBothReadsAreRead_ThenTheyComeInKeyOrder() {
        int n = 14;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        OrderId second = placeOrder(n, 2, bareDetails(false));
        OrderId first = placeOrder(n, 1, bareDetails(false));

        // The same window, so the order's ID decides, not the order they were placed in.
        assertThat(factsOn(n)).extracting(OrderFact::order).containsExactly(first, second);
        assertThat(rowsOn(n)).extracting(OrderRow::order).containsExactly(first, second);
    }

    @Test
    void
            GivenAStoredCustomerNameTheNameRuleRefuses_WhenTheDatesUncancelledOrdersAreRead_ThenTheSolveStillGetsTheOrder() {
        int n = 15;
        saveCustomer(customerPlacedByHand(datedCustomer(n)));
        OrderId order = placeOrder(n, 1, bareDetails(false));
        List<OrderFact> read = new ArrayList<>();

        // The solve reads no name, so a damaged one can't fail it; the damage is rolled back.
        transactions.inRolledBackTransaction(() -> {
            jdbc.sql("UPDATE orders.customer SET name = ' ' WHERE id = ?")
                    .param(datedCustomerId(n).value())
                    .update();
            read.addAll(views.listUncancelledOn(dateOf(n)));
        });

        assertThat(read).extracting(OrderFact::order).containsExactly(order);
    }

    // --- a page of every order (FR-421, FR-259)

    @Test
    void GivenOrdersOnThreeDates_WhenSearchedWithNoFilter_ThenTheLatestDateComesFirstAndEachDateIsInWindowOrder() {
        int c = 1;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate first = LAST_DAY.minusDays(4);
        LocalDate second = LAST_DAY.minusDays(3);
        OrderId onTheFirst =
                placeOrderForSearch(c, 1, first, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        OrderId afternoon =
                placeOrderForSearch(c, 2, LAST_DAY, LocalTime.of(14, 0), LocalTime.of(16, 0), Optional.empty());
        OrderId onTheSecond =
                placeOrderForSearch(c, 3, second, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        OrderId morning =
                placeOrderForSearch(c, 4, LAST_DAY, LocalTime.of(9, 0), LocalTime.of(11, 0), Optional.empty());

        assertThat(rowsOfSearchedCustomer(search(EVERY_ORDER, 0, 50), c))
                .extracting(OrderRow::order)
                .containsExactly(morning, afternoon, onTheSecond, onTheFirst);
    }

    @Test
    void GivenCustomersWithTwoFlags_WhenAPageIsRead_ThenItHoldsAsManyOrdersAsItsLimit() {
        int c = 2;
        saveCustomer(customerGeocodedOutsideAndPartly(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        List<OrderId> placed = List.of(
                placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(10, 0), Optional.empty()),
                placeOrderForSearch(c, 2, day, LocalTime.of(10, 0), LocalTime.of(11, 0), Optional.empty()),
                placeOrderForSearch(c, 3, day, LocalTime.of(11, 0), LocalTime.of(12, 0), Optional.empty()));

        // Each order's customer has two flags, so a limit on the joined rows would answer one order.
        List<OrderRow> firstPage = search(filterOnDays(day, day), 0, 2);
        List<OrderRow> secondPage = search(filterOnDays(day, day), 2, 2);

        assertThat(firstPage).extracting(OrderRow::order).containsExactly(placed.get(0), placed.get(1));
        assertThat(firstPage)
                .allSatisfy(row -> assertThat(row.flags())
                        .containsExactlyInAnyOrder(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA));
        assertThat(secondPage).extracting(OrderRow::order).containsExactly(placed.get(2));
    }

    @Test
    void GivenOrdersThatShareAWindow_WhenEveryPageIsRead_ThenEachOrderComesOnce() {
        int c = 3;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        List<OrderId> placed = new ArrayList<>();
        for (int o = 5; o >= 1; o--) {
            placed.addFirst(placeOrderForSearch(c, o, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty()));
        }

        List<OrderId> read = new ArrayList<>();
        for (int offset = 0; offset < 6; offset += 2) {
            search(filterOnDays(day, day), offset, 2).forEach(row -> read.add(row.order()));
        }

        // One window, so the order's ID decides, and no page repeats or skips one.
        assertThat(read).containsExactlyElementsOf(placed);
    }

    @Test
    void GivenAFirstAndALastDate_WhenSearched_ThenBothDatesAreIncluded() {
        int c = 4;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        List<OrderId> placed = new ArrayList<>();
        for (int o = 0; o < 4; o++) {
            placed.add(placeOrderForSearch(
                    c, o + 1, day.plusDays(o), LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty()));
        }

        assertThat(search(filterOnDays(day.plusDays(1), day.plusDays(2)), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(placed.get(2), placed.get(1));
        assertThat(search(filterOnDays(day.plusDays(2), day.plusDays(1)), 0, 50))
                .isEmpty();
    }

    @Test
    void GivenACustomersPhoneInAnyTypedForm_WhenSearched_ThenItsOrdersAreFound() {
        int c = 5;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 1, "QXORDSRCH " + (c + 1))));
        LocalDate day = searchDay(c);
        OrderId order = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        for (String typed : List.of("054-110-0005", "0541100005", "+972 54 110 0005", "00972541100005", "1100005")) {
            assertThat(search(filterWithText(typed, day), 0, 50))
                    .as(typed)
                    .extracting(OrderRow::order)
                    .containsExactly(order);
        }
    }

    @Test
    void GivenAPartOfAReference_WhenSearchedInAnotherLetterCase_ThenItsOrderIsFound() {
        int c = 7;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        OrderId order =
                placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.of("QXShop-7781"));
        placeOrderForSearch(c, 2, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.of("OTHER-7782"));

        assertThat(search(filterWithText("shop-778", day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(order);
    }

    @Test
    void GivenAnAddressWrittenInFull_WhenSearchedByAPartOfIt_ThenItsOrdersAreFound() {
        int c = 8;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 1, "QXORDSRCH " + (c + 1))));
        LocalDate day = searchDay(c);
        OrderId order = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        // Matched through the normalized address, whose punctuation reads as a space (FR-398).
        assertThat(search(filterWithText("החיפוש 8 חיפה", day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(order);
    }

    @Test
    void GivenATextWithAnUnderscore_WhenSearched_ThenOnlyTheLiteralMatchIsFound() {
        int c = 10;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QX_UNDER " + c)));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 1, "QXAUNDER " + (c + 1))));
        LocalDate day = searchDay(c);
        OrderId literal = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        assertThat(search(filterWithText("QX_UNDER", day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(literal);
    }

    @Test
    void GivenATextOfUnicodeSpace_WhenSearched_ThenNoOrderIsFound() {
        int c = 12;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        assertThat(search(filterOnDays(day, day), 0, 50)).hasSize(1);
        for (int nothingToSee : RENDERS_AS_NOTHING) {
            assertThat(search(filterWithText(Character.toString(nothingToSee), day), 0, 50))
                    .as("U+%04X", nothingToSee)
                    .isEmpty();
        }
    }

    @Test
    void GivenACustomerFlaggedOnlyByAnImport_WhenOnlyAddressesToCheckAreAsked_ThenItsOrdersAreLeftOut() {
        int c = 13;
        CustomerId imported = searchedCustomerId(c);
        saveCustomer(CustomerBuilder.registeredFromImport(
                imported, ContactName.of("QXORDSRCH " + c), searchedPhone(c), searchedAddress(c), DEFAULTS, CREATED));
        saveCustomer(customerNotFoundByGeocoder(searchedCustomer(c + 1, "QXORDSRCH " + (c + 1))));
        saveCustomer(customerNotFoundByGeocoder(searchedCustomer(c + 2, "QXORDSRCH " + (c + 2))));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 3, "QXORDSRCH " + (c + 3))));
        LocalDate day = searchDay(c);
        placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        OrderId toCheck = placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 2, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 3, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        change(searchedCustomerId(c + 2), customer -> customer.retire(InUse.NONE, RETIRED_AT));

        // Only the active customer with a flag the dispatcher acts on: not the import's flag alone,
        // not a retired customer, and not one with no flag.
        assertThat(search(
                        new OrderFilter(
                                Optional.empty(),
                                Optional.of(DeliveryDate.of(day)),
                                Optional.of(DeliveryDate.of(day)),
                                true),
                        0,
                        50))
                .extracting(OrderRow::order)
                .containsExactly(toCheck);
    }

    @Test
    void GivenATextADateAndTheAddressFilter_WhenSearched_ThenOnlyOrdersThatMatchAllAreFound() {
        int c = 17;
        saveCustomer(customerNotFoundByGeocoder(searchedCustomer(c, "QXALLTHREE " + c)));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 1, "QXALLTHREE " + (c + 1))));
        saveCustomer(customerNotFoundByGeocoder(searchedCustomer(c + 2, "QXORDSRCH " + (c + 2))));
        LocalDate day = searchDay(c);
        OrderId matchesAll = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c, 2, day.plusDays(1), LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 2, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        assertThat(search(
                        new OrderFilter(
                                Optional.of("QXALLTHREE"),
                                Optional.of(DeliveryDate.of(day)),
                                Optional.of(DeliveryDate.of(day)),
                                true),
                        0,
                        50))
                .extracting(OrderRow::order)
                .containsExactly(matchesAll);
    }

    @Test
    void GivenAnAnonymizedCustomer_WhenSearchedWithNoFilter_ThenItsOrderHasNoNameAddressOrLocation() {
        int c = 20;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        OrderId order = placeOrderForSearch(
                c, 1, LAST_DAY.minusDays(1), LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        change(searchedCustomerId(c), customer -> customer.anonymize(Optional.empty(), RETENTION_OVER));

        assertThat(rowsOfSearchedCustomer(search(EVERY_ORDER, 0, 50), c))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.order()).isEqualTo(order);
                    assertThat(row.customerName()).isEmpty();
                    assertThat(row.address()).isEmpty();
                    assertThat(row.location()).isEmpty();
                    assertThat(row.flags()).isEmpty();
                });
    }

    @Test
    void GivenACancelledOrder_WhenSearchedWithNoFilter_ThenItIsListedAsCancelled() {
        int c = 21;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        OrderId order = placeOrderForSearch(
                c, 1, LAST_DAY.minusDays(1), LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.of("QX-CANCELLED"));
        cancel(order);

        assertThat(rowsOfSearchedCustomer(search(EVERY_ORDER, 0, 50), c))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.order()).isEqualTo(order);
                    assertThat(row.isCancelled()).isTrue();
                    assertThat(row.customerName()).contains(ContactName.of("QXORDSRCH " + c));
                    assertThat(row.reference())
                            .contains(ExternalReference.of("QX-CANCELLED").orElseThrow());
                    assertThat(row.location()).contains(INSIDE);
                });
    }

    @Test
    void GivenOrdersWhoseIdsRunAgainstTheListsOrder_WhenReadOneAPageAndAllAtOnce_ThenBothAreInTheListsOrder() {
        int c = 22;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        LocalDate next = day.plusDays(1);
        OrderId earlierDay = placeOrderForSearch(c, 1, day, LocalTime.of(8, 0), LocalTime.of(9, 0), Optional.empty());
        OrderId afternoon = placeOrderForSearch(c, 2, next, LocalTime.of(14, 0), LocalTime.of(16, 0), Optional.empty());
        OrderId allDay = placeOrderForSearch(c, 3, next, LocalTime.of(9, 0), LocalTime.of(18, 0), Optional.empty());
        OrderId morning = placeOrderForSearch(c, 4, next, LocalTime.of(9, 0), LocalTime.of(11, 0), Optional.empty());

        // Reading one order a page checks the order of the first query, which picks each page's
        // IDs; reading all at once checks the order of the second.
        List<OrderId> oneAPage = new ArrayList<>();
        for (int offset = 0; offset < 4; offset++) {
            search(filterOnDays(day, next), offset, 1).forEach(row -> oneAPage.add(row.order()));
        }

        assertThat(oneAPage).containsExactly(morning, allDay, afternoon, earlierDay);
        assertThat(search(filterOnDays(day, next), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(morning, allDay, afternoon, earlierDay);
    }

    @Test
    void GivenATextOfPunctuationAlone_WhenSearched_ThenNoOrderWithoutItIsFound() {
        int c = 23;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        // A "-" normalizes to nothing, which would otherwise match every address.
        assertThat(search(filterWithText("-", day), 0, 50)).isEmpty();
    }

    @Test
    void GivenANameAndAnAddress_WhenEachIsTypedInAnotherFormWithSpacesAround_ThenTheirOrderIsFound() {
        int c = 24;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXPadded " + c)));
        saveCustomer(customerPlacedByHand(searchedCustomer(c + 1, "QXORDSRCH " + (c + 1))));
        LocalDate day = searchDay(c);
        OrderId order = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        placeOrderForSearch(c + 1, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());

        for (String typed : List.of("  qxpadded ", " שד' החיפוש " + c + ", חיפה ")) {
            assertThat(search(filterWithText(typed, day), 0, 50))
                    .as(typed)
                    .extracting(OrderRow::order)
                    .containsExactly(order);
        }
    }

    @Test
    void GivenARetiredCustomer_WhenSearchedWithAndWithoutItsName_ThenItsOrderIsListed() {
        int c = 26;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXRETIREE " + c)));
        LocalDate day = searchDay(c);
        OrderId order = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        change(searchedCustomerId(c), customer -> customer.retire(InUse.NONE, RETIRED_AT));

        assertThat(search(filterOnDays(day, day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(order);
        assertThat(search(filterWithText("QXRETIREE", day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(order);
    }

    @Test
    void GivenAnImportedCustomerGeocodingFoundNothingFor_WhenOnlyAddressesToCheckAreAsked_ThenItsOrderIsFound() {
        int c = 27;
        saveCustomer(customerNotFoundByGeocoder(CustomerBuilder.registeredFromImport(
                searchedCustomerId(c),
                ContactName.of("QXORDSRCH " + c),
                searchedPhone(c),
                searchedAddress(c),
                DEFAULTS,
                CREATED)));
        LocalDate day = searchDay(c);
        OrderId order = placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.empty());
        DeliveryDate on = DeliveryDate.of(day);

        // It keeps the import's flag beside the one to act on (FR-311), so the import's must not hide it.
        assertThat(search(new OrderFilter(Optional.empty(), Optional.of(on), Optional.of(on), true), 0, 50))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.order()).isEqualTo(order);
                    assertThat(row.flags())
                            .containsExactlyInAnyOrder(AddressFlag.CREATED_BY_IMPORT, AddressFlag.NO_MATCH);
                });
    }

    @Test
    void GivenAReferencePastedWithInvisibleEnds_WhenSearched_ThenItsOrderIsFound() {
        int c = 28;
        saveCustomer(customerPlacedByHand(searchedCustomer(c, "QXORDSRCH " + c)));
        LocalDate day = searchDay(c);
        OrderId order =
                placeOrderForSearch(c, 1, day, LocalTime.of(9, 0), LocalTime.of(17, 0), Optional.of("QXPASTED-28"));

        // Copied from Hebrew text, a reference often brings a direction mark or a no-break space along.
        String pasted = Character.toString(0x200F) + "QXPASTED-28" + Character.toString(0x00A0);
        assertThat(search(filterWithText(pasted, day), 0, 50))
                .extracting(OrderRow::order)
                .containsExactly(order);
    }

    private List<OrderRow> search(OrderFilter filter, int offset, int limit) {
        return transactions.inTransaction(() -> views.listOrders(filter, offset, limit));
    }

    /** The rows of search test {@code c}'s customer, in the page's order. */
    private static List<OrderRow> rowsOfSearchedCustomer(List<OrderRow> rows, int c) {
        return rows.stream()
                .filter(row -> row.customer().equals(searchedCustomerId(c)))
                .toList();
    }

    private static OrderFilter filterOnDays(LocalDate from, LocalDate to) {
        return new OrderFilter(
                Optional.empty(), Optional.of(DeliveryDate.of(from)), Optional.of(DeliveryDate.of(to)), false);
    }

    /** A text, narrowed to one day of the test's own. */
    private static OrderFilter filterWithText(String text, LocalDate day) {
        return new OrderFilter(
                Optional.of(text), Optional.of(DeliveryDate.of(day)), Optional.of(DeliveryDate.of(day)), false);
    }

    /** Order {@code o} of search customer {@code c}, with a window of its own on a date. */
    private OrderId placeOrderForSearch(
            int c, int o, LocalDate date, LocalTime start, LocalTime end, Optional<String> reference) {
        OrderId id = OrderId.of(new UUID(SEARCHED_KEY_PREFIX + 1, 100L * c + o));
        DeliveryDate on = DeliveryDate.of(date);
        OrderDetails windowed = detailsWithWindow(on, start, end);
        OrderDetails details =
                reference.map(text -> withReference(windowed, text)).orElse(windowed);
        transactions.inTransaction(() -> {
            Order order = Order.place(
                    id,
                    searchedCustomerId(c),
                    details,
                    DEFAULTS,
                    orders.readCapacityUnderLock(on),
                    date.minusDays(1),
                    PLACED_AT);
            orders.add(order);
            return order;
        });
        return id;
    }

    private static Customer searchedCustomer(int c, String name) {
        return Customer.register(
                searchedCustomerId(c),
                ContactName.of(name),
                searchedPhone(c),
                searchedAddress(c),
                Optional.empty(),
                DEFAULTS,
                CREATED);
    }

    private static CustomerId searchedCustomerId(int c) {
        return CustomerId.of(new UUID(SEARCHED_KEY_PREFIX, c));
    }

    /** An Israeli mobile number of its own for each {@code c}, in a band no other test uses. */
    private static PhoneNumber searchedPhone(int c) {
        return PhoneNumber.ofStored("+97254%07d".formatted(1_100_000 + c));
    }

    private static Address searchedAddress(int c) {
        return Address.of("שדרות החיפוש " + c + ", חיפה");
    }

    /** Search test {@code c}'s own first day, ten days apart from the next number's. */
    private static LocalDate searchDay(int c) {
        return FIRST_SEARCH_DAY.plusDays(10L * c);
    }

    private List<OrderFact> factsOn(int n) {
        return transactions.inTransaction(() -> views.listUncancelledOn(dateOf(n)));
    }

    private List<OrderRow> rowsOn(int n) {
        return transactions.inTransaction(() -> views.listOrdersOn(dateOf(n)));
    }

    /** Order {@code o} of test {@code n}, for its customer, placed on its date. */
    private OrderId placeOrder(int n, int o, OrderDetails details) {
        return placeOrderOn(n, o, dateOf(n).value(), details);
    }

    private OrderId placeOrderOn(int n, int o, LocalDate date, OrderDetails details) {
        OrderId id = OrderId.of(new UUID(DATED_KEY_PREFIX + 1, 100L * n + o));
        transactions.inTransaction(() -> {
            Order order = Order.place(
                    id,
                    datedCustomerId(n),
                    details,
                    DEFAULTS,
                    orders.readCapacityUnderLock(DeliveryDate.of(date)),
                    TODAY,
                    PLACED_AT);
            orders.add(order);
            return order;
        });
        return id;
    }

    private void cancel(OrderId id) {
        transactions.inTransaction(() -> {
            Order order = orders.find(id).orElseThrow();
            order.cancel(new StopState.NoFact(), CANCELLED_AT);
            orders.save(order);
            return order;
        });
    }

    /** No window or service time of its own, so the customer's defaults decide. */
    private static OrderDetails bareDetails(boolean leaveAtDoor) {
        return new OrderDetails(
                Optional.empty(),
                Weight.kilograms(new BigDecimal("12.5")),
                Volume.litres(new BigDecimal("40")),
                Optional.empty(),
                Priority.of(2),
                leaveAtDoor,
                Optional.empty(),
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
    }

    private static OrderDetails withReference(OrderDetails base, String reference) {
        return new OrderDetails(
                base.window(),
                base.weight(),
                base.volume(),
                base.serviceTime(),
                base.priority(),
                base.leaveAtDoor(),
                ExternalReference.of(reference),
                base.recipient(),
                base.note(),
                base.access());
    }

    /** A service time of its own, which the customer's default doesn't replace. */
    private static OrderDetails withServiceTime(OrderDetails base, ServiceTime serviceTime) {
        return new OrderDetails(
                base.window(),
                base.weight(),
                base.volume(),
                Optional.of(serviceTime),
                base.priority(),
                base.leaveAtDoor(),
                base.reference(),
                base.recipient(),
                base.note(),
                base.access());
    }

    /** A window of its own on the date. */
    private static OrderDetails detailsWithWindow(DeliveryDate date, LocalTime start, LocalTime end) {
        OrderDetails base = bareDetails(false);
        return new OrderDetails(
                Optional.of(TimeWindow.on(date, start, end)),
                base.weight(),
                base.volume(),
                base.serviceTime(),
                base.priority(),
                base.leaveAtDoor(),
                base.reference(),
                base.recipient(),
                base.note(),
                base.access());
    }

    /** Located by hand inside the service area, so it carries no flag. */
    private static Customer customerPlacedByHand(Customer customer) {
        customer.placeLocation(INSIDE, AREA);
        return customer;
    }

    private static Customer datedCustomer(int n) {
        return Customer.register(
                datedCustomerId(n),
                datedName(n),
                PhoneNumber.ofStored("+97252%07d".formatted(7_000_000 + n)),
                datedAddress(n),
                Optional.empty(),
                DEFAULTS,
                CREATED);
    }

    private static CustomerId datedCustomerId(int n) {
        return CustomerId.of(new UUID(DATED_KEY_PREFIX, n));
    }

    private static ContactName datedName(int n) {
        return ContactName.of("Dated customer " + n);
    }

    private static Address datedAddress(int n) {
        return Address.of("הרצל " + n + ", תל אביב");
    }

    /** Test {@code n}'s own date, a week apart from the next test's. */
    private static DeliveryDate dateOf(int n) {
        return DeliveryDate.of(FIRST_DAY.plusDays(7L * n));
    }
}
