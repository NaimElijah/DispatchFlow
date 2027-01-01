package com.dispatchflow.orders.application.service.order;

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
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A fake {@link OrdersViews} that answers a date's two reads, {@link #listUncancelledOn} and {@link
 * #listOrdersOn}, with the facts and rows it was given, for one date only, and records each date it
 * was asked. Its {@link #listOrders} answers a page of the same rows, whatever the filter, and
 * records each filter. Every other read throws, since the tests that use it never make one.
 *
 * @param date the one date it holds orders for; any other date has none
 * @param facts what {@link #listUncancelledOn} answers for the date
 * @param rows what {@link #listOrdersOn} answers for the date, and what {@link #listOrders} pages
 *     through
 * @param asked every date it was asked, in order
 * @param searched every filter {@link #listOrders} was asked with, in order
 */
record FixedOrdersViews(
        DeliveryDate date,
        List<OrderFact> facts,
        List<OrderRow> rows,
        List<DeliveryDate> asked,
        List<OrderFilter> searched)
        implements OrdersViews {

    private static final String NOT_READ = "Not read by these tests";

    /**
     * A fake holding a date's orders, which has not been asked yet.
     *
     * @param date the date
     * @param facts what {@link #listUncancelledOn} answers for it
     * @param rows what {@link #listOrdersOn} answers for it
     */
    FixedOrdersViews(DeliveryDate date, List<OrderFact> facts, List<OrderRow> rows) {
        this(date, facts, rows, new ArrayList<>(), new ArrayList<>());
    }

    @Override
    public List<OrderFact> listUncancelledOn(DeliveryDate asked) {
        this.asked.add(asked);
        return asked.equals(date) ? facts : List.of();
    }

    @Override
    public List<OrderRow> listOrdersOn(DeliveryDate asked) {
        this.asked.add(asked);
        return asked.equals(date) ? rows : List.of();
    }

    @Override
    public List<OrderRow> listOrders(OrderFilter filter, int offset, int limit) {
        searched.add(filter);
        return rows.stream().skip(offset).limit(limit).toList();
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
    public List<FlaggedCustomer> listFlaggedCustomers() {
        throw new UnsupportedOperationException(NOT_READ);
    }

    @Override
    public GeocodingBacklog getGeocodingBacklog(LocalDate today) {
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
