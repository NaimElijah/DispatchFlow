package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link DiscardOrderImport}: it loads the import, checks its version, discards
 * it, saves it, which deletes its rows (NFR-31), and writes the audit record of its success, all in
 * one transaction (TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class DiscardOrderImportChange {

    private static final String IMPORT_KIND = ImportBatch.class.getSimpleName();

    private final ImportBatchRepository imports;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param imports where imports are kept
     * @param clock the time of discarding
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public DiscardOrderImportChange(ImportBatchRepository imports, Clock clock, AuditLog auditLog) {
        this.imports = imports;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Discards the preview and records the success.
     *
     * @param actor the dispatcher
     * @param id the import
     * @param expected the version of the preview the dispatcher discarded (BR-76)
     * @throws NotFound when no import has the ID
     * @throws StaleVersion when the import changed since {@code expected}, or since it was loaded
     * @throws RuleViolation with {@code ImportAlreadyConfirmed}, {@code ImportDiscarded} or {@code
     *     ImportExpired}
     */
    public void apply(Actor actor, ImportBatchId id, Version expected) {
        ImportBatch batch = imports.find(id).orElseThrow(() -> new NotFound(IMPORT_KIND, id.value()));
        StaleVersion.requireCurrent(IMPORT_KIND, id.value(), batch.version(), expected);
        Instant now = clock.now();
        batch.discard(now);
        imports.save(batch);
        auditLog.recordSuccess(actor.callContext(), now, List.of(AuditedRecord.of(batch.id())));
    }
}
