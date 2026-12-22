package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One flag of one order of a date, joined to its customer, as {@link DateOrderRows} reads it
 * without loading an order or a customer (ADR-126, ADR-178, DL §3.6). An order whose customer has
 * no flag is one row with a null flag; one whose customer has three flags is three rows, which
 * share every column but the flag. Its customer's name, address and point, and the reference, are
 * personal data, so it prints redacted.
 *
 * @param id the order's UUID
 * @param customer its customer
 * @param attempt its current attempt
 * @param cancelled whether it is cancelled
 * @param window its time window on its date
 * @param weight its weight demand
 * @param volume its volume demand
 * @param serviceTime its service time
 * @param priority its priority
 * @param leaveAtDoor whether it may be left at the door
 * @param reference its outside reference, or null
 * @param placedAt when it joined its date
 * @param lastChangedAt when it last changed
 * @param customerName its customer's name, or null once the customer is anonymized
 * @param address its customer's address as typed, or null once the customer is anonymized
 * @param locationKind its customer's location's stored kind, which {@code Location.ofStored} reads
 * @param point its customer's stored point, or null when the location is missing
 * @param quality its customer's stored match quality, or null unless the location is geocoded
 * @param flag one of its customer's flags, or null when the customer has none
 */
record DateOrderRow(
        UUID id,
        CustomerId customer,
        Attempt attempt,
        boolean cancelled,
        TimeWindow window,
        Weight weight,
        Volume volume,
        ServiceTime serviceTime,
        Priority priority,
        boolean leaveAtDoor,
        @Nullable ExternalReference reference,
        Instant placedAt,
        Instant lastChangedAt,
        @Nullable ContactName customerName,
        @Nullable Address address,
        String locationKind,
        @Nullable GeoPoint point,
        @Nullable MatchQuality quality,
        @Nullable AddressFlag flag)
        implements PersonalData {

    /**
     * A form that hides the order's and its customer's personal data.
     *
     * @return {@code DateOrderRow[redacted]}
     */
    @Override
    public String toString() {
        return "DateOrderRow[redacted]";
    }
}
