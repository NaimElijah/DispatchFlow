package com.dispatchflow.orders.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Orders kept in memory for application tests. A test seeds a date's capacity with {@link
 * #withCapacity}; {@link #readCapacityUnderLock} answers it, an empty date for one with none, and
 * records each date it locks in order, so a test can check the dates are locked in ascending order
 * (ADR-162 decision 6). {@link #add} publishes a new order's events through {@code
 * AsSaved.saveInMemory} and keeps the order, which {@link #find} answers.
 *
 * <p>Unlike PostgreSQL, {@link #readCapacityUnderLock} doesn't count the orders passed to {@link
 * #add}: it answers only the capacity a test seeded. A test that places two orders on one date and
 * expects the second to see the first seeds that capacity itself.
 */
public final class InMemoryOrderRepository implements OrderRepository {

    private final Map<DeliveryDate, DateCapacity> capacities = new HashMap<>();
    private final List<DeliveryDate> locked = new ArrayList<>();
    private final Map<OrderId, Order> added = new LinkedHashMap<>();

    /**
     * Seeds a date's capacity.
     *
     * @param capacity the date's capacity
     * @return this repository
     */
    public InMemoryOrderRepository withCapacity(DateCapacity capacity) {
        capacities.put(capacity.date(), capacity);
        return this;
    }

    /**
     * The dates locked, in the order they were read.
     *
     * @return the dates
     */
    public List<DeliveryDate> lockedDates() {
        return List.copyOf(locked);
    }

    @Override
    public DateCapacity readCapacityUnderLock(DeliveryDate date) {
        locked.add(date);
        return capacities.computeIfAbsent(date, empty -> DateCapacity.readUnderLock(empty, List.of()));
    }

    /**
     * The orders added, in the order they were added.
     *
     * @return the orders
     */
    public List<Order> added() {
        return List.copyOf(added.values());
    }

    @Override
    public void add(Order order) {
        saveInMemory(order);
        added.put(order.id(), order);
    }

    @Override
    public void addAll(List<Order> orders) {
        orders.forEach(this::add);
    }

    @Override
    public Optional<Order> find(OrderId id) {
        return Optional.ofNullable(added.get(id));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void save(Order order) {
        throw new UnsupportedOperationException("the in-memory orders don't save a changed order");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<OrderId> listIdsDueForAnonymization(LocalDate today) {
        throw new UnsupportedOperationException("the in-memory orders don't track retention");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<Order> listUncancelledOn(DeliveryDate date) {
        throw new UnsupportedOperationException("the in-memory orders don't copy a date's orders");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<OrderId> listIdsNotAnonymizedOf(CustomerId customer) {
        throw new UnsupportedOperationException("the in-memory orders don't list a customer's orders");
    }
}
