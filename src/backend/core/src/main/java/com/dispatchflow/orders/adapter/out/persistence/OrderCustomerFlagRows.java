package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.shared.DeliveryDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The Spring Data interface behind {@link JpaOrdersViews}'s two reads of a date's orders (FR-15,
 * FR-76, BR-22). Each joins every order of the date to its customer, and to its customer's flags,
 * in one query within the {@code orders} schema, without loading an order or a customer (ADR-178,
 * DL §3.6). Each reads only what its caller uses: the solve's read takes no name, address or
 * reference.
 */
interface OrderCustomerFlagRows extends Repository<Order, UUID> {

    /**
     * One row for each flag of each uncancelled order of a date, or one row with a null flag for an
     * order whose customer has none, with what a solve reads of it.
     *
     * @param date the date
     * @return the rows, ordered by the window's start, then its end, then the order's ID, so each
     *     order's rows are together
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.OrderFactFlagRow(
                o.id, o.attempt, o.window, o.weight, o.volume, o.serviceTime, o.priority,
                o.leaveAtDoor, o.placedAt, o.lastChangedAt,
                cast(c.locationKind as String), c.locationPoint, c.matchQuality, f)
            from Order o join Customer c on c.id = o.customer left join c.addressFlags f
            where o.date = :date and o.state = ACTIVE
            order by o.window.start, o.window.end, o.id
            """)
    List<OrderFactFlagRow> uncancelledOn(DeliveryDate date);

    /**
     * One row for each flag of each order of a date, cancelled ones included, or one row with a
     * null flag for an order whose customer has none, with what the order list shows of it.
     *
     * @param date the date
     * @return the rows, ordered by the window's start, then its end, then the order's ID, so each
     *     order's rows are together
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.OrderCustomerFlagRow(
                o.id, o.customer, o.attempt, case when o.state = CANCELLED then true else false end,
                o.window, o.weight, o.volume, o.priority, o.leaveAtDoor, o.externalReference,
                c.name, c.address, cast(c.locationKind as String), c.locationPoint, c.matchQuality, f)
            from Order o join Customer c on c.id = o.customer left join c.addressFlags f
            where o.date = :date
            order by o.window.start, o.window.end, o.id
            """)
    List<OrderCustomerFlagRow> listedOn(DeliveryDate date);
}
