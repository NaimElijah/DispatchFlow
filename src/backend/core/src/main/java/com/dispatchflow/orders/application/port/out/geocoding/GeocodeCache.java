package com.dispatchflow.orders.application.port.out.geocoding;

import java.time.Instant;
import java.util.Optional;

/**
 * The cache of geocoded addresses, which stops one address being looked up and paid for again
 * (FR-13, NFR-17, ADR-085, ADR-173 decision 3). The geocoding adapter reads and writes it through
 * this port, since the cache is a table of the module's own database, which only its persistence
 * adapter reaches (TS §2.1).
 *
 * <p>An entry is keyed by the cut text and the provider that answered, so one building shares one
 * entry, and an answer the fake gave is never served once the real provider is selected. Only found
 * answers are kept: a miss is asked again next time. The geocoder is called outside any transaction
 * (ADR-129, ADR-204), so each read and each write here runs in a short one of its own, and nothing
 * takes a lock.
 */
public interface GeocodeCache {

    /**
     * Finds a cached answer, and records its use, so an entry still in use is never forgotten
     * (NFR-259).
     *
     * @param query the cut text
     * @param provider the provider whose answers are wanted, such as {@code esri}
     * @param usedAt when the lookup is made
     * @return the cached match, or empty when this provider has no answer for the text
     */
    Optional<GeocodeMatch> findAndMarkUsed(GeocodeQuery query, String provider, Instant usedAt);

    /**
     * Keeps a provider's answer. Call it outside any transaction: inside one, the insert would wait for
     * that transaction's commit, and a second run's row on the key would fail the caller's commit
     * instead of being met here.
     *
     * <p>The first answer stored for a text and provider is kept: a second, such as one another run
     * fetched at the same time, is dropped and the call returns normally. There is one short
     * exception: if the first run's row commits between the second run's check and its write, the
     * second's write replaces it. Both answers come from one provider for one text, so either is
     * right (ADR-204).
     *
     * @param query the cut text
     * @param provider the provider that answered
     * @param answer its answer, with its own answer type and score
     * @param fetchedAt when the provider answered, which is also its first use
     * @throws org.springframework.transaction.IllegalTransactionStateException when a transaction is
     *     open on this thread
     */
    void store(GeocodeQuery query, String provider, ProviderAnswer answer, Instant fetchedAt);
}
