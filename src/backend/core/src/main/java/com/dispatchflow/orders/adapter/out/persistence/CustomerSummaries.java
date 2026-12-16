package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.Customer;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The Spring Data interface behind {@link JpaOrdersViews}'s customer reads. */
interface CustomerSummaries extends Repository<Customer, UUID> {

    /**
     * The customers whose name, phone or address contains the text, retired ones included and
     * anonymized ones never, ordered by name (FR-134, FR-398). The phone matches on its digits, so a
     * number typed with spaces, dashes, a leading zero or {@code +972} finds the stored E.164 form;
     * the name and address match as typed, the address against its normalized text.
     *
     * @param text the search text, matched against the name and, as ILIKE, the normalized address
     * @param normalizedText the search text in {@code NormalizedAddress} form, for the address match
     * @param phoneDigits the search text's digits only, empty when it holds none, for the phone match
     * @param limit the most rows to read, which the use case sets to one more than it answers
     * @return one {@link StoredCustomerSummary} per matching customer, ordered by name, at most
     *     {@code limit}
     */
    @Query(value = """
                    SELECT c.id AS id,
                           c.name AS name,
                           c.phone AS phone,
                           c.address AS address,
                           c.state AS state,
                           c.state_since AS "stateSince"
                    FROM orders.customer c
                    WHERE c.state <> 'ANONYMIZED'
                      AND (c.name ILIKE '%' || :text || '%'
                           OR c.normalized_address ILIKE '%' || :normalizedText || '%'
                           OR (:phoneDigits <> ''
                               AND regexp_replace(c.phone, '\\D', '', 'g') LIKE '%' || :phoneDigits || '%'))
                    ORDER BY c.name
                    LIMIT :limit
                    """, nativeQuery = true)
    List<StoredCustomerSummary> search(
            @Param("text") String text,
            @Param("normalizedText") String normalizedText,
            @Param("phoneDigits") String phoneDigits,
            @Param("limit") int limit);
}
