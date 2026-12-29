package com.dispatchflow.orders.application.service.order;

import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.Version;
import java.util.Objects;

/**
 * A newly placed order, with the version its first entity tag carries (BR-76, ADR-057, ADR-157): a
 * new order is stored at version 0, which the 201's {@code ETag} sends and its next change returns
 * as {@code If-Match}. {@link PlaceOrder} and {@link PlaceOrderChange} both answer it.
 *
 * @param order the new order's ID
 * @param version the version it was stored at
 */
public record PlacedOrder(OrderId order, Version version) {

    /** Checks both parts are present. */
    public PlacedOrder {
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(version, "version");
    }
}
