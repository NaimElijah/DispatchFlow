package com.dispatchflow.orders.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Imports kept in memory for application tests. {@link #add} stores a new preview and {@link #save}
 * a changed one, each, like the JPA adapter's write, publishing its events and moving its version
 * through {@code AsSaved.saveInMemory}; {@code save} refuses a batch whose version moved since it
 * was stored, as {@code VersionedSave} does. {@link #listPreviewsOlderThan} lists the open previews
 * as the sweep's query does.
 */
public final class InMemoryImportBatchRepository implements ImportBatchRepository {

    private static final String KIND = ImportBatch.class.getSimpleName();

    private final Map<ImportBatchId, ImportBatch> batches = new LinkedHashMap<>();
    private final Map<ImportBatchId, Version> storedVersions = new HashMap<>();
    private int saves;
    private int confirmationLocks;

    /**
     * Every import kept.
     *
     * @return the imports, in the order they were added
     */
    public List<ImportBatch> all() {
        return new ArrayList<>(batches.values());
    }

    @Override
    public Optional<ImportBatch> find(ImportBatchId id) {
        return Optional.ofNullable(batches.get(id));
    }

    @Override
    public void lockConfirmations() {
        confirmationLocks++;
    }

    /**
     * How many times the confirmations' lock was taken.
     *
     * @return the count
     */
    public int confirmationLockCount() {
        return confirmationLocks;
    }

    @Override
    public void add(ImportBatch batch) {
        saveInMemory(batch);
        batches.put(batch.id(), batch);
        storedVersions.put(batch.id(), batch.version());
    }

    @Override
    public void save(ImportBatch batch) {
        Version stored = storedVersions.get(batch.id());
        if (stored == null) {
            throw new IllegalStateException("save takes a batch that was added");
        }
        if (!batch.version().equals(stored)) {
            throw new StaleVersion(KIND, batch.id().value());
        }
        saveInMemory(batch);
        batches.put(batch.id(), batch);
        storedVersions.put(batch.id(), batch.version());
        saves++;
    }

    /**
     * How many times {@link #save} stored a changed batch.
     *
     * @return the count of saves, adds not counted
     */
    public int saveCount() {
        return saves;
    }

    /**
     * The open previews made before the cutoff, as the JPA adapter reads them: oldest first, and by
     * key between previews made at once.
     */
    @Override
    public List<ImportBatchId> listPreviewsOlderThan(Instant cutoff) {
        return batches.values().stream()
                .filter(batch -> batch.state() instanceof ImportBatch.State.Previewed)
                .filter(batch -> batch.previewedAt().isBefore(cutoff))
                // PostgreSQL orders UUIDs by their unsigned bytes, as their text sorts; UUID.compareTo is signed.
                .sorted(Comparator.comparing(ImportBatch::previewedAt)
                        .thenComparing(batch -> batch.id().value().toString()))
                .map(ImportBatch::id)
                .toList();
    }
}
