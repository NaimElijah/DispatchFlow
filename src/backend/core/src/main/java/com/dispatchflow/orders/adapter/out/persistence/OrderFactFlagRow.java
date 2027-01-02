package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.Attempt;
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
 * One flag of one uncancelled order of a date, joined to its customer, with what a solve's {@code
 * OrderFact} takes, as {@link OrderCustomerFlagRows#listUncancelledOn} reads it without loading an
 * order or a customer (ADR-126, ADR-178, DL §3.6). It holds no name, address or reference, so a
 * damaged one of those can't fail a solve, which uses none of them. An order whose customer has no
 * flag is one row with a null flag; one whose customer has three flags is three rows, which share
 * every column but the flag. Its customer's point is personal data, so it prints redacted.
 *
 * @param id the order's UUID
 * @param attempt its current attempt
 * @param window its time window on its date
 * @param weight its weight demand
 * @param volume its volume demand
 * @param serviceTime its service time
 * @param priority its priority
 * @param leaveAtDoor whether it may be left at the door
 * @param placedAt when it joined its date
 * @param lastChangedAt when it last changed
 * @param locationKind its customer's location's stored kind, which {@code Location.ofStored} reads
 * @param point its customer's stored point, or null when the location is missing
 * @param quality its customer's stored match quality, or null unless the location is geocoded
 * @param flag one of its customer's flags, or null when the customer has none
 */
record OrderFactFlagRow(
        UUID id,
        Attempt attempt,
        TimeWindow window,
        Weight weight,
        Volume volume,
        ServiceTime serviceTime,
        Priority priority,
        boolean leaveAtDoor,
        Instant placedAt,
        Instant lastChangedAt,
        String locationKind,
        @Nullable GeoPoint point,
        @Nullable MatchQuality quality,
        @Nullable AddressFlag flag)
        implements PersonalData {

    /**
     * A form that hides its customer's point.
     *
     * @return {@code OrderFactFlagRow[redacted]}
     */
    @Override
    public String toString() {
        return "OrderFactFlagRow[redacted]";
    }
}
