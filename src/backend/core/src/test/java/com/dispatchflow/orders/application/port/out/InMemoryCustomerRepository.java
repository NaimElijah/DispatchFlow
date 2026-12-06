package com.dispatchflow.orders.application.port.out;

import static com.dispatchflow.shared.AsSaved.asSaved;

import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Customers kept in memory for application tests. A test seeds the candidates an address matches
 * with {@link #withCandidatesAt}; {@link #candidatesAt} answers them, empty for an address with
 * none. {@link #add} keeps a new customer and publishes its events through {@code AsSaved.asSaved}.
 */
public final class InMemoryCustomerRepository implements CustomerRepository {

    private final Map<NormalizedAddress, List<CustomerMatch.Candidate>> candidates = new HashMap<>();
    private final List<Customer> added = new ArrayList<>();

    /**
     * Seeds the active customers an address matches.
     *
     * @param address the normalized address
     * @param found the candidates that have it
     * @return this repository
     */
    public InMemoryCustomerRepository withCandidatesAt(NormalizedAddress address, CustomerMatch.Candidate... found) {
        candidates.put(address, List.of(found));
        return this;
    }

    /**
     * Every customer added.
     *
     * @return the customers, in the order they were added
     */
    public List<Customer> added() {
        return List.copyOf(added);
    }

    @Override
    public List<CustomerMatch.Candidate> candidatesAt(NormalizedAddress address) {
        return candidates.getOrDefault(address, List.of());
    }

    @Override
    public void add(Customer customer) {
        asSaved(customer);
        added.add(customer);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<Customer> get(CustomerId id) {
        throw new UnsupportedOperationException("the in-memory customers don't load a customer by ID");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void save(Customer customer) {
        throw new UnsupportedOperationException("the in-memory customers don't save a changed customer");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<DeliveryDate> lastDeliveryDateOf(CustomerId customer) {
        throw new UnsupportedOperationException("the in-memory customers don't track delivery dates");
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
