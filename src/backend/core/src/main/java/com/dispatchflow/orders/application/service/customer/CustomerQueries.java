package com.dispatchflow.orders.application.service.customer;

import static com.dispatchflow.shared.RuleViolation.buildOrRefuseField;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.CustomerView;
import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.application.port.out.customer.CustomerList;
import com.dispatchflow.orders.application.port.out.customer.FlaggedAddresses;
import com.dispatchflow.orders.application.port.out.customer.LikelyDuplicate;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The customer screens' reads (FR-56, FR-63, FR-134, FR-149, FR-212, FR-216, FR-259): finding a
 * customer, listing them all a page at a time, one customer's page, the warning about a likely
 * duplicate, and the flagged addresses checked before a solve, with the geocoding lookups still
 * waiting (NFR-135). Every read is the dispatcher's, authorized by role from its operation
 * (ADR-068); no driver scope applies (BR-02), so no check depends on the data.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class CustomerQueries {

    /** The most customers one search answers, so a short text can't list the whole table. */
    public static final int MAX_SEARCH_RESULTS = 50;

    /** The most customers one page of the list holds, as the contract caps it. */
    public static final int MAX_LIST_PAGE = 50;

    private final OrdersViews views;
    private final Clock clock;

    /**
     * Creates the queries.
     *
     * @param views Customers &amp; Orders' read port
     * @param clock today, from which a customer's orders are listed and whose lookups the cap counts
     */
    public CustomerQueries(OrdersViews views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    /**
     * Finds customers by name, phone or address (FR-134). From a customer's page, once it is built,
     * the dispatcher reaches its orders (FR-259).
     *
     * @param actor the dispatcher
     * @param text what the dispatcher typed
     * @param limit the most customers to answer, from 1 to {@value #MAX_SEARCH_RESULTS}; the web
     *     adapter refuses any other value at the boundary
     * @return the first {@code limit} customers found, retired ones included and anonymized ones
     *     never, ordered by name, with {@code hasMore} set when the search was cut at {@code
     *     limit}: the use case asks {@code OrdersViews.listCustomersMatching} for one more than
     *     {@code limit}, and an extra one found sets it. A text with only blank or invisible
     *     characters finds none
     */
    public CustomerList search(Actor actor, String text, int limit) {
        List<CustomerSummary> found = views.listCustomersMatching(text, limit + 1);
        boolean more = found.size() > limit;
        return new CustomerList(more ? found.subList(0, limit) : found, more);
    }

    /**
     * One page of every customer, so a dispatcher can see them all (FR-56).
     *
     * @param actor the dispatcher
     * @param offset how many customers, by name then ID, come before the page, 0 or more; the web
     *     adapter refuses a negative one, or one past the contract's cap, at the boundary
     * @param limit the most customers on the page, from 1 to {@value #MAX_LIST_PAGE}; the web adapter
     *     refuses any other value at the boundary
     * @return the page's customers, retired ones included and anonymized ones never, ordered by
     *     name then ID, with {@code hasMore} set when more follow: the use case asks {@code
     *     OrdersViews.listCustomers} for one more than {@code limit}, and an extra one found sets
     *     it
     */
    public CustomerList list(Actor actor, int offset, int limit) {
        List<CustomerSummary> page = views.listCustomers(offset, limit + 1);
        boolean more = page.size() > limit;
        return new CustomerList(more ? page.subList(0, limit) : page, more);
    }

    /**
     * One customer's page, with its orders from today on (FR-56, FR-259).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param customer the customer
     * @return the customer
     * @throws NotFound when no customer has the ID
     */
    public CustomerView get(Actor actor, CustomerId customer) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * The active customers a customer being saved likely duplicates, with the same phone or a
     * matching address, which the dispatcher is warned about before saving (FR-212). The warning
     * never refuses the save.
     *
     * <p>The phone and the address come as typed and are built as saving builds them, so one the
     * save would refuse is refused here the same way, on its field (ADR-160, ADR-215). A read
     * leaves no audit record, so the refusal records none either (NFR-23).
     *
     * @param actor the dispatcher
     * @param phone the phone being saved, as typed
     * @param address the address being saved, as typed, matched by its normalized text (FR-398)
     * @param except the customer being changed, which is not its own duplicate; empty for a new one
     * @return the likely duplicates, possibly none, never cut, ordered by name, each with which of
     *     the two it shares
     * @throws RuleViolation with {@code InvalidPhoneNumber}, {@code BlankAddress} or a kernel text
     *     error, naming its field
     */
    public List<LikelyDuplicate> listLikelyDuplicates(
            Actor actor, String phone, String address, Optional<CustomerId> except) {
        PhoneNumber saved = buildOrRefuseField("phone", () -> PhoneNumber.parse(phone));
        NormalizedAddress at = NormalizedAddress.of(buildOrRefuseField("address", () -> Address.of(address)));
        return views.listLikelyDuplicates(saved, at, except).stream()
                .map(found -> {
                    boolean samePhone = found.phone().equals(saved);
                    // The view matched the phone or the address, so a customer without the phone
                    // has the address, even should the normalization have changed since it was stored.
                    boolean sameAddress =
                            !samePhone || NormalizedAddress.of(found.address()).equals(at);
                    return new LikelyDuplicate(found, samePhone, sameAddress);
                })
                .toList();
    }

    /**
     * Every active customer whose address is flagged: a match that is missing, partial or
     * ambiguous, a point outside the service area or far from a road, or a customer created by an
     * import (FR-63, FR-311). Once the map shows them, they stand apart from routed stops (FR-149).
     * No flag stops a solve (FR-216).
     *
     * @param actor the dispatcher, authorized by role from the operation, so the list depends on no
     *     one's data
     * @return the flagged customers, each once, ordered by name, as the view answers them
     */
    public FlaggedAddresses listFlaggedAddresses(Actor actor) {
        return new FlaggedAddresses(views.listFlaggedCustomers());
    }

    /**
     * The geocoding lookups still waiting, which the screen of flagged addresses shows: how many
     * wait, and whether today's cap held them back to the next day (NFR-135, FR-64).
     *
     * @param actor the dispatcher, authorized by role from the operation, so the backlog depends on no
     *     one's data
     * @return the backlog as of today's date in {@code Asia/Jerusalem}
     */
    public GeocodingBacklog getGeocodingBacklog(Actor actor) {
        return views.getGeocodingBacklog(clock.today());
    }
}
