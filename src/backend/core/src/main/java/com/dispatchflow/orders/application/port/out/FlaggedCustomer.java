package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.Version;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * One active customer whose address carries a flag (FR-63), which the dispatcher checks before a
 * solve. Once the map shows flagged addresses, it draws them apart from routed stops (FR-149). A
 * flag never stops the solve (FR-216). The dispatcher places a flagged customer's location by hand
 * on a map (FR-14), through {@code PlaceCustomerLocation}, which takes the version read here. The
 * name, address and location are personal data, so it prints redacted.
 *
 * @param customer the customer
 * @param name its name
 * @param address its address as typed
 * @param location its location, missing or geocoded; a hand-placed one carries no flag (FR-217)
 * @param flags its flags, at least one, in their declared order
 * @param version the version the customer was read at, which {@code PlaceCustomerLocation} sends
 *     back as {@code If-Match} (BR-76)
 */
public record FlaggedCustomer(
        CustomerId customer,
        ContactName name,
        Address address,
        Location location,
        Set<AddressFlag> flags,
        Version version)
        implements PersonalData {

    /**
     * Checks every part is present and at least one flag, and copies the flags.
     *
     * @throws IllegalArgumentException when there is no flag: a customer with none isn't flagged,
     *     and the contract promises at least one
     */
    public FlaggedCustomer {
        Objects.requireNonNull(customer, "customer");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(version, "version");
        if (flags.isEmpty()) {
            throw new IllegalArgumentException("a flagged customer has at least one flag");
        }
        flags = Collections.unmodifiableSet(EnumSet.copyOf(flags));
    }

    /**
     * A form that hides the customer's data.
     *
     * @return {@code FlaggedCustomer[redacted]}
     */
    @Override
    public String toString() {
        return "FlaggedCustomer[redacted]";
    }
}
