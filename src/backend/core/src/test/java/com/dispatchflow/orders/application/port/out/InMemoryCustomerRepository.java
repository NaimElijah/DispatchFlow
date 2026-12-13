package com.dispatchflow.orders.application.port.out;

import static com.dispatchflow.shared.AsSaved.asSaved;

import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Customers &amp; Orders' customers, in memory, for application tests. It keeps the instances it is
 * given, and does to them what the JPA adapter's writes do: {@link #save} refuses a customer whose
 * version moved since it was loaded, as {@code VersionedSave} does. Both writes publish the
 * customer's events through {@code SaveEvents.publish} and move its version, by {@link
 * com.dispatchflow.shared.AsSaved#asSaved}.
 */
public final class InMemoryCustomerRepository implements CustomerRepository {

    private static final String KIND = "Customer";

    private final Map<CustomerId, Customer> customers = new LinkedHashMap<>();
    private final Map<CustomerId, Version> storedVersions = new HashMap<>();

    /**
     * Keeps a customer a test built and saved, such as one of {@code CustomerBuilder}'s, at the
     * version it was saved at.
     *
     * @param saved the customer, saved at least once
     * @return this repository
     * @throws IllegalArgumentException when the customer was never saved
     */
    public InMemoryCustomerRepository holding(Customer saved) {
        Version version = saved.savedVersion()
                .orElseThrow(() -> new IllegalArgumentException("a customer held must have been saved"));
        customers.put(saved.id(), saved);
        storedVersions.put(saved.id(), version);
        return this;
    }

    /**
     * The version a customer was last stored at.
     *
     * @param id the customer's ID
     * @return its stored version, or empty when none is kept under the ID
     */
    public Optional<Version> storedVersionOf(CustomerId id) {
        return Optional.ofNullable(storedVersions.get(id));
    }

    @Override
    public Optional<Customer> get(CustomerId id) {
        return Optional.ofNullable(customers.get(id));
    }

    @Override
    public void add(Customer customer) {
        if (customer.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a customer never saved");
        }
        asSaved(customer);
        customers.put(customer.id(), customer);
        storedVersions.put(customer.id(), customer.version());
    }

    @Override
    public void save(Customer customer) {
        Version stored = storedVersions.get(customer.id());
        if (stored == null) {
            throw new IllegalStateException("save takes a customer that was added or held");
        }
        if (!customer.version().equals(stored)) {
            throw new StaleVersion(KIND, customer.id().value());
        }
        asSaved(customer);
        customers.put(customer.id(), customer);
        storedVersions.put(customer.id(), customer.version());
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<CustomerMatch.Candidate> candidatesAt(NormalizedAddress address) {
        throw new UnsupportedOperationException("the in-memory customers don't match addresses");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<DeliveryDate> lastDeliveryDateOf(CustomerId customer) {
        throw new UnsupportedOperationException("the in-memory customers hold no orders");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<CustomerId> dueForAnonymization(Instant now) {
        throw new UnsupportedOperationException("the in-memory customers don't track retention");
    }
}
