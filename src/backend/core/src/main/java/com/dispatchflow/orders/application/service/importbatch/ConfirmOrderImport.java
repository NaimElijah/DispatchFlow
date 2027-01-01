package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.orders.domain.RejectedRow;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.RuleViolations;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;

/**
 * A dispatcher confirms an import preview within its hour (FR-204, FR-399, ADR-086, ADR-172): the
 * use case reads the {@code ImportContext} again, because customers, references and capacity may
 * have changed since the preview, and calls {@code ImportBatch.confirm}. Every row is checked again:
 * each valid row imports, and each other row is left out and listed by its number with its reasons
 * (FR-204, FR-412), which the confirmed batch keeps (FR-414); a confirmation with no valid row is
 * refused (FR-413). A Windows-1255 file needs the dispatcher's confirmation of the decoded preview
 * (FR-313).
 *
 * <p>{@link ConfirmOrderImportChange} holds the transaction, which saves the batch, adds every new
 * customer and order and writes a geocoding request for each new customer (DL §6.1 point 1, FR-12,
 * FR-311), with the audit record of its success (ADR-129). A refused confirmation rolls the change
 * back, and the use case then records the refusal in a transaction of its own, through {@link
 * Refusals}, naming the import (NFR-23, ADR-110, ADR-149, ADR-150).
 */
public final class ConfirmOrderImport {

    private final ConfirmOrderImportChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the confirmation's transaction
     * @param auditLog the audit trail, which a refused confirmation is recorded in
     * @param clock the time a refused confirmation is recorded at
     */
    public ConfirmOrderImport(ConfirmOrderImportChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Confirms the import and records the outcome.
     *
     * @param actor the dispatcher
     * @param batch the import
     * @param encodingConfirmed whether the dispatcher confirmed the decoded preview (FR-313)
     * @param expected the version of the preview the dispatcher confirmed (BR-76)
     * @return the orders and the customers the import created, and each rejected row's number and
     *     reasons
     * @throws NotFound when no import has the ID, once its refused record is stored
     * @throws StaleVersion when the import changed since {@code expected} or while it was being
     *     confirmed, unrecorded here: the call wrapper records it
     * @throws RuleViolation once its refused record is stored, with {@code ImportAlreadyConfirmed},
     *     {@code ImportDiscarded} or {@code ImportExpired}, then with {@code EncodingNotConfirmed}
     *     (FR-313), then with {@code NothingToImport} for an import with no row (FR-413)
     * @throws RuleViolations once its refused record is stored, with the summary {@code
     *     NothingToImport} and a {@code RowRefused} for each error of each row, in row order, when no
     *     row is valid; nothing is imported and the preview stays as it was (FR-203, FR-413)
     */
    public ImportOutcome confirm(Actor actor, ImportBatchId batch, boolean encodingConfirmed, Version expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(batch)),
                () -> change.apply(actor, batch, encodingConfirmed, expected));
    }

    /**
     * What a confirmed import created, by ID only, and what it left out, by row number and reasons.
     * It holds no personal value, only IDs, codes, dates, times and numbers (FR-204, ADR-172).
     *
     * @param orders the new orders, one per row that imported, in row order
     * @param newCustomers the customers the import created, in the order of their first rows that
     *     imported (FR-311)
     * @param rejected each rejected row's number and reasons, in row order (FR-204, FR-414)
     */
    public record ImportOutcome(List<OrderId> orders, List<CustomerId> newCustomers, List<RejectedRow> rejected) {

        /** Copies the lists. */
        public ImportOutcome {
            orders = List.copyOf(orders);
            newCustomers = List.copyOf(newCustomers);
            rejected = List.copyOf(rejected);
        }
    }
}
