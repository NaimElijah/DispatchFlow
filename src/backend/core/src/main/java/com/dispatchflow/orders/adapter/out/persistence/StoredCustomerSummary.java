package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The columns read for one customer by a customer search, a customer list, a likely-duplicate
 * check or an import preview's matches, before they are rebuilt into a {@link
 * CustomerSummary} (ADR-178 decision 2): the ID, the name, phone and address as stored text, the
 * state's kind, the time it began and the time the customer was created. The read adapter's native
 * query builds one per matching row, and {@link #toSummary()} rebuilds the domain values through
 * their {@code ofStored} factories, so a damaged row is a {@code StoredStateInvalid} incident, never
 * a user-facing refusal. It holds the name, phone and address, which are personal, so it prints
 * redacted.
 *
 * @param id the customer's ID
 * @param name its name as stored, null only in a damaged row, since no query that builds this
 *     reads an anonymized customer
 * @param phone its contact phone as stored, in E.164 form, null only in a damaged row
 * @param address its address as stored, null only in a damaged row
 * @param state the stored {@code state} column, {@code ACTIVE} or {@code RETIRED}, since no query
 *     that builds this reads an anonymized customer
 * @param stateSince the stored {@code state_since}: null for an active customer, the time it retired
 *     for a retired one
 * @param createdAt the stored {@code created_at}, which the state's time is checked against
 */
record StoredCustomerSummary(
        UUID id,
        @Nullable String name,
        @Nullable String phone,
        @Nullable String address,
        String state,
        @Nullable Instant stateSince,
        Instant createdAt)
        implements PersonalData {

    /**
     * The summary these columns store, with every value rebuilt through the rule that first made it.
     * The queries that build this read only active and retired customers, which hold a name, phone
     * and address, so a null in one is a damaged row, reported as an incident rather than a 500
     * from a null check.
     *
     * @return the customer summary
     * @throws StoredStateInvalid when a stored value no longer meets its rule, the state's kind and
     *     time don't fit, or a name, phone or address is missing
     */
    CustomerSummary toSummary() {
        if (name == null || phone == null || address == null) {
            throw new StoredStateInvalid(Customer.class, "a customer lacks its name, phone or address");
        }
        return new CustomerSummary(
                CustomerId.of(id),
                ContactName.ofStored(name),
                PhoneNumber.ofStored(phone),
                Address.ofStored(address),
                Customer.State.ofStored(state, stateSince, createdAt));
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
