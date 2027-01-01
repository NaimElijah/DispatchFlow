package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * One order as a list shows it (FR-09, FR-76, FR-259): what the dispatcher entered, and the two
 * facts of its own that its status is derived from, its current attempt and whether it is
 * cancelled (BR-33, DL §9.6), with its customer's location and flags, which the planning screens
 * place it on the map with (FR-63). The customer's name, address and location and the reference
 * are personal data, so it prints redacted.
 *
 * @param order the order
 * @param customer its customer
 * @param customerName the customer's name, or empty once the customer is anonymized (BR-98)
 * @param address the customer's address as typed, or empty once the customer is anonymized
 * @param window its time window, on its date (BR-49)
 * @param weight its weight demand (BR-50)
 * @param volume its volume demand (BR-50)
 * @param priority its priority (BR-53)
 * @param leaveAtDoor whether it may be left at the door (FR-364)
 * @param reference its outside reference, if any (FR-85)
 * @param attempt its current attempt (FR-258)
 * @param isCancelled whether it is cancelled (FR-58)
 * @param location its customer's point, or empty while the customer's location is missing (BR-14),
 *     as after an anonymization
 * @param flags its customer's address flags, possibly none; a hand-placed location has none
 *     (FR-63, FR-217)
 */
public record OrderRow(
        OrderId order,
        CustomerId customer,
        Optional<ContactName> customerName,
        Optional<Address> address,
        TimeWindow window,
        Weight weight,
        Volume volume,
        Priority priority,
        boolean leaveAtDoor,
        Optional<ExternalReference> reference,
        Attempt attempt,
        boolean isCancelled,
        Optional<GeoPoint> location,
        Set<AddressFlag> flags)
        implements PersonalData {

    /** Checks every part is present, possibly empty, and keeps the flags unchangeable. */
    public OrderRow {
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(customer, "customer");
        Objects.requireNonNull(customerName, "customerName");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(weight, "weight");
        Objects.requireNonNull(volume, "volume");
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(attempt, "attempt");
        Objects.requireNonNull(location, "location");
        flags = flags.isEmpty()
                ? Collections.unmodifiableSet(EnumSet.noneOf(AddressFlag.class))
                : Collections.unmodifiableSet(EnumSet.copyOf(flags));
    }

    /**
     * A form that hides the customer's name, address and location and the reference.
     *
     * @return {@code OrderRow[redacted]}
     */
    @Override
    public String toString() {
        return "OrderRow[redacted]";
    }
}
