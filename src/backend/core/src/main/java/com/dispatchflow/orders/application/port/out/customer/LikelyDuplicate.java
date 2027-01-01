package com.dispatchflow.orders.application.port.out.customer;

import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * One active customer that a customer being saved likely duplicates, and which of the two it shares:
 * the phone, the normalized address or both (FR-212, FR-398). The dispatcher is warned with it, and
 * the warning never refuses the save. It holds the customer's name, phone and address, which are
 * personal, so it prints redacted.
 *
 * @param customer the customer it likely duplicates
 * @param hasSamePhone whether it has the same phone
 * @param hasSameAddress whether it has the same normalized address
 */
public record LikelyDuplicate(CustomerSummary customer, boolean hasSamePhone, boolean hasSameAddress)
        implements PersonalData {

    /**
     * Checks the customer is present and that it shares at least one of the two.
     *
     * @throws IllegalArgumentException when it shares neither, so it is no duplicate
     */
    public LikelyDuplicate {
        Objects.requireNonNull(customer, "customer");
        if (!hasSamePhone && !hasSameAddress) {
            throw new IllegalArgumentException("a likely duplicate shares the phone or the address");
        }
    }

    /**
     * A form that hides the customer.
     *
     * @return {@code LikelyDuplicate[redacted]}
     */
    @Override
    public String toString() {
        return "LikelyDuplicate[redacted]";
    }
}
