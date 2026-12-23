package com.dispatchflow.orders.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.function.Consumer;
import org.hibernate.Session;
import org.jspecify.annotations.Nullable;

/**
 * Adds many new aggregates in one flush, their inserts sent to PostgreSQL in batches.
 *
 * <p>A confirmed import adds up to 1,000 customers and 1,000 orders while it holds their dates'
 * locks, which other calls wait at most 2 seconds for (ADR-136). One round trip per row held the
 * locks for seconds; batches of {@link #SIZE} hold them for a fraction of one (#460 review, item 1).
 *
 * <p>Only this flush batches. Hibernate also batches a versioned update, and runs a batch only at
 * the next flush or commit, so batching the whole core would move a stale update's failure out of
 * {@code VersionedSave}, which turns it into {@code StaleVersion}, to the commit. The session's own
 * batch size is put back once the flush has run its batches.
 */
final class BatchedInserts {

    /** Statements per batch: 10 batches for an import's 1,000 orders. */
    static final int SIZE = 100;

    private BatchedInserts() {}

    /**
     * Saves each new aggregate, then flushes the persistence context with batching on, which writes
     * them and every other pending change.
     *
     * @param entityManager the transaction-bound entity manager
     * @param added the aggregates, never saved before
     * @param save the adapter's Spring Data {@code save}
     * @param <T> the aggregate type
     */
    static <T> void addAll(EntityManager entityManager, List<T> added, Consumer<T> save) {
        Session session = entityManager.unwrap(Session.class);
        @Nullable Integer before = session.getJdbcBatchSize();
        session.setJdbcBatchSize(SIZE);
        try {
            added.forEach(save);
            entityManager.flush();
        } finally {
            session.setJdbcBatchSize(before);
        }
    }
}
