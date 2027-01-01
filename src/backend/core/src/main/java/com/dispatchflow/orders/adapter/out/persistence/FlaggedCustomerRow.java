package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PersonalData;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One flag of one active customer, as {@link CustomerSummaries#listFlaggedRows} reads it without
 * loading the customer: a customer with three flags is three rows. Its name, address and point are
 * personal data, so it prints redacted.
 *
 * @param id the customer's UUID
 * @param name its name
 * @param address its address as typed
 * @param locationKind its location's stored kind, which {@code Location.ofStored} reads
 * @param point its stored point, or null when its location is missing
 * @param quality its stored match quality, or null unless its location is geocoded
 * @param version its stored version
 * @param flag one of its flags
 */
record FlaggedCustomerRow(
        UUID id,
        ContactName name,
        Address address,
        String locationKind,
        @Nullable GeoPoint point,
        @Nullable MatchQuality quality,
        Long version,
        AddressFlag flag)
        implements PersonalData {

    /**
     * A form that hides the customer's data.
     *
     * @return {@code FlaggedCustomerRow[redacted]}
     */
    @Override
    public String toString() {
        return "FlaggedCustomerRow[redacted]";
    }
}
