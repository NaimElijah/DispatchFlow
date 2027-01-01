package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.shared.PersonalData;
import java.util.List;

/**
 * One page of the list of every order, as a search finds it (FR-421, FR-259). Each order holds its
 * customer's name and address, which are personal data, so the list prints redacted.
 *
 * @param orders the page's orders, each once, ordered by delivery date, the latest first, then by
 *     the window's start, its end and the order's ID
 * @param hasMore whether more orders follow the page, which the next offset reads
 */
public record OrderList(List<OrderRow> orders, boolean hasMore) implements PersonalData {

    /** Copies the orders. */
    public OrderList {
        orders = List.copyOf(orders);
    }

    /**
     * A form that hides the orders.
     *
     * @return {@code OrderList[redacted]}
     */
    @Override
    public String toString() {
        return "OrderList[redacted]";
    }
}
