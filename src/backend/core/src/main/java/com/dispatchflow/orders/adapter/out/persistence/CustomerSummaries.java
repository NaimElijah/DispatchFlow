package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.domain.Customer;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The Spring Data interface behind {@link JpaOrdersViews}'s customer reads, the geocoding backlog
 * included.
 */
interface CustomerSummaries extends Repository<Customer, UUID> {

    /**
     * The customers whose name, phone or address contains the text, retired ones included and
     * anonymized ones never, ordered by name then ID (FR-134, FR-398). The phone matches a stored
     * E.164 form that holds {@code phoneDigits} anywhere; the address matches its normalized text;
     * the name matches the text as typed, with {@code \}, {@code %} and {@code _} escaped so a
     * wildcard in the text is a literal. An empty phone or normalized text matches no customer. A
     * text that holds a letter is never searched as a phone (its phone term is empty), so a name
     * search that happens to hold a digit does not match every phone. A text of punctuation only
     * leaves every term but the name's empty, so only names that hold it match. The adapter
     * answers a text that renders as nothing before the query.
     *
     * @param nameLike the search text with its {@code LIKE} wildcards escaped, for the name match
     * @param normalizedText the search text in normalized form, empty when it holds no letter or
     *     digit, for the address match
     * @param phoneDigits the search text's digits without a leading {@code 00} or {@code 0}, empty
     *     when it holds a letter or no digit, for the phone match
     * @param limit the most rows to read, which the use case sets to one more than it answers
     * @return one {@link StoredCustomerSummary} per matching customer, ordered by name then ID, at
     *     most {@code limit}
     */
    @Query(value = """
                    SELECT c.id AS id,
                           c.name AS name,
                           c.phone AS phone,
                           c.address AS address,
                           c.state AS state,
                           c.state_since AS "stateSince",
                           c.created_at AS "createdAt"
                    FROM orders.customer c
                    WHERE c.state <> 'ANONYMIZED'
                      AND (c.name ILIKE '%' || :nameLike || '%' ESCAPE '\\'
                           OR (:normalizedText <> ''
                               AND c.normalized_address ILIKE '%' || :normalizedText || '%')
                           OR (:phoneDigits <> ''
                               AND c.phone LIKE '%' || :phoneDigits || '%'))
                    ORDER BY c.name, c.id
                    LIMIT :limit
                    """, nativeQuery = true)
    List<StoredCustomerSummary> search(
            @Param("nameLike") String nameLike,
            @Param("normalizedText") String normalizedText,
            @Param("phoneDigits") String phoneDigits,
            @Param("limit") int limit);

    /**
     * One page of the customers, retired ones included and anonymized ones never, ordered by name
     * then ID (FR-56). The ID breaks a tie between two names, so the pages neither skip nor repeat a
     * customer while none is added, renamed or anonymized (ADR-235).
     *
     * @param offset how many customers, in that order, come before the page
     * @param limit the most rows to read, which the use case sets to one more than it answers
     * @return one {@link StoredCustomerSummary} per customer on the page, in that order
     */
    @Query(value = """
                    SELECT c.id AS id,
                           c.name AS name,
                           c.phone AS phone,
                           c.address AS address,
                           c.state AS state,
                           c.state_since AS "stateSince",
                           c.created_at AS "createdAt"
                    FROM orders.customer c
                    WHERE c.state <> 'ANONYMIZED'
                    ORDER BY c.name, c.id
                    OFFSET :offset
                    LIMIT :limit
                    """, nativeQuery = true)
    List<StoredCustomerSummary> listPage(@Param("offset") int offset, @Param("limit") int limit);

    /**
     * The active customers with the phone or the normalized address, ordered by name then ID
     * (FR-212, FR-398). A retired customer takes no new order (FR-193), so it is no duplicate, and
     * an anonymized one has neither to match.
     *
     * @param phone the phone in its E.164 form, as {@code phone} stores it
     * @param normalizedAddress the address in its normalized form, as {@code normalized_address}
     *     stores it
     * @return one {@link StoredCustomerSummary} per matching customer, ordered by name then ID
     */
    @Query(value = """
                    SELECT c.id AS id,
                           c.name AS name,
                           c.phone AS phone,
                           c.address AS address,
                           c.state AS state,
                           c.state_since AS "stateSince",
                           c.created_at AS "createdAt"
                    FROM orders.customer c
                    WHERE c.state = 'ACTIVE'
                      AND (c.phone = :phone OR c.normalized_address = :normalizedAddress)
                    ORDER BY c.name, c.id
                    """, nativeQuery = true)
    List<StoredCustomerSummary> listLikelyDuplicates(
            @Param("phone") String phone, @Param("normalizedAddress") String normalizedAddress);

    /**
     * One row for each flag of each active customer, without loading a customer: a customer with no
     * flag has no row (FR-63, FR-217).
     *
     * @return the rows, ordered by the customer's name, then its ID, so each customer's rows are
     *     together
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.FlaggedCustomerRow(
                c.id, c.name, c.address, cast(c.locationKind as String), c.locationPoint, c.matchQuality,
                c.storedVersion, f)
            from Customer c join c.addressFlags f
            where c.state = ACTIVE
            order by c.name, c.id
            """)
    List<FlaggedCustomerRow> listFlaggedRows();

    /**
     * How many geocoding requests wait, and whether a day's tries reached the cap, read in one
     * statement, without a lock (NFR-135). A day with no try has no row, so its cap is not reached.
     * A request whose answer would not be recorded doesn't count, by the same rule as {@link
     * Customer#awaitsGeocodeOf} (BR-13, BR-104): the job deletes it with no lookup, but past the
     * cap only the next day.
     *
     * @param day the Israel day whose tries count
     * @param cap the most tries of one day
     * @return the backlog, always one row
     */
    @Query(value = """
                    SELECT CAST(count(*) AS integer) AS waiting,
                           EXISTS (SELECT 1
                                   FROM orders.geocode_tries t
                                   WHERE t.day = :day AND t.tried >= :cap) AS "isCapReached"
                    FROM orders.geocode_request r
                    JOIN orders.customer c ON c.id = r.customer_id
                    WHERE c.normalized_address = r.address_norm AND c.location_kind <> 'HAND_PLACED'
                    """, nativeQuery = true)
    GeocodingBacklog getGeocodingBacklog(@Param("day") LocalDate day, @Param("cap") int cap);

    /**
     * The customers of some IDs that are not anonymized, which an import preview lists by name and
     * address for a row whose address several of them share (FR-312). One query for the whole
     * preview, never one per row (ADR-178 decision 2).
     *
     * @param ids the customers' UUIDs, each once
     * @return one {@link StoredCustomerSummary} per customer found and not anonymized, ordered by
     *     ID; an ID that names no such customer has none
     */
    @Query(value = """
                    SELECT c.id AS id,
                           c.name AS name,
                           c.phone AS phone,
                           c.address AS address,
                           c.state AS state,
                           c.state_since AS "stateSince",
                           c.created_at AS "createdAt"
                    FROM orders.customer c
                    WHERE c.state <> 'ANONYMIZED'
                      AND c.id IN (:ids)
                    ORDER BY c.id
                    """, nativeQuery = true)
    List<StoredCustomerSummary> listNotAnonymized(@Param("ids") Collection<UUID> ids);
}
