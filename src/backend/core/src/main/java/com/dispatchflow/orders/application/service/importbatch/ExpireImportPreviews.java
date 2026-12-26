package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The hourly sweep that expires import previews whose hour has passed, deleting their rows (FR-399,
 * NFR-31, ADR-086, DL §10.3): {@code ImportBatch.expire}, one preview per transaction. A preview
 * confirmed or discarded since it was listed refuses, and the sweep moves on to the next.
 *
 * <p>It lists the previews due, then expires them one by one, and opens no transaction of its own:
 * {@link ExpireImportPreviewsChange} holds each preview's (ADR-129). A {@code @Transactional}
 * method called on its own object would skip Spring's proxy, so the one-preview step is the other
 * class's.
 *
 * <p>A preview that fails in a way the sweep doesn't expect, such as one that can't load because
 * its stored error names a moved or renamed record (ADR-127 decision 7), is a defect: the sweep
 * goes on with the rest, then fails the run with {@link PreviewsNotExpired}, naming each such
 * preview for its schedule to log. The application layer can't log itself.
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
     * Expires every preview whose hour has passed.
     *
     * @param call the job's server step
     * @return how many previews were expired
     * @throws PreviewsNotExpired when a preview failed in a way the sweep doesn't expect, once every
     *     listed preview was tried
     */
    public int expireDue(CallContext call) {
        int expired = 0;
        List<ImportBatchId> failed = new ArrayList<>();
        @Nullable RuntimeException firstFailure = null;
        for (ImportBatchId batch : change.due()) {
            try {
                change.apply(batch, call);
                expired++;
            } catch (RuleViolation | StaleVersion endedSinceListed) {
                // Confirmed, discarded or expired since it was listed: nothing is left to expire.
            } catch (RuntimeException defect) {
                failed.add(batch);
                if (firstFailure == null) {
                    firstFailure = defect;
                } else {
                    firstFailure.addSuppressed(defect);
                }
            }
        }
        if (firstFailure != null) {
            throw new PreviewsNotExpired(expired, failed, firstFailure);
        }
        return expired;
    }

    /**
     * A sweep that expired what it could, and failed on the previews it names. Its message names
     * only how many, never a row, so it may be logged (NFR-19).
     */
    public static final class PreviewsNotExpired extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final int expired;
        private final transient List<ImportBatchId> failed;

        /**
         * Creates the failure.
         *
         * @param expired how many previews the run did expire
         * @param failed the previews it couldn't, in the order it tried them, at least one
         * @param cause the first preview's failure, with each later one suppressed in it
         */
        PreviewsNotExpired(int expired, List<ImportBatchId> failed, RuntimeException cause) {
            super(failed.size() + " import previews could not be expired", Objects.requireNonNull(cause, "cause"));
            this.expired = expired;
            this.failed = List.copyOf(failed);
        }

        /**
         * How many previews the run did expire.
         *
         * @return the count
         */
        public int expired() {
            return expired;
        }

        /**
         * The previews the run couldn't expire.
         *
         * @return their IDs, in the order the run tried them
         */
        public List<ImportBatchId> failed() {
            return failed;
        }
    }
}
