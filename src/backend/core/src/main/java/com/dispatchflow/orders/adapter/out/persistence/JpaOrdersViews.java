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
import com.dispatchflow.orders.application.port.out.ImportRejectedRowsView;
import com.dispatchflow.orders.application.port.out.OrderDetail;
import com.dispatchflow.orders.application.port.out.OrderFilter;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrdersError.AmbiguousAddress;
import com.dispatchflow.orders.domain.PreviewRow;
import com.dispatchflow.orders.domain.StoredPreviewRow;
import com.dispatchflow.orders.domain.StoredRejectedRow;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.Version;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Customers &amp; Orders' read adapter (ADR-178). It answers the module's reads from its own
 * tables, without loading aggregates, and rebuilds each stored value through the same code that
 * the aggregate's load uses. These reads are built:
 *
 * <ul>
 *   <li>the customer search (FR-134), the customer list, page by page (FR-56), and the customers
 *       that a customer being saved likely duplicates (FR-212);
 *   <li>the flagged customers (FR-63) and the geocoding backlog (NFR-135);
 *   <li>a date's orders with their customers' locations and flags, for a solve and for the order
 *       list (FR-15, FR-76, FR-320, BR-22);
 *   <li>a page of every order (FR-421);
 *   <li>an open import preview (FR-203, FR-312) and a confirmed import's rejected rows (FR-414).
 * </ul>
 *
 * <p>The other reads are not built yet.
 */
@Component
class JpaOrdersViews implements OrdersViews {

    /** The first date a {@code DeliveryDate} holds, read when the filter has no first date. */
    private static final LocalDate EARLIEST = LocalDate.of(1, 1, 1);

    /** The last date a {@code DeliveryDate} holds, read when the filter has no last date. */
    private static final LocalDate LATEST = LocalDate.of(9999, 12, 31);

    private final CustomerSummaries customers;
    private final OrderCustomerFlagRows orderRows;
    private final ImportBatchRows importBatches;

    /**
     * Creates the adapter.
     *
     * @param customers the Spring Data interface over {@code orders.customer} for the views' reads
     * @param orderRows the Spring Data interface over the orders joined to their customers
     * @param importBatches the Spring Data interface over an import's columns and rows
     */
    JpaOrdersViews(CustomerSummaries customers, OrderCustomerFlagRows orderRows, ImportBatchRows importBatches) {
        this.customers = Objects.requireNonNull(customers, "customers");
        this.orderRows = Objects.requireNonNull(orderRows, "orderRows");
        this.importBatches = Objects.requireNonNull(importBatches, "importBatches");
    }

    @Override
    public List<CustomerSummary> listCustomersMatching(String text, int limit) {
        // A text that renders as nothing (U+3000, say) may pass the contract's \S pattern but trims
        // to empty, which would otherwise ILIKE '%%' and match every customer.
        String trimmed = PlainText.searchTextOf(text);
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

    @Override
    public List<CustomerSummary> listCustomers(int offset, int limit) {
        return customers.listPage(offset, limit).stream()
                .map(StoredCustomerSummary::toSummary)
                .toList();
    }

    /**
     * Escapes {@code LIKE}'s wildcards, so a {@code \}, {@code %} or {@code _} in the search text
     * matches itself in a name or a reference. Unescaped, {@code %} would stand for any run of
     * characters and {@code _} for any one. The queries name {@code \} as their escape character,
     * so the backslash is doubled first.
     */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query reads the date's uncancelled orders joined to their customers, a row for each of
     * a customer's flags, and reads no name, address or reference, which a solve doesn't use, so a
     * damaged one can't fail it. An order's location is its customer's point, geocoded or placed by hand,
     * and empty while missing, so the solve drops it as missing location (BR-14). It lies outside
     * the service area when its customer carries that flag, which a hand-placed location never does
     * (FR-217). The window and service time are the order's own columns, where placing already put
     * the customer's defaults (BR-49, BR-124).
     */
    @Override
    public List<OrderFact> listUncancelledOn(DeliveryDate date) {
        return groupByOrder(orderRows.listUncancelledOn(date), OrderFactFlagRow::id).stream()
                .map(JpaOrdersViews::toOrderFact)
                .toList();
    }

    /** One order's fact from its rows, which share every column but the flag. */
    private static OrderFact toOrderFact(List<OrderFactFlagRow> rows) {
        OrderFactFlagRow first = rows.getFirst();
        return new OrderFact(
                OrderId.of(first.id()),
                first.attempt(),
                locationOf(first.locationKind(), first.point(), first.quality()),
                flagsOf(rows, OrderFactFlagRow::flag).contains(AddressFlag.OUTSIDE_SERVICE_AREA),
                first.window(),
                first.weight(),
                first.volume(),
                Duration.ofSeconds(first.serviceTime().seconds()),
                first.priority(),
                first.leaveAtDoor(),
                first.placedAt(),
                first.lastChangedAt());
    }

    /**
     * Groups a query's rows by order, keeping the query's order: each order's rows are together,
     * one per flag of its customer.
     */
    private static <R> List<List<R>> groupByOrder(List<R> rows, Function<R, UUID> orderOf) {
        Map<UUID, List<R>> byOrder = new LinkedHashMap<>();
        for (R row : rows) {
            byOrder.computeIfAbsent(orderOf.apply(row), id -> new ArrayList<>()).add(row);
        }
        return List.copyOf(byOrder.values());
    }

    /** The customer's point, rebuilt through the code its load rebuilds it with (ADR-178 decision 3). */
    private static Optional<GeoPoint> locationOf(
            String kind, @Nullable GeoPoint point, @Nullable MatchQuality quality) {
        return Location.ofStored(kind, point, quality).point();
    }

    /** The customer's flags, from its rows; a customer with none has one row with a null flag. */
    private static <R> Set<AddressFlag> flagsOf(List<R> rows, Function<R, @Nullable AddressFlag> flagOf) {
        EnumSet<AddressFlag> flags = EnumSet.noneOf(AddressFlag.class);
        for (R row : rows) {
            AddressFlag flag = flagOf.apply(row);
            if (flag != null) {
                flags.add(flag);
            }
        }
        return flags;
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
    public List<StopOrderFact> listStopOrders(List<OrderId> orders) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public List<RecipientContactFact> listRecipientContacts(List<OrderId> orders) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public Optional<CustomerView> findCustomer(CustomerId customer, DeliveryDate today) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>The query matches on the stored E.164 phone and normalized address, and the customer being
     * changed is left out here rather than in SQL: the matches are a handful, and a null UUID bound
     * to a native query has no type Postgres can compare.
     *
     * <p>It scans the table: the phone has no index, so the {@code OR} can't use the address's. That
     * took about 70 ms at 100,000 customers, far under NFR-59's 500 ms, so an index on the phone waits
     * until the check nears that, as the customer search's does (ADR-192).
     */
    @Override
    public List<CustomerSummary> listLikelyDuplicates(
            PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except) {
        return customers.listLikelyDuplicates(phone.e164(), address.text()).stream()
                .map(StoredCustomerSummary::toSummary)
                .filter(summary -> except.filter(summary.customer()::equals).isEmpty())
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query reads a row for each flag of each active customer, so a customer with no flag
     * never appears, and each customer's rows are joined into one, kept in the query's order.
     */
    @Override
    public List<FlaggedCustomer> listFlaggedCustomers() {
        Map<UUID, List<FlaggedCustomerRow>> byCustomer = new LinkedHashMap<>();
        for (FlaggedCustomerRow row : customers.listFlaggedRows()) {
            byCustomer.computeIfAbsent(row.id(), id -> new ArrayList<>()).add(row);
        }
        return byCustomer.values().stream()
                .map(JpaOrdersViews::toFlaggedCustomer)
                .toList();
    }

    /** One customer from its rows, which share every column but the flag. */
    private static FlaggedCustomer toFlaggedCustomer(List<FlaggedCustomerRow> rows) {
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
     * {@inheritDoc}
     *
     * <p>It reads the day's count without the lock {@code GeocodeRequests.countTriesUnderLock}
     * takes, so a screen that asks again and again never holds up the geocoding job's claim.
     */
    @Override
    public GeocodingBacklog getGeocodingBacklog(LocalDate today) {
        return customers.getGeocodingBacklog(today, GeocodeRequests.DAILY_LOOKUPS);
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query reads the date's orders, cancelled ones included, joined to their customers, a
     * row for each of a customer's flags, ordered by the window's start, then its end, then the
     * order's ID. An anonymized customer has no name or address (BR-98), and no location.
     *
     * <p>No index serves it: each index that leads with the date leaves out either the cancelled or
     * the anonymized orders. With about three years of full days, some 230,000 orders, it scans in
     * about 24 ms, far under NFR-59's 500 ms, so an index waits until the list nears that budget,
     * as the customer search's does (ADR-192).
     */
    @Override
    public List<OrderRow> listOrdersOn(DeliveryDate date) {
        return groupByOrder(orderRows.listAllOn(date), OrderCustomerFlagRow::id).stream()
                .map(JpaOrdersViews::toOrderRow)
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Two queries read it: the first the page's order IDs, the second, run only when there are
     * some, those orders joined to their customers, a row for each of a customer's flags, in the
     * same order. A limit on the second would count a customer's flags as orders. A missing date
     * reads as the first or the last one a delivery date holds, so the query binds no null.
     *
     * <p>No index serves it. With about three years of full days, some 230,000 orders, the first page
     * took 140 ms, but a text over every date can pass NFR-59's 500 ms at the 95th percentile, so
     * ADR-237 says to look at this again once the orders reach about 100,000.
     */
    @Override
    public List<OrderRow> listOrders(OrderFilter filter, int offset, int limit) {
        // A text that renders as nothing (U+3000, say) may pass the contract's \S pattern but trims
        // to empty, which would otherwise match every order.
        String text = filter.text().map(PlainText::searchTextOf).orElse("");
        if (filter.text().isPresent() && text.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = orderRows.listPageOfIds(
                escapeLike(text),
                NormalizedAddress.searchTextOf(text),
                PhoneNumber.searchDigitsOf(text),
                filter.from().map(DeliveryDate::value).orElse(EARLIEST),
                filter.to().map(DeliveryDate::value).orElse(LATEST),
                filter.onlyAddressToCheck(),
                offset,
                limit);
        if (ids.isEmpty()) {
            return List.of();
        }
        return groupByOrder(orderRows.listWithIds(ids), OrderCustomerFlagRow::id).stream()
                .map(JpaOrdersViews::toOrderRow)
                .toList();
    }

    /** One order's row from its rows, which share every column but the flag. */
    private static OrderRow toOrderRow(List<OrderCustomerFlagRow> rows) {
        OrderCustomerFlagRow first = rows.getFirst();
        return new OrderRow(
                OrderId.of(first.id()),
                first.customer(),
                Optional.ofNullable(first.customerName()),
                Optional.ofNullable(first.address()),
                first.window(),
                first.weight(),
                first.volume(),
                first.priority(),
                first.leaveAtDoor(),
                Optional.ofNullable(first.reference()),
                first.attempt(),
                first.cancelled(),
                locationOf(first.locationKind(), first.point(), first.quality()),
                flagsOf(rows, OrderCustomerFlagRow::flag));
    }

    /**
     * To Be Implemented.
     *
     * @throws UnsupportedOperationException always, until its ticket builds it
     */
    @Override
    public Optional<OrderDetail> findOrder(OrderId order) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>Up to three queries read it: the import's own columns; for an open preview, its rows as
     * their stored form; and, when an {@code AmbiguousAddress} error names any, those customers. So
     * the preview is read without loading the batch, which may hold 1,000 rows (NFR-287). Each
     * row's errors decode through the converter its batch decodes them with (ADR-127 decision 7).
     */
    @Override
    public Optional<ImportPreviewView> findImportPreview(ImportBatchId batch) {
        return importBatches
                .findBatchWithoutRows(batch.value())
                .filter(head -> head.state() instanceof ImportBatch.State.Previewed)
                .map(head -> {
                    List<PreviewRow> rows = importBatches.listPreviewRows(batch.value()).stream()
                            .map(StoredPreviewRow::toPreviewRow)
                            .toList();
                    int rejected = (int)
                            rows.stream().filter(row -> !row.errors().isEmpty()).count();
                    return new ImportPreviewView(
                            batch,
                            head.encoding(),
                            head.previewedAt().plus(ImportBatch.PREVIEW_LIFETIME),
                            rejected,
                            rows,
                            Version.of(head.version()),
                            listMatchedCustomers(rows));
                });
    }

    /**
     * The customers that the rows' {@code AmbiguousAddress} errors name, but for anonymized ones,
     * read in one query, or in none when the errors name no customer.
     */
    private List<CustomerSummary> listMatchedCustomers(List<PreviewRow> rows) {
        Set<UUID> named = rows.stream()
                .flatMap(row -> row.errors().stream())
                .filter(AmbiguousAddress.class::isInstance)
                .flatMap(error -> ((AmbiguousAddress) error).customers().stream())
                .map(CustomerId::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (named.isEmpty()) {
            return List.of();
        }
        return customers.listNotAnonymized(named).stream()
                .map(StoredCustomerSummary::toSummary)
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>One query reads the import's own columns. Only for a confirmed import does a second read
     * its rejected rows, as their stored form, which holds each row's number and reasons and
     * nothing else (FR-417).
     */
    @Override
    public Optional<ImportRejectedRowsView> findRejectedRows(ImportBatchId batch) {
        return importBatches
                .findBatchWithoutRows(batch.value())
                .map(ImportBatchHead::state)
                .filter(ImportBatch.State.Confirmed.class::isInstance)
                .map(ImportBatch.State.Confirmed.class::cast)
                .map(confirmed -> new ImportRejectedRowsView(
                        batch,
                        confirmed.at(),
                        importBatches.listRejectedRows(batch.value()).stream()
                                .map(StoredRejectedRow::toRejectedRow)
                                .toList()));
    }
}
