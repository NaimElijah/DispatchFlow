package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.shared.ImportBatchId;
import java.util.List;
import java.util.Objects;

/**
 * A sweep that expired what it could and failed on the previews it names, each with its own cause.
 * The sweep treats these failures as defects, not as outcomes. The application layer can't log
 * (ADR-164 decision 11), so the schedule logs them.
 *
 * <p>Its own message says only how many. A cause's message may quote a row, so a log line carries it
 * value-free (NFR-19).
 */
public final class PreviewsNotExpired extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int expired;
    private final transient List<Failure> failures;

    /**
     * Creates the failure, whose cause is the first preview's.
     *
     * @param expired how many previews the run did expire
     * @param failures the previews it couldn't, in the order it tried them, at least one
     */
    PreviewsNotExpired(int expired, List<Failure> failures) {
        super(
                failures.size() + " import previews could not be expired",
                failures.getFirst().cause());
        this.expired = expired;
        this.failures = List.copyOf(failures);
    }

    /**
     * How many previews the run did expire.
     *
     * @return the count
     */
    public int expiredCount() {
        return expired;
    }

    /**
     * The previews the run couldn't expire.
     *
     * @return each with its cause, in the order the run tried them
     */
    public List<Failure> failures() {
        return failures;
    }

    /**
     * One preview the run couldn't expire.
     *
     * @param batch the preview
     * @param cause what stopped it
     */
    public record Failure(ImportBatchId batch, Throwable cause) {

        /** Checks both are given. */
        public Failure {
            Objects.requireNonNull(batch, "batch");
            Objects.requireNonNull(cause, "cause");
        }
    }
}
