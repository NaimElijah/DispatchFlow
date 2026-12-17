package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.Version;
import java.util.Objects;

/**
 * A newly registered customer, with the version its first entity tag carries (BR-76, ADR-057,
 * ADR-157): a new customer is stored at version 0, which the 201's {@code ETag} sends and its next
 * change returns as {@code If-Match}. {@link RegisterCustomer} and {@link RegisterCustomerChange}
 * both answer it.
 *
 * @param customer the new customer's ID
 * @param version the version it was stored at
 */
public record RegisteredCustomer(CustomerId customer, Version version) {

    /** Checks both parts are present. */
    public RegisteredCustomer {
        Objects.requireNonNull(customer, "customer");
        Objects.requireNonNull(version, "version");
    }
}
