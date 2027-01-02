package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.adapter.out.persistence.VersionedSave;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Keeps the customers in {@code orders.customer}, keyed by their IDs, and their address flags in
 * {@code orders.customer_address_flag}. A customer's normalized address is a column beside its
 * address, so {@link #listMatchCandidatesAt} is an indexed lookup, and its last delivery date is
 * read from the module's own {@code orders.customer_order}.
 */
@Component
class JpaCustomerRepository implements CustomerRepository {

    private final Customers customers;
    private final VersionedSave versionedSave;
    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param customers the Spring Data interface
     * @param versionedSave the shared save, which moves the version by exactly 1
     * @param entityManager the transaction-bound entity manager, which {@code add} and {@code
     *     addAll} flush
     */
    JpaCustomerRepository(Customers customers, VersionedSave versionedSave, EntityManager entityManager) {
        this.customers = Objects.requireNonNull(customers, "customers");
        this.versionedSave = Objects.requireNonNull(versionedSave, "versionedSave");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    @Override
    public Optional<Customer> find(CustomerId id) {
        return customers.findById(id.value());
    }

    @Override
    public void add(Customer customer) {
        customers.save(customer);
        entityManager.flush();
    }

    @Override
    public void addAll(List<Customer> added) {
        BatchedInserts.addAll(entityManager, added, customers::save);
    }

    @Override
    public void save(Customer customer) {
        versionedSave.save(customer, customers::save);
    }

    @Override
    public List<CustomerMatch.Candidate> listMatchCandidatesAt(NormalizedAddress address) {
        return customers.listActiveAt(address.text()).stream()
                .map(JpaCustomerRepository::candidateOf)
                .toList();
    }

    @Override
    public Map<NormalizedAddress, List<CustomerMatch.Candidate>> listMatchCandidatesAtEach(
            List<NormalizedAddress> addresses) {
        Map<NormalizedAddress, List<CustomerMatch.Candidate>> found = new LinkedHashMap<>();
        addresses.forEach(address -> found.put(address, new ArrayList<>()));
        if (addresses.isEmpty()) {
            return found;
        }
        for (Customer customer : customers.listActiveAtAny(
                addresses.stream().map(NormalizedAddress::text).toList())) {
            NormalizedAddress at = customer.normalizedAddress()
                    .orElseThrow(() -> new AssertionError("the lookup reads customers by their address"));
            found.get(at).add(candidateOf(customer));
        }
        return found;
    }

    private static CustomerMatch.Candidate candidateOf(Customer customer) {
        return customer.asCandidate().orElseThrow(() -> new AssertionError("the lookup reads active customers only"));
    }

    @Override
    public Optional<DeliveryDate> findLastDeliveryDate(CustomerId customer) {
        return customers
                .findLastDeliveryDate(customer.value())
                .map(date -> StoredStateInvalid.restoreOrThrow(DeliveryDate.class, () -> DeliveryDate.of(date)));
    }

    @Override
    public List<CustomerId> listIdsDueForAnonymization(Instant now) {
        return customers
                .listIdsDueForAnonymization(now, IsraelDateTime.ZONE.getId(), Customer.RETENTION.toString())
                .stream()
                .map(CustomerId::of)
                .toList();
    }
}
