package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link JpaOrdersViews#customersMatching} against PostgreSQL (FR-134, FR-398, #196): the native
 * query scans the table (ADR-192) and matches a name or a phone's digits, leaves anonymized
 * customers out, and {@link com.dispatchflow.orders.domain.Customer.State#ofStored} rebuilds each
 * one's state.
 * The database is shared and never cleaned, so each test seeds customers of its own under {@link
 * #KEY_PREFIX} and searches a token only they carry.
 */
@IntegrationTest
class JpaOrdersViewsIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7669_6577L;
    private static final Instant CREATED = Instant.parse("2025-01-01T08:00:00Z");
    private static final Instant RETENTION_OVER = Instant.parse("2027-06-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));

    @Autowired
    private OrdersViews views;

    @Autowired
    private Transactions transactions;

    @Autowired
    private CustomerRepository customers;

    @Test
    void GivenARetiredAndAnAnonymizedCustomer_WhenSearched_ThenOnlyTheRetiredOneIsFound() {
        String token = "QXRETANON";
        CustomerId retired = seed(1, ContactName.of(token + " הדרום"), PhoneNumber.parse("03-111-1111"));
        change(retired, customer -> customer.retire(InUse.NONE, CREATED.plusSeconds(60)));
        CustomerId anonymized = seed(2, ContactName.of(token + " הצפון"), PhoneNumber.parse("03-222-2222"));
        change(anonymized, customer -> customer.anonymize(Optional.empty(), RETENTION_OVER));

        List<CustomerId> found = ids(views.customersMatching(token, 50));

        assertThat(found).contains(retired).doesNotContain(anonymized);
    }

    @Test
    void GivenAPhoneTypedWithDashes_WhenSearched_ThenTheCustomerIsFound() {
        CustomerId customer = seed(3, ContactName.of("QXPHONE מרכז"), PhoneNumber.parse("052-765-4321"));

        // Stored E.164 is +972527654321; the dispatcher types the national form with dashes.
        List<CustomerId> found = ids(views.customersMatching("052-765-4321", 50));

        assertThat(found).contains(customer);
    }

    private CustomerId seed(int n, ContactName name, PhoneNumber phone) {
        CustomerId id = CustomerId.of(new UUID(KEY_PREFIX, n));
        transactions.inTransaction(() -> customers.add(Customer.register(
                id, name, phone, Address.of("רחוב " + n + ", תל אביב"), Optional.empty(), DEFAULTS, CREATED)));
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
