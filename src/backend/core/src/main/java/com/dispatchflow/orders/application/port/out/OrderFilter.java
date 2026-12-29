package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;
import java.util.Optional;

/**
 * What narrows the list of every order (FR-421, FR-259). Each part left empty narrows nothing, and
 * the parts combine: an order is listed only when it matches every one given. The text may be a
 * customer's name, phone or address, so the filter prints redacted.
 *
 * @param text what the dispatcher typed, matched against the customer's name, its phone in any form
 *     it is typed, and its normalized address (FR-398), or against a part of the order's reference,
 *     in any letter case; empty to match every order. A text of only spaces matches none
 * @param from the first delivery date listed, included; empty for no first date
 * @param to the last delivery date listed, included; empty for no last date. A {@code to} before
 *     the {@code from} matches no order
 * @param onlyAddressToCheck whether to list only the orders whose customer is active and carries an
 *     address flag other than {@code CREATED_BY_IMPORT}, the customers the flagged addresses screen
 *     lists (FR-63)
 */
public record OrderFilter(
        Optional<String> text, Optional<DeliveryDate> from, Optional<DeliveryDate> to, boolean onlyAddressToCheck)
        implements PersonalData {

    /** A filter that narrows nothing, so every order is listed. */
    public static final OrderFilter NONE = new OrderFilter(Optional.empty(), Optional.empty(), Optional.empty(), false);

    /** Checks every part is present, possibly empty. */
    public OrderFilter {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
    }

    /**
     * A form that hides the text.
     *
     * @return {@code OrderFilter[redacted]}
     */
    @Override
    public String toString() {
        return "OrderFilter[redacted]";
    }
}
