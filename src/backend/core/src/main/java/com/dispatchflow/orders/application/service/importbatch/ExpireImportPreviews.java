package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.service.importbatch.PreviewsNotExpired.Failure;
import com.dispatchflow.orders.domain.OrdersError.ImportAlreadyConfirmed;
import com.dispatchflow.orders.domain.OrdersError.ImportDiscarded;
import com.dispatchflow.orders.domain.OrdersError.ImportExpired;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.ArrayList;
import java.util.List;

/**
 * The hourly sweep that expires import previews whose hour has passed, deleting their rows (FR-399,
 * NFR-31, ADR-086, DL §10.3): {@code ImportBatch.expire}, one preview per transaction. A preview
 * confirmed, discarded or expired since it was listed refuses, and the sweep moves on to the next.
 *
 * <p>It lists the previews due, then expires them one by one, and opens no transaction of its own:
 * {@link ExpireImportPreviewsChange} holds each preview's (ADR-129). A {@code @Transactional}
 * method called on its own object would skip Spring's proxy, so the one-preview step is the other
 * class's.
 *
 * <p>A preview whose save finds it changed, or whose row another transaction holds past the lock
 * timeout (ADR-136), is skipped too: if it is still open, the next run lists it again.
 *
 * <p>The sweep treats any other failure as a defect: a refusal that doesn't say the preview
 * ended, such as {@code ImportNotYetExpired} for a preview listed too soon, a preview that can't
 * load because its stored error names a moved or renamed record (ADR-127 decision 7), or an {@link
 * AssertionError} from a broken rule. The sweep goes on with the rest, then fails the run with
 * {@link PreviewsNotExpired}, naming each such preview with its own cause for its schedule to log.
 * The application layer can't log itself.
 *
 * <p>A second run, such as ADR-066's second delivery of one hour's trigger, finds nothing more to
 * expire: an expired preview is no longer listed.
 */
public final class ExpireImportPreviews {

    private final ExpireImportPreviewsChange change;

    /**
     * Creates the job.
     *
     * @param change the transaction that lists the previews due, and each preview's own
     */
    public ExpireImportPreviews(ExpireImportPreviewsChange change) {
        this.change = change;
    }

    /**
     * Expires the previews made more than an hour ago, one at a time.
     *
     * @param call the job's server step
     * @return how many previews were expired
     * @throws PreviewsNotExpired when a preview failed in a way the sweep doesn't expect, once every
     *     listed preview was tried
     */
    public int expireDue(CallContext call) {
        int expired = 0;
        List<Failure> failures = new ArrayList<>();
        for (ImportBatchId batch : change.listDuePreviews()) {
            try {
                change.apply(batch, call);
                expired++;
            } catch (RuleViolation refused) {
                if (!hasEndedSinceListed(refused.error())) {
                    failures.add(new Failure(batch, refused));
                }
            } catch (StaleVersion changedOrHeld) {
                // Another change ended it, or holds its row: if it is still open, the next run lists it again.
            } catch (RuntimeException | AssertionError defect) {
                failures.add(new Failure(batch, defect));
            }
        }
        if (!failures.isEmpty()) {
            throw new PreviewsNotExpired(expired, failures);
        }
        return expired;
    }

    /** Whether a refusal says the preview ended, so nothing is left to expire. Any other is a defect. */
    private static boolean hasEndedSinceListed(DomainError refusal) {
        return refusal instanceof ImportAlreadyConfirmed
                || refusal instanceof ImportDiscarded
                || refusal instanceof ImportExpired;
    }
}
