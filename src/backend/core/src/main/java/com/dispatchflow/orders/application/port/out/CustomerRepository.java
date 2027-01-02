package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Where customers are kept, as whole {@link Customer} aggregates (DL §3.6, §4.3), with the lookups
 * the use cases need. It has no query for screens: {@link OrdersViews} serves those.
 */
public interface CustomerRepository {

    /**
     * Loads a customer, whatever its state.
     *
     * @param id the customer's ID
     * @return the customer at its stored version, or empty when none has the ID
     */
    Optional<Customer> find(CustomerId id);

    /**
     * Stores a new customer, in the caller's transaction.
     *
     * @param customer the customer, never saved
     */
    void add(Customer customer);

    /**
     * Stores new customers together, in the caller's transaction, written in one flush: a bulk
     * import adds hundreds at once while it holds dates' locks (ADR-136).
     *
     * @param customers the customers, none ever saved
     */
    void addAll(List<Customer> customers);

    /**
     * Stores a changed customer, in the caller's transaction, if its stored version is still the
     * one it was loaded at (BR-76, ADR-057).
     *
     * @param customer the customer
     * @throws StaleVersion when another change was saved since it was loaded
     */
    void save(Customer customer);

    /**
     * The active customers whose normalized address equals one, which an import row is matched
     * against (FR-60, FR-310 to FR-312). A retired or anonymized customer is never a candidate.
     *
     * @param address the row's normalized address (FR-398)
     * @return the candidates, each once; empty when none has the address
     */
    List<CustomerMatch.Candidate> listMatchCandidatesAt(NormalizedAddress address);

    /**
     * The candidates at each of many addresses, read together: an import matches up to 1,000 rows,
     * and one lookup each would cost a round trip each (NFR-60).
     *
     * @param addresses the rows' normalized addresses, each once
     * @return every address given, each with its candidates as {@link #listMatchCandidatesAt}
     *     answers them
     */
    Map<NormalizedAddress, List<CustomerMatch.Candidate>> listMatchCandidatesAtEach(List<NormalizedAddress> addresses);

    /**
     * A customer's last delivery date: the latest delivery date of any of its orders. A customer
     * never retired counts its retention from this date, or from the day it was created if that is
     * later (BR-98, NFR-257, ADR-102).
     *
     * @param customer the customer
     * @return the latest delivery date of any of its orders, cancelled ones included, or empty when
     *     it has none
     */
    Optional<DeliveryDate> findLastDeliveryDate(CustomerId customer);

    /**
     * The customers whose retention may be over at an instant: those retired at least a year before
     * it, and those never retired that were created at least a year before it and have no order
     * dated within that year or later (BR-98, NFR-257, ADR-075). {@link Customer#anonymize} decides
     * each one, in Israel's calendar.
     *
     * @param now the time of the retention job
     * @return the customers to try, each once; an anonymized one is never among them
     */
    List<CustomerId> listIdsDueForAnonymization(Instant now);
}
