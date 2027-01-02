package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.shared.DeliveryDate;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The Spring Data interface behind {@link JpaOrdersViews}'s reads of orders: a date's (FR-15,
 * FR-76, BR-22) and a page of every order's (FR-421). A read of rows joins the orders to their
 * customers, and to their customers' flags, within the {@code orders} schema, without loading an
 * order or a customer (ADR-178, DL §3.6); the read of a page's IDs answers the IDs alone. Each read
 * of rows takes only what its caller uses: the solve's takes no name, address or reference.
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
    List<OrderFactFlagRow> listUncancelledOn(DeliveryDate date);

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
    List<OrderCustomerFlagRow> listAllOn(DeliveryDate date);

    /**
     * The IDs of one page of every order, narrowed by a search's filters (FR-421, FR-259). It
     * returns no flags: {@link #listWithIds} reads them apart, because joined here, a customer with
     * two flags would take two places of the page, which would come back short.
     *
     * <p>A text matches the customer's name as typed, with {@code \}, {@code %} and {@code _}
     * escaped so a wildcard in the text is a literal, its normalized address and its phone, as the
     * customer search does (FR-398), or the order's reference as typed. The customers are matched in
     * a subquery, once each: matching them on every order's row, or through an array of their IDs,
     * read several times slower over 230,000 orders (ADR-237).
     *
     * @param textLike the search text with its {@code LIKE} wildcards escaped, for the name and the
     *     reference; empty to match every order
     * @param normalizedText the search text in normalized form, empty when it holds no letter or
     *     digit, for the address
     * @param phoneDigits the search text's digits without a leading {@code 00} or {@code 0}, empty
     *     when it holds a letter or no digit, for the phone
     * @param fromDate the first delivery date read, included
     * @param toDate the last delivery date read, included
     * @param onlyAddressToCheck whether to read only the orders whose customer is active and carries a
     *     flag other than {@code CREATED_BY_IMPORT}
     * @param offset how many orders, in the list's order, come before the page
     * @param limit the most IDs to read, which the use case sets to one more than it answers
     * @return the page's order IDs, ordered by delivery date, the latest first, then by the window's
     *     start, its end and the order's ID
     */
    @Query(value = """
                    SELECT o.id
                    FROM orders.customer_order o
                    WHERE o.date BETWEEN :fromDate AND :toDate
                      AND (:textLike = ''
                           OR o.customer IN (SELECT c.id
                                             FROM orders.customer c
                                             WHERE c.name ILIKE '%' || :textLike || '%' ESCAPE '\\'
                                                OR (:normalizedText <> ''
                                                    AND c.normalized_address ILIKE '%' || :normalizedText || '%')
                                                OR (:phoneDigits <> ''
                                                    AND c.phone LIKE '%' || :phoneDigits || '%'))
                           OR o.reference ILIKE '%' || :textLike || '%' ESCAPE '\\')
                      AND (NOT :onlyAddressToCheck
                           OR o.customer IN (SELECT f.customer_id
                                             FROM orders.customer_address_flag f
                                             JOIN orders.customer c ON c.id = f.customer_id
                                             WHERE c.state = 'ACTIVE' AND f.flag <> 'CREATED_BY_IMPORT'))
                    ORDER BY o.date DESC, o.starts_at, o.ends_at, o.id
                    OFFSET :offset
                    LIMIT :limit
                    """, nativeQuery = true)
    List<UUID> listPageOfIds(
            @Param("textLike") String textLike,
            @Param("normalizedText") String normalizedText,
            @Param("phoneDigits") String phoneDigits,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("onlyAddressToCheck") boolean onlyAddressToCheck,
            @Param("offset") int offset,
            @Param("limit") int limit);

    /**
     * One row for each flag of each of some orders, cancelled ones included, or one row with a null
     * flag for an order whose customer has none, with what the order list shows of it (FR-421).
     *
     * @param ids the orders' UUIDs, each once
     * @return the rows, ordered as {@link #listPageOfIds} orders the IDs, so each order's rows are
     *     together; an ID that names no order has none
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.OrderCustomerFlagRow(
                o.id, o.customer, o.attempt, case when o.state = CANCELLED then true else false end,
                o.window, o.weight, o.volume, o.priority, o.leaveAtDoor, o.externalReference,
                c.name, c.address, cast(c.locationKind as String), c.locationPoint, c.matchQuality, f)
            from Order o join Customer c on c.id = o.customer left join c.addressFlags f
            where o.id in :ids
            order by o.date desc, o.window.start, o.window.end, o.id
            """)
    List<OrderCustomerFlagRow> listWithIds(@Param("ids") Collection<UUID> ids);
}
