package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.shared.DeliveryDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The Spring Data interface behind {@link JpaOrdersViews}'s reads of a date's orders (FR-15,
 * FR-76, BR-22): each joins every order of the date to its customer, and to its customer's flags,
 * in one query within the {@code orders} schema, without loading an order or a customer (ADR-178,
 * DL §3.6).
 */
interface DateOrderRows extends Repository<Order, UUID> {

    /**
     * One row for each flag of each order of a date, cancelled ones included, or one row with a
     * null flag for an order whose customer has none.
     *
     * @param date the date
     * @param withCancelled whether cancelled orders are read too
     * @return the rows, ordered by the window's start, then its end, then the order's ID, so each
     *     order's rows are together
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.DateOrderRow(
                o.id, o.customer, o.attempt, case when o.state = CANCELLED then true else false end,
                o.window, o.weight, o.volume, o.serviceTime, o.priority, o.leaveAtDoor,
                o.externalReference, o.placedAt, o.lastChangedAt,
                c.name, c.address, cast(c.locationKind as String), c.locationPoint, c.matchQuality, f)
            from Order o join Customer c on c.id = o.customer left join c.addressFlags f
            where o.date = :date and (:withCancelled = true or o.state = ACTIVE)
            order by o.window.start, o.window.end, o.id
            """)
    List<DateOrderRow> rowsOn(DeliveryDate date, boolean withCancelled);
}
