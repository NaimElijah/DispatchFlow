package com.dispatchflow.orders.application.service.order;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.port.out.DateOrdersView;
import com.dispatchflow.orders.application.port.out.OrderFilter;
import com.dispatchflow.orders.application.port.out.OrderLine;
import com.dispatchflow.orders.application.port.out.OrderList;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.port.out.OrderView;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.application.spi.OrderPlacement;
import com.dispatchflow.orders.application.spi.OrderPlacementFact;
import com.dispatchflow.orders.application.spi.OrderStopProgress;
import com.dispatchflow.orders.application.spi.PlacementFact;
import com.dispatchflow.orders.application.spi.StopProgress;
import com.dispatchflow.orders.application.spi.StopProgressFact;
import com.dispatchflow.orders.domain.OrderStatus;
import com.dispatchflow.orders.domain.Placement;
import com.dispatchflow.orders.domain.StopState;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.application.NotFound;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The order screens' reads (FR-76, FR-421, BR-33): a date's orders and one order, each with its
 * status, and pages of the list of every order, which a search narrows and which carry no status.
 * The status is derived, never stored (DL §9.6): for a date, the queries read the orders,
 * Planning's {@link OrderPlacement} and Live Operations' {@link StopProgress} once each,
 * translate the answers, and call {@code OrderStatus.derive} per order, so 200 orders cost three
 * reads; for one order, they ask {@link OrderPlacement#getPlacement} with its date and current
 * attempt. Every read is the dispatcher's, authorized by role from its operation (ADR-068); no
 * driver scope applies.
 *
 * <p>The ETA FR-76 asks for is Live Operations' projection, which Customers &amp; Orders can't read
 * (DL §2.1), so once Live Operations' projections are built, the screen takes it from there.
 *
 * <p>{@link #get} is To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrderQueries {

    /** The most orders one page of the list holds, as the contract caps it. */
    public static final int MAX_LIST_PAGE = 50;

    private final OrdersViews views;
    private final OrderPlacement orderPlacement;
    private final StopProgress stopProgress;

    /**
     * Creates the queries.
     *
     * @param views Customers &amp; Orders' read port
     * @param orderPlacement where the plans hold the orders, as Planning answers
     * @param stopProgress what happened at the orders' stops, as Live Operations answers
     */
    public OrderQueries(OrdersViews views, OrderPlacement orderPlacement, StopProgress stopProgress) {
        this.views = views;
        this.orderPlacement = orderPlacement;
        this.stopProgress = stopProgress;
    }

    /**
     * Every order of a date with its status (FR-76, BR-33). Live Operations' {@link StopProgress}
     * answers no report for every stop at first, and in full once driving and reporting are built
     * (ADR-121), so until then no order is delivered or failed. Planning's {@link OrderPlacement}
     * likewise answers no placement until its read is built, so until then every order not
     * cancelled is unplanned.
     *
     * <p>It takes the date as the request gave it, because only the domain can refuse its year
     * (ADR-160 decision 8); a refused read leaves no audit record (ADR-120 decision 1).
     *
     * @param actor the dispatcher
     * @param date the date, as the request gave it
     * @return the date's orders, cancelled ones included, ordered by window; empty for a date with
     *     none
     * @throws com.dispatchflow.shared.RuleViolation with the kernel's {@code DateOutOfRange} for a
     *     year outside 1 to 9999
     */
    public DateOrdersView listForDate(Actor actor, LocalDate date) {
        DeliveryDate deliveryDate = DeliveryDate.of(date);
        List<OrderRow> rows = views.listOrdersOn(deliveryDate);
        Map<OrderId, PlacementFact> placements = orderPlacement.listPlacementsOn(deliveryDate).stream()
                .collect(Collectors.toMap(OrderPlacementFact::order, OrderPlacementFact::placement));
        Map<OrderId, StopProgressFact> progress = stopProgress.listStatesOn(deliveryDate).stream()
                .collect(Collectors.toMap(OrderStopProgress::order, OrderStopProgress::progress));
        List<OrderLine> lines = rows.stream()
                .map(row -> new OrderLine(
                        row,
                        OrderStatus.derive(
                                row.attempt(),
                                row.isCancelled(),
                                toPlacement(placements.getOrDefault(row.order(), new PlacementFact.NotPlaced())),
                                toStopState(progress.getOrDefault(row.order(), new StopProgressFact.NoFact())))))
                .toList();
        return new DateOrdersView(deliveryDate, lines);
    }

    /**
     * One page of every order, of every delivery date, narrowed by a search (FR-421, FR-259). It
     * derives no status: a page of orders spans many dates, and the reads a status is derived from
     * are not built (ADR-214), so the list leaves it out.
     *
     * <p>It takes the dates as the request gave them, because only the domain can refuse their year
     * (ADR-160 decision 8), and builds both before it reads anything; a refused read leaves no audit
     * record (ADR-120 decision 1).
     *
     * @param actor the dispatcher
     * @param search what narrows the list, as the request gave it
     * @param offset how many orders, in the list's order, come before the page, 0 or more; the web
     *     adapter refuses a negative one, or one past the contract's cap, at the boundary
     * @param limit the most orders on the page, from 1 to {@value #MAX_LIST_PAGE}; the web adapter
     *     refuses any other value at the boundary
     * @return the page's orders, cancelled ones and those of a retired or an anonymized customer
     *     included, ordered by delivery date, the latest first, then by window and ID, with {@code
     *     hasMore} set when more follow: the use case asks {@code OrdersViews.listOrders} for one
     *     more than {@code limit}, and an extra one found sets it
     * @throws com.dispatchflow.shared.RuleViolation with the kernel's {@code DateOutOfRange} for a
     *     first or a last date whose year is outside 1 to 9999
     */
    public OrderList search(Actor actor, Search search, int offset, int limit) {
        OrderFilter filter = new OrderFilter(
                search.text(),
                search.fromDate().map(DeliveryDate::of),
                search.toDate().map(DeliveryDate::of),
                search.onlyAddressToCheck());
        List<OrderRow> page = views.listOrders(filter, offset, limit + 1);
        boolean more = page.size() > limit;
        return new OrderList(more ? page.subList(0, limit) : page, more);
    }

    /**
     * What a dispatcher narrows the list of every order by, as the request gave it (FR-421). The
     * text may be a customer's name, phone or address, so it prints redacted.
     *
     * @param text what the dispatcher typed, or empty for no text
     * @param fromDate the first delivery date listed, included, or empty for none
     * @param toDate the last delivery date listed, included, or empty for none
     * @param onlyAddressToCheck whether to list only the orders whose customer's address needs
     *     checking: the customer is active and has a flag other than {@code CREATED_BY_IMPORT}
     */
    public record Search(
            Optional<String> text, Optional<LocalDate> fromDate, Optional<LocalDate> toDate, boolean onlyAddressToCheck)
            implements PersonalData {

        /** Checks every part is present, possibly empty. */
        public Search {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(fromDate, "fromDate");
            Objects.requireNonNull(toDate, "toDate");
        }

        /**
         * A form that hides the text.
         *
         * @return {@code Search[redacted]}
         */
        @Override
        public String toString() {
            return "Search[redacted]";
        }
    }

    /**
     * Planning's answer in Customers &amp; Orders' words (DL §2.3 rule 1): a published plan and an
     * unpublished one are both in force; an abandoned or a cancelled one is not (BR-131, FR-337).
     */
    private static Placement toPlacement(PlacementFact fact) {
        return switch (fact) {
            case PlacementFact.NotPlaced notPlaced -> new Placement.NotPlaced();
            case PlacementFact.Planned planned ->
                new Placement.Planned(planned.attempt(), toPlanStatus(planned.planStatus()));
            case PlacementFact.Dropped dropped ->
                new Placement.Dropped(dropped.attempt(), toPlanStatus(dropped.planStatus()));
        };
    }

    private static Placement.PlanStatus toPlanStatus(PlacementFact.PlanStatus status) {
        return switch (status) {
            case UNPUBLISHED, PUBLISHED -> Placement.PlanStatus.IN_FORCE;
            case ABANDONED -> Placement.PlanStatus.ABANDONED;
            case CANCELLED -> Placement.PlanStatus.CANCELLED;
        };
    }

    /** Live Operations' answer in Customers &amp; Orders' words (DL §2.3 rule 1). */
    private static StopState toStopState(StopProgressFact fact) {
        return switch (fact) {
            case StopProgressFact.NoFact noFact -> new StopState.NoFact();
            case StopProgressFact.Arrived arrived -> new StopState.Arrived(arrived.attempt());
            case StopProgressFact.Delivered delivered -> new StopState.Delivered(delivered.attempt());
            case StopProgressFact.Failed failed -> new StopState.Failed(failed.attempt());
        };
    }

    /**
     * One order with its status (FR-57, BR-33).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param order the order
     * @return the order
     * @throws NotFound when no order has the ID
     */
    public OrderView get(Actor actor, OrderId order) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
