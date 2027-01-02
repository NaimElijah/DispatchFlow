package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher discards an import preview: {@code ImportBatch.discard}, and its rows are deleted at
 * once (FR-399, NFR-31, ADR-086).
 *
 * <p>{@link DiscardOrderImportChange} holds the transaction, which writes the audit record of its
 * success (ADR-129). A refused discard rolls the change back, and the use case then records the
 * refusal in a transaction of its own, through {@link Refusals}, naming the import (NFR-23, ADR-110,
 * ADR-149).
 */
public final class DiscardOrderImport {

    private final DiscardOrderImportChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the discard's transaction
     * @param auditLog the audit trail, which a refused discard is recorded in
     * @param clock the time a refused discard is recorded at
     */
    public DiscardOrderImport(DiscardOrderImportChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Discards the preview and records the outcome.
     *
     * @param actor the dispatcher
     * @param batch the import
     * @param expected the version of the preview the dispatcher discarded (BR-76)
     * @throws NotFound when no import has the ID, once its refused record is stored
     * @throws StaleVersion when the import changed since {@code expected} or while it was being
     *     discarded, unrecorded here: the call wrapper records it
     * @throws RuleViolation with {@code ImportAlreadyConfirmed}, {@code ImportDiscarded} or {@code
     *     ImportExpired}, once its refused record is stored
     */
    public void discard(Actor actor, ImportBatchId batch, Version expected) {
        Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(batch)),
                () -> change.apply(actor, batch, expected));
    }
}
