package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link JpaOrdersViews}, the core's first {@code *Views} read adapter, against PostgreSQL (ADR-178,
 * FR-134, FR-398, #196): the search scans the table (ADR-192), rebuilds each matching customer's
 * whole summary through the rules that first made it, leaves anonymized customers out, matches a
 * phone in any form and an address through its normalized text, and reports a damaged row as a
 * {@code StoredStateInvalid} incident. The pooled connection's reset to {@code READ COMMITTED} after
 * a view's read-only transaction is covered by {@code DispatchFlowApplicationIT} (ADR-178 decision
 * 8).
 *
 * <p>The database is shared and never cleaned, so each test seeds customers of its own under {@link
 * #KEY_PREFIX} and searches a token only they carry.
 */
@IntegrationTest
class OrdersViewsPersistenceIT {

    private static final long KEY_PREFIX = 0x0196f0a0_7669_6577L;
    private static final Instant CREATED = Instant.parse("2025-01-01T08:00:00Z");
    private static final Instant RETIRED_AT = CREATED.plusSeconds(60);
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
    @DatabaseOwner
    private JdbcClient owner;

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

        List<CustomerSummary> found = views.customersMatching("QXWHOLE", 50);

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

        List<CustomerId> found = ids(views.customersMatching(token, 50));

        // An anonymized row holds no name, phone or address (customer_anonymized_holds_nothing, V7),
        // so the token no longer matches it regardless of the query's state <> 'ANONYMIZED' (M17).
        assertThat(found).containsExactly(retired);
    }

    @Test
    void GivenAPhoneStoredInE164_WhenSearchedInAnyTypedForm_ThenTheCustomerIsFound() {
        // Stored E.164 is +972527654321; the dispatcher may type the national or international form.
        CustomerId customer = seed(5, ContactName.of("QXPHONE מרכז"), PhoneNumber.parse("052-765-4321"));

        for (String typed : List.of("052-765-4321", "+972 52 765 4321", "00972-52-765-4321")) {
            assertThat(ids(views.customersMatching(typed, 50)))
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
        assertThat(ids(views.customersMatching("רח' QXABBR", 50))).contains(customer);
    }

    @Test
    void GivenAStoredStateOlderThanItsCreation_WhenSearched_ThenStoredStateInvalid() {
        CustomerId retired = seed(7, ContactName.of("QXDAMAGED הדרום"), PhoneNumber.parse("03-333-3333"));
        change(retired, customer -> customer.retire(InUse.NONE, RETIRED_AT));
        owner.sql("UPDATE orders.customer SET state_since = ? WHERE id = ?")
                .params(CREATED.minusSeconds(1).atOffset(ZoneOffset.UTC), retired.value())
                .update();

        assertThatThrownBy(() -> views.customersMatching("QXDAMAGED", 50)).isInstanceOf(StoredStateInvalid.class);
    }

    @Test
    void GivenAPhoneEndingInDigitsThatStartWithZero_WhenSearchedByThoseDigits_ThenTheCustomerIsFound() {
        // Stored +972527650123; "0123" drops its leading 0 to "123", which the E.164 contains (item 18).
        CustomerId customer = seed(8, ContactName.of("QXZERO מרכז"), PhoneNumber.parse("052-765-0123"));

        assertThat(ids(views.customersMatching("0123", 50))).contains(customer);
    }

    @Test
    void GivenATextOfUnicodeSpace_WhenSearched_ThenNoCustomerIsFound() {
        // U+3000 passes the contract's \S but strips to empty, which must not match everyone (item 19).
        assertThat(views.customersMatching("\u3000", 50)).isEmpty();
    }

    @Test
    void GivenThreeCustomersSharingAToken_WhenSearched_ThenTheyComeBackInNameOrder() {
        CustomerId third = seed(10, ContactName.of("QXORDER 3"), PhoneNumber.parse("03-444-4444"));
        CustomerId first = seed(11, ContactName.of("QXORDER 1"), PhoneNumber.parse("03-555-5555"));
        CustomerId second = seed(12, ContactName.of("QXORDER 2"), PhoneNumber.parse("03-666-6666"));

        // Seeded out of name order; the SQL orders by name then ID (FR-134, M03).
        assertThat(ids(views.customersMatching("QXORDER", 50))).containsExactly(first, second, third);
    }

    @Test
    void GivenANameWithAnUnderscore_WhenSearchedForThatUnderscore_ThenOnlyTheLiteralMatchIsFound() {
        CustomerId underscore = seed(13, ContactName.of("QX_ESC אחד"), PhoneNumber.parse("03-777-7777"));
        seed(14, ContactName.of("QXAESC שני"), PhoneNumber.parse("03-888-8888"));

        // The underscore is escaped, so it matches itself, not any one character (M20).
        assertThat(ids(views.customersMatching("QX_ESC", 50))).containsExactly(underscore);
    }

    @Test
    void GivenASearchForPunctuationAlone_WhenSearched_ThenOnlyNamesHoldingItAreFound() {
        // A "-" has no digit and an empty normalized form, so only the name branch runs; the
        // empty-text guard keeps it from listing every customer (M21). Holds in the shared database.
        assertThat(views.customersMatching("-", 50))
                .allSatisfy(summary -> assertThat(summary.name().text()).contains("-"));
    }

    private CustomerId seed(int n, ContactName name, PhoneNumber phone) {
        return seed(n, name, phone, Address.of("רחוב " + n + ", תל אביב"));
    }

    private CustomerId seed(int n, ContactName name, PhoneNumber phone, Address address) {
        CustomerId id = CustomerId.of(new UUID(KEY_PREFIX, n));
        transactions.inTransaction(
                () -> customers.add(Customer.register(id, name, phone, address, Optional.empty(), DEFAULTS, CREATED)));
        return id;
    }

    private void change(CustomerId id, Consumer<Customer> change) {
        transactions.inTransaction(() -> {
            Customer customer = customers.get(id).orElseThrow();
            change.accept(customer);
            customers.save(customer);
        });
    }

    private static List<CustomerId> ids(List<CustomerSummary> summaries) {
        return summaries.stream().map(CustomerSummary::customer).toList();
    }
}
