package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.PersonalData;
import java.util.List;

/**
 * What a confirmed import creates, which the use case saves with the batch in one transaction (DL
 * §4.3, §6.1): the new customers, and the order of every row that imports; and what it left out,
 * each rejected row's number and reasons (FR-204, ADR-172).
 *
 * @param customers the customers the import created, in the order of their first row that imports
 * @param orders one order per row that imports, in row order
 * @param rejected each rejected row's number and reasons, in row order; the batch keeps the same
 *     list (FR-414)
 */
public record ImportResult(List<Customer> customers, List<Order> orders, List<RejectedRow> rejected)
        implements PersonalData {

    /** Copies the lists. */
    public ImportResult {
        customers = List.copyOf(customers);
        orders = List.copyOf(orders);
        rejected = List.copyOf(rejected);
    }

    /**
     * A form that hides the result, because it holds personal data.
     *
     * @return {@code ImportResult[redacted]}
     */
    @Override
    public String toString() {
        return "ImportResult[redacted]";
    }
}
