package com.dispatchflow.orders.application.port.out;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.Version;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A flagged customer carries at least one flag, as the contract's {@code minItems: 1} promises
 * (FR-63). So a view or fake that yields one with no flag fails when it builds the record, not as a
 * 200 that breaks the contract.
 */
class FlaggedCustomerTest {

    @Test
    void GivenNoFlag_WhenAFlaggedCustomerIsMade_ThenItIsRefused() {
        CustomerId customer = CustomerId.of(UUID.fromString("0190a5e2-0000-7000-8000-000000000001"));
        ContactName name = ContactName.of("Avi Cohen");
        Address address = Address.of("Herzl 30, Be'er Sheva");
        Version version = Version.of(0);

        assertThatThrownBy(
                        () -> new FlaggedCustomer(customer, name, address, new Location.Missing(), Set.of(), version))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a flagged customer has at least one flag");
    }
}
