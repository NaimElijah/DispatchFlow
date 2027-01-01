package com.dispatchflow.orders.application.service.order;

import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.shared.DeliveryDate;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customers &amp; Orders' implementation of {@link OrdersForDate}: it reads a date's orders from
 * its own read port, so Planning and Live Operations never read its schema (DL §2.3 rules 1 and 3,
 * BR-22).
 *
 * <p>{@link OrderFact#placedAt} is the time the order joined its date, which {@code place}, {@code
 * reschedule} and a put-back to another date set (BR-71), stored in its {@code placed_at} column.
 *
 * <p>Planning's daily solve calls {@link #listUncancelledOn} twice, each time inside its caller's
 * transaction, which it joins (ADR-178 decision 5, ADR-179): once to size the travel-time matrix,
 * and once to read the day's facts. {@link #changesSince} serves re-optimization, which is not in
 * the Alpha: To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrdersForDateService implements OrdersForDate {

    private final OrdersViews views;

    /**
     * Creates the service.
     *
     * @param views Customers &amp; Orders' read port
     */
    public OrdersForDateService(OrdersViews views) {
        this.views = views;
    }

    @Override
    public List<OrderFact> listUncancelledOn(DeliveryDate date) {
        return views.listUncancelledOn(date);
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public OrderChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
