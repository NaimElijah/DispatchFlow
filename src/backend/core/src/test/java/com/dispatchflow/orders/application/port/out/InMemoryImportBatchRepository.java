package com.dispatchflow.orders.application.port.out;

import static com.dispatchflow.shared.AsSaved.asSaved;

import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Imports kept in memory for application tests. {@link #add} stores a new preview and, like the JPA
 * adapter's write, publishes its events and moves its version through {@code AsSaved.asSaved}.
 */
public final class InMemoryImportBatchRepository implements ImportBatchRepository {

    private final Map<ImportBatchId, ImportBatch> batches = new LinkedHashMap<>();

    /**
     * Every import kept.
     *
     * @return the imports, in the order they were added
     */
    public List<ImportBatch> all() {
        return new ArrayList<>(batches.values());
    }

    @Override
    public Optional<ImportBatch> get(ImportBatchId id) {
        return Optional.ofNullable(batches.get(id));
    }

    @Override
    public void add(ImportBatch batch) {
        asSaved(batch);
        batches.put(batch.id(), batch);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void save(ImportBatch batch) {
        throw new UnsupportedOperationException("the in-memory imports don't save a changed batch");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<ImportBatchId> previewsOlderThan(Instant cutoff) {
        throw new UnsupportedOperationException("the in-memory imports don't sweep old previews");
    }
}
