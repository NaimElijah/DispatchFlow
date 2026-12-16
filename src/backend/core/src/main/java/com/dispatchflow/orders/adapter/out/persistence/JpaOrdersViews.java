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
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Customers &amp; Orders' read adapter (DL §3.6, ADR-126, ADR-178): each view reads the module's own
 * tables without loading an aggregate, and rebuilds a stored value through the code its aggregate
 * rebuilds it with on load. So far it reads the flagged customers (#219). The other views are built
 * by the tickets that name them, #196's {@code customersMatching} among them, in this class.
 */
@Component
class JpaOrdersViews implements OrdersViews {

    private final Customers customers;

    /**
     * Creates the adapter.
     *
     * @param customers the Spring Data interface over {@code orders.customer}
     */
    JpaOrdersViews(Customers customers) {
        this.customers = Objects.requireNonNull(customers, "customers");
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query reads a row for each flag of each active customer, so a customer with no flag
     * never appears, and each customer's rows are joined into one, kept in the query's order.
     */
    @Override
    public List<FlaggedCustomer> flaggedCustomers() {
        Map<UUID, List<FlaggedCustomerRow>> byCustomer = new LinkedHashMap<>();
        for (FlaggedCustomerRow row : customers.flaggedRows()) {
            byCustomer.computeIfAbsent(row.id(), id -> new ArrayList<>()).add(row);
        }
        return byCustomer.values().stream().map(JpaOrdersViews::flaggedCustomer).toList();
    }

    /** One customer from its rows, which share every column but the flag. */
    private static FlaggedCustomer flaggedCustomer(List<FlaggedCustomerRow> rows) {
        FlaggedCustomerRow first = rows.getFirst();
        EnumSet<AddressFlag> flags = EnumSet.noneOf(AddressFlag.class);
        rows.forEach(row -> flags.add(row.flag()));
        return new FlaggedCustomer(
                CustomerId.of(first.id()),
                first.name(),
                first.address(),
                Location.ofStored(first.locationKind(), first.point(), first.quality()),
                flags,
                Version.of(first.version()));
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<OrderFact> uncancelledOn(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public OrderChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<StopOrderFact> stopOrders(List<OrderId> orders) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<RecipientContactFact> recipientContacts(List<OrderId> orders) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until #196 builds it
     */
    @Override
    public List<CustomerSummary> customersMatching(String text, int limit) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public Optional<CustomerView> customer(CustomerId customer, DeliveryDate today) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<CustomerSummary> likelyDuplicatesOf(
            PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until #396 builds it, once #208 creates the geocoding outbox
     */
    @Override
    public GeocodingBacklog geocodingBacklog(LocalDate today) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<OrderRow> ordersOn(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public Optional<OrderDetail> order(OrderId order) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public Optional<ImportPreviewView> importPreview(ImportBatchId batch) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
