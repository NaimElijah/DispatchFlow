package com.dispatchflow.orders.application.api;

import com.dispatchflow.shared.DeliveryDate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link OrdersForDate} that answers lists of orders in turn, one per call, and then the last one
 * again, so a test can change the date's orders between two reads. It answers any date.
 */
public final class FixedOrdersForDate implements OrdersForDate {

    private final List<List<OrderFact>> answers;
    private int calls;

    /**
     * Creates the orders.
     *
     * @param first the first call's orders
     * @param later each later call's orders, in turn; the last one answers every call after it
     */
    @SafeVarargs
    public FixedOrdersForDate(List<OrderFact> first, List<OrderFact>... later) {
        this.answers = new ArrayList<>();
        answers.add(List.copyOf(first));
        for (List<OrderFact> answer : later) {
            answers.add(List.copyOf(answer));
        }
    }

    /**
     * How many times the orders were read.
     *
     * @return the number of calls of {@link #listUncancelledOn}
     */
    public int readCount() {
        return calls;
    }

    @Override
    public List<OrderFact> listUncancelledOn(DeliveryDate date) {
        List<OrderFact> answer = answers.get(Math.min(calls, answers.size() - 1));
        calls++;
        return answer;
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public OrderChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("no test reads the orders' changes yet");
    }
}
