package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.application.api.OrderChanges;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.RecipientContactFact;
import com.dispatchflow.orders.application.api.StopOrderFact;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Customers &amp; Orders' read port (DL §3.6, CQRS-lite): what its screens and its published API
 * read, straight from its own schema, without loading aggregates. A repository never grows a query
 * for a screen; this port holds them instead. Every answer is read now.
 */
public interface OrdersViews {

    /**
     * Every uncancelled order of a date, with its customer's location and its outside-service-area
     * flag (FR-15, FR-320, BR-22). Its window and service time are its own columns, where placing
     * put the customer's defaults (BR-49, BR-124). Each order's {@code placedAt} reads its {@code
     * placed_at} column: the time it joined its date, which {@code place}, {@code reschedule} and a
     * put-back to another date set (BR-71).
     *
     * @param date the date
     * @return the orders, each once; empty for a date with none
     */
    List<OrderFact> listUncancelledOn(DeliveryDate date);

    /**
     * What changed among a date's orders since an instant, from each order's last change time
     * (BR-25, BR-82, ADR-056).
     *
     * <p>To Be Implemented.
     *
     * @param date the date
     * @param since the instant the changes count from, excluded
     * @return the cancelled and the changed orders
     */
    OrderChanges changesSince(DeliveryDate date, Instant since);

    /**
     * Orders' door flags and the fields a driver sees at their stops, in one read (FR-86, FR-87,
     * FR-135, FR-364).
     *
     * <p>To Be Implemented.
     *
     * @param orders the orders, each once
     * @return one answer per order found, in any order; an ID that names no order has none
     */
    List<StopOrderFact> listStopOrders(List<OrderId> orders);

    /**
     * Orders' recipient phones and their customers' contact phones, in one read (FR-348).
     *
     * <p>To Be Implemented.
     *
     * @param orders the orders, each once
     * @return one answer per order found, in any order, each with both phones where they exist; an
     *     ID that names no order has none
     */
    List<RecipientContactFact> listRecipientContacts(List<OrderId> orders);

    /**
     * The customers whose name, phone or address contains a text, retired ones included and
     * anonymized ones never (FR-134, FR-259). A text that renders as nothing matches no customer.
     *
     * @param text what the dispatcher typed, matched against the name, the phone in any form the
     *     dispatcher types it, and the normalized address (FR-398)
     * @param limit the most customers to answer, 1 or more
     * @return the first {@code limit} customers found, each once, ordered by name
     */
    List<CustomerSummary> listCustomersMatching(String text, int limit);

    /**
     * One page of the customers, retired ones included and anonymized ones never, ordered by name
     * then ID, so a dispatcher can see every customer (FR-56).
     *
     * @param offset how many customers, in that order, come before the page, 0 or more
     * @param limit the most customers to answer, 1 or more
     * @return the page's customers, each once, in that order; none past the last customer
     */
    List<CustomerSummary> listCustomers(int offset, int limit);

    /**
     * One customer, with its orders from today on.
     *
     * <p>To Be Implemented.
     *
     * @param customer the customer
     * @param today today in {@code Asia/Jerusalem}, from which its orders are listed
     * @return the customer, or empty when none has the ID
     */
    Optional<CustomerView> findCustomer(CustomerId customer, DeliveryDate today);

    /**
     * The active customers likely to duplicate one being saved: the same phone, or a matching
     * normalized address (FR-212). A retired customer takes no new order (FR-193), so it is none.
     *
     * @param phone the phone being saved
     * @param address the normalized address being saved
     * @param except the customer being changed, which is not its own duplicate; empty for a new one
     * @return the likely duplicates, each once, ordered by name
     */
    List<CustomerSummary> listLikelyDuplicates(
            PhoneNumber phone, NormalizedAddress address, Optional<CustomerId> except);

    /**
     * Every active customer whose address carries a flag (FR-63, FR-149).
     *
     * @return the flagged customers, each once, ordered by name
     */
    List<FlaggedCustomer> listFlaggedCustomers();

    /**
     * The geocoding outbox's backlog on one Israel day: how many requests wait, and whether the
     * day's tries reached {@value
     * com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests#DAILY_LOOKUPS} (NFR-135,
     * FR-64).
     *
     * @param today today in {@code Asia/Jerusalem}, whose tries the cap counts
     * @return the backlog
     */
    GeocodingBacklog getGeocodingBacklog(LocalDate today);

    /**
     * Every order of a date, cancelled ones included, with its customer's location and flags,
     * without their statuses, which the query derives (FR-76, DL §9.6).
     *
     * @param date the date
     * @return the orders, each once, ordered by window
     */
    List<OrderRow> listOrdersOn(DeliveryDate date);

    /**
     * One page of every order, of every delivery date, cancelled ones and those of a retired or an
     * anonymized customer included, narrowed by a filter, with each customer's location and flags,
     * without their statuses (FR-421, FR-259). An anonymized customer's order has no name, address
     * or location (BR-98).
     *
     * @param filter what narrows the list; one whose every part is empty lists every order
     * @param offset how many orders, in the list's order, come before the page, 0 or more
     * @param limit the most orders to answer, 1 or more
     * @return the page's orders, each once, ordered by delivery date, the latest first, then by the
     *     window's start, its end and the order's ID; none past the last order
     */
    List<OrderRow> listOrders(OrderFilter filter, int offset, int limit);

    /**
     * Everything one order holds, without its status, which the query derives (DL §9.6).
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @return the order, or empty when none has the ID
     */
    Optional<OrderDetail> findOrder(OrderId order);

    /**
     * An import's preview, while it is still previewed (FR-203, ADR-086), with the names and
     * addresses of the customers its ambiguous rows match (FR-312). A preview whose hour has passed
     * is still answered until the sweep expires it, so the caller checks the hour (FR-399).
     *
     * @param batch the import
     * @return the preview, or empty when no import has the ID or it is no longer previewed, so its
     *     rows are gone (NFR-31)
     */
    Optional<ImportPreviewView> findImportPreview(ImportBatchId batch);

    /**
     * A confirmed import's rejected rows, by number with every reason, without their contents
     * (FR-414, NFR-31).
     *
     * @param batch the import
     * @return the confirmed import, or empty when no import has the ID or it is not confirmed
     */
    Optional<ImportRejectedRowsView> findRejectedRows(ImportBatchId batch);
}
