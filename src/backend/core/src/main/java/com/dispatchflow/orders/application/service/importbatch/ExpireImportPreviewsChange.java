package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactions of {@link ExpireImportPreviews}: one lists the previews older than their hour,
 * and each preview is expired in one of its own, with its audit record, so one refusal doesn't hold
 * back the rest (ADR-129 decision 3).
 */
@Transactional
public class ExpireImportPreviewsChange {

    private static final String IMPORT_KIND = ImportBatch.class.getSimpleName();

    private final ImportBatchRepository imports;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the sweep's transactions.
     *
     * @param imports where imports are kept
     * @param clock the time of the sweep
     * @param auditLog the audit trail
     */
    public ExpireImportPreviewsChange(ImportBatchRepository imports, Clock clock, AuditLog auditLog) {
        this.imports = imports;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * The previews made more than a preview's hour before now. One made exactly an hour ago waits
     * for the next run, as FR-399 allows: {@code expire} would take it, but its rows still go within
     * two hours of its preview, unless that run fails or has to skip it.
     *
     * @return the previews, each once, oldest first
     */
    @Transactional(readOnly = true)
    public List<ImportBatchId> listDuePreviews() {
        return imports.listPreviewsOlderThan(clock.now().minus(ImportBatch.PREVIEW_LIFETIME));
    }

    /**
     * Expires one preview through {@code ImportBatch.expire}, deleting its rows, and writes its
     * audit record. The clock is read again, so the record carries the time of this change, not the
     * listing's (NFR-93).
     *
     * @param id the preview
     * @param call the job's server step
     * @throws NotFound when no import has the ID: the sweep lists only stored previews, and none is
     *     ever deleted, so this is a defect
     * @throws RuleViolation with {@code ImportAlreadyConfirmed}, {@code ImportDiscarded} or {@code
     *     ImportExpired} when the preview was confirmed, discarded or expired since it was listed, or
     *     with {@code ImportNotYetExpired} when its hour has not passed, which is a defect
     * @throws StaleVersion when the preview changed between its read and its save, or another
     *     transaction held its row past the lock timeout
     */
    public void apply(ImportBatchId id, CallContext call) {
        ImportBatch batch = imports.find(id).orElseThrow(() -> new NotFound(IMPORT_KIND, id.value()));
        Instant now = clock.now();
        batch.expire(now);
        imports.save(batch);
        auditLog.recordSuccess(call, now, List.of(AuditedRecord.of(batch.id())));
    }
}
