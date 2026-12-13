package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.StandInOnly;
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
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link OrdersViews} until #196's read adapter answers from Customers &amp; Orders'
 * tables and replaces it (ADR-140 decision 10, ADR-178, ADR-187 decision 8). It is wired only because
 * {@code OrdersForDateService}, which a daily solve's request asks, takes it; that service's bodies
 * still throw until #211 builds them, and every read here throws too.
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real adapter fails at startup.
 */
@Component
@StandInOnly
final class OrdersViewsStandIn implements OrdersViews {

    /** Why every read throws, naming the ticket that builds the views. */
    static final String NOT_BUILT = "Customers & Orders' views are not built until #196";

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
    public List<CustomerSummary> customersMatching(String text, int limit) {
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
