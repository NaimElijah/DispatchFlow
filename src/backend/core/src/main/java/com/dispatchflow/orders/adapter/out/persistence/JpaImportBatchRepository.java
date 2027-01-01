package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import com.dispatchflow.shared.adapter.out.persistence.VersionedSave;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Keeps the imports in {@code orders.import_batch}, keyed by their IDs, a preview's rows in {@code
 * orders.import_row}, and a confirmed import's rejected rows in {@code orders.import_rejected_row}.
 * A confirmed, discarded or expired batch has emptied its list of rows, so saving it deletes them
 * from the table (NFR-31). Saving a confirmation also inserts the rejected rows, which nothing
 * changes after (FR-414).
 */
@Component
class JpaImportBatchRepository implements ImportBatchRepository {

    private final ImportBatches batches;
    private final VersionedSave versionedSave;
    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param batches the Spring Data interface
     * @param versionedSave the shared save, which moves the version by exactly 1
     * @param entityManager the transaction-bound entity manager, which {@code add} flushes
     */
    JpaImportBatchRepository(ImportBatches batches, VersionedSave versionedSave, EntityManager entityManager) {
        this.batches = Objects.requireNonNull(batches, "batches");
        this.versionedSave = Objects.requireNonNull(versionedSave, "versionedSave");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    @Override
    public void lockConfirmations() {
        OpenTransaction.require("lockConfirmations");
        batches.lockConfirmations();
    }

    @Override
    public Optional<ImportBatch> find(ImportBatchId id) {
        return batches.findById(id.value());
    }

    @Override
    public void add(ImportBatch batch) {
        batches.save(batch);
        entityManager.flush();
    }

    @Override
    public void save(ImportBatch batch) {
        versionedSave.save(batch, batches::save);
    }

    @Override
    public List<ImportBatchId> listPreviewsOlderThan(Instant cutoff) {
        return batches.listPreviewsOlderThan(cutoff).stream()
                .map(ImportBatchId::of)
                .toList();
    }
}
