package com.dispatchflow.orders.adapter.out.persistence;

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
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Customers &amp; Orders' read adapter (ADR-178): it answers the module's screens from its own
 * tables, without loading aggregates. So far it finds customers for the search and duplicate
 * warning (FR-134); the rest is still to build, so every other read throws {@code To Be
 * Implemented.} as its signature does, and {@code OrdersForDateService} and #213 build theirs
 * without touching this class.
 */
@Component
class JpaOrdersViews implements OrdersViews {

    private static final String NOT_BUILT = "To Be Implemented.";

    private final CustomerSummaries customers;

    JpaOrdersViews(CustomerSummaries customers) {
        this.customers = Objects.requireNonNull(customers, "customers");
    }

    @Override
    public List<CustomerSummary> customersMatching(String text, int limit) {
        return customers.search(text, NormalizedAddress.ofSearchText(text), digitsOf(text), limit).stream()
                .map(StoredCustomerSummary::toSummary)
                .toList();
    }

    /**
     * The text's digits for the phone match, empty when it holds none. A leading zero is dropped, so
     * a number typed in the Israeli national form ({@code 052-…}) matches the stored E.164 form,
     * which drops that zero and prepends the country code ({@code +97252…}); a number typed with the
     * country code already matches as its digits.
     */
    private static String digitsOf(String text) {
        String digits = text.replaceAll("[^0-9]", "");
        return digits.startsWith("0") ? digits.substring(1) : digits;
    }

    @Override
    public List<OrderFact> uncancelledOn(DeliveryDate date) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public OrderChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public List<StopOrderFact> stopOrders(List<OrderId> orders) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public List<RecipientContactFact> recipientContacts(List<OrderId> orders) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public Optional<CustomerView> customer(CustomerId customer, DeliveryDate today) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public List<CustomerSummary> likelyDuplicatesOf(
            PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public List<FlaggedCustomer> flaggedCustomers() {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public GeocodingBacklog geocodingBacklog(LocalDate today) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public List<OrderRow> ordersOn(DeliveryDate date) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public Optional<OrderDetail> order(OrderId order) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }

    @Override
    public Optional<ImportPreviewView> importPreview(ImportBatchId batch) {
        throw new UnsupportedOperationException(NOT_BUILT);
    }
}
