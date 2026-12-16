package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The columns a customer search reads for one customer, before they are rebuilt into a {@link
 * CustomerSummary} (ADR-178 decision 2): the ID, the name, phone and address as stored text, and
 * the state's kind and the time it began. The read adapter's native query builds one per matching
 * row, and {@link #toSummary()} rebuilds the domain values through their {@code ofStored} factories,
 * so a damaged row is a {@code StoredStateInvalid} incident, never a user-facing refusal. It holds
 * the name, phone and address, which are personal, so it prints redacted.
 *
 * @param id the customer's ID
 * @param name its name as stored
 * @param phone its contact phone as stored, in E.164 form
 * @param address its address as stored
 * @param state the stored {@code state} column, {@code ACTIVE} or {@code RETIRED} (a search never
 *     reads an anonymized customer)
 * @param stateSince the stored {@code state_since}: null for an active customer, the time it retired
 *     for a retired one
 */
public record StoredCustomerSummary(
        UUID id,
        String name,
        String phone,
        String address,
        String state,
        @Nullable Instant stateSince) implements PersonalData {

    /**
     * The summary these columns store, with every value rebuilt through the rule that first made it.
     *
     * @return the customer summary
     * @throws com.dispatchflow.shared.StoredStateInvalid when a stored value no longer meets its
     *     rule, or the state's kind and time don't fit
     */
    public CustomerSummary toSummary() {
        return new CustomerSummary(
                CustomerId.of(id),
                ContactName.ofStored(name),
                PhoneNumber.ofStored(phone),
                Address.ofStored(address),
                Customer.State.ofStored(state, stateSince));
    }

    /**
     * A form that hides the customer's name, phone and address.
     *
     * @return {@code StoredCustomerSummary[redacted]}
     */
    @Override
    public String toString() {
        return "StoredCustomerSummary[redacted]";
    }
}
