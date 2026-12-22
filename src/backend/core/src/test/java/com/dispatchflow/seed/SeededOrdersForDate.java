package com.dispatchflow.seed;

import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.shared.DeliveryDate;
import java.time.Instant;
import java.util.List;

/**
 * A test-only stand-in for {@link OrdersForDate} that answers a date's orders from a {@link SeedDay}
 * (#113). It gives Planning the orders to solve before Customers &amp; Orders stores the real reads:
 * {@code OrdersForDateService}, the production bean, still throws, so {@link SeedConfiguration} marks
 * this one primary and it wins in every {@code *IT} and under {@code just core-run}. #211 replaces it
 * and deletes this file.
 *
 * <p>It serves only {@link #uncancelledOn}, what the background solve of ARD §5.2 reads. {@link
 * #changesSince} throws, naming the stand-in, because the seed holds no change log.
 */
class SeededOrdersForDate implements OrdersForDate {

    private final SeedDay day;

    /**
     * Creates the stand-in.
     *
     * @param day the seeded day it answers from
     */
    SeededOrdersForDate(SeedDay day) {
        this.day = day;
    }

    @Override
    public List<OrderFact> uncancelledOn(DeliveryDate date) {
        return day.ordersOn(date);
    }

    @Override
    public OrderChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("The seed stand-in serves only uncancelledOn(date).");
    }
}
