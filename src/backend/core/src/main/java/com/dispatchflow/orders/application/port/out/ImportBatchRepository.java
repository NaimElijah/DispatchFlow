package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Where imports are kept, as whole {@link ImportBatch} aggregates (DL §3.6, §4.3, ADR-086). A
 * confirmed, discarded or expired batch keeps none of its rows (NFR-31), so its save deletes them.
 * A confirmed one keeps each rejected row's number and reasons, which its save writes (FR-414).
 */
public interface ImportBatchRepository {

    /**
     * Takes the confirmations' lock for the caller's transaction, held until it ends. A confirmation
     * takes it before it loads its import, so a second click on one import waits and then reads it
     * confirmed, and two imports never both create a customer at one new address (ADR-162 decision
     * 6: its key sorts before every date's).
     *
     * @throws org.springframework.transaction.IllegalTransactionStateException when no read-write
     *     transaction is open
     */
    void lockConfirmations();

    /**
     * Loads an import, whatever its state.
     *
     * @param id the import's ID
     * @return the import at its stored version, or empty when none has the ID
     */
    Optional<ImportBatch> find(ImportBatchId id);

    /**
     * Stores a new preview with its rows, in the caller's transaction.
     *
     * @param batch the import, previewed, never saved
     */
    void add(ImportBatch batch);

    /**
     * Stores a changed import, in the caller's transaction, if its stored version is still the one
     * it was loaded at (BR-76, ADR-057).
     *
     * @param batch the import
     * @throws StaleVersion when another change was saved since it was loaded
     */
    void save(ImportBatch batch);

    /**
     * The previews still open that were made before an instant, which the hourly sweep expires
     * (FR-399, ADR-086, DL §10.3).
     *
     * @param cutoff the instant a preview must predate: the sweep's time less a preview's hour
     * @return the previews, each once, oldest first
     */
    List<ImportBatchId> listPreviewsOlderThan(Instant cutoff);
}
