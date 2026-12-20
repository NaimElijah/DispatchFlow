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
 * tables, without loading aggregates. So far it finds customers for the search (FR-134); the rest
 * is still to build, so every other read throws {@code To Be Implemented.} as its signature does.
 * #219 adds {@code flaggedCustomers} here, and {@code OrdersForDateService} and #213 build theirs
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
        // A text of only non-ASCII whitespace (U+3000, say) passes the contract's \S pattern but
        // strips to empty, which would otherwise ILIKE '%%' and match every customer.
        String trimmed = text.strip();
        if (trimmed.isEmpty()) {
            return List.of();
        }
        return customers
                .search(
                        escapeLike(trimmed),
                        NormalizedAddress.searchTextOf(trimmed),
                        PhoneNumber.searchDigitsOf(trimmed),
                        limit)
                .stream()
                .map(StoredCustomerSummary::toSummary)
                .toList();
    }

    /**
     * Escapes {@code LIKE}'s wildcards so a {@code \}, {@code %} or {@code _} in the search text
     * matches itself in the name, rather than standing for any run of characters or any one
     * character. The query names {@code \} as its escape, so the backslash is doubled first.
     */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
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
