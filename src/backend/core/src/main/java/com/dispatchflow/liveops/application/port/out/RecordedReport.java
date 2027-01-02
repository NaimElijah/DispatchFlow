package com.dispatchflow.liveops.application.port.out;

import com.dispatchflow.liveops.domain.HeldReportId;
import java.util.Objects;

/**
 * What a phone request did, as {@link ReportReceipts} stores it and a retry with the same key gets
 * back (BR-28, ADR-087). None is stored for a refused request, so its retry is judged again. Each
 * call answers its own cases, so a stored case another call answers is refused as {@code
 * IdempotencyKeyReused}, whatever the request's hash.
 *
 * <p>To Be Implemented.
 */
public sealed interface RecordedReport {

    /**
     * The report's fact was recorded: an arrival or an outcome.
     *
     * <p>To Be Implemented.
     */
    record Recorded() implements RecordedReport {}

    /**
     * The report is held for a dispatcher's decision; the outbox is told it was received (BR-132,
     * FR-248).
     *
     * <p>To Be Implemented.
     *
     * @param report the held report
     */
    record Held(HeldReportId report) implements RecordedReport {

        /** Checks the report is present. */
        public Held {
            Objects.requireNonNull(report, "report");
        }
    }

    /**
     * A batch of positions was taken, each kept or refused by the tracking rule (NFR-285, FR-328).
     *
     * <p>To Be Implemented.
     */
    record PositionsTaken() implements RecordedReport {}

    /**
     * The route was started, which the phone's outbox may have queued offline (FR-70, ADR-087).
     *
     * <p>To Be Implemented.
     */
    record Started() implements RecordedReport {}

    /**
     * The route was finished, which the phone's outbox may have queued offline (FR-70, ADR-087).
     *
     * <p>To Be Implemented.
     */
    record Finished() implements RecordedReport {}

    /**
     * A driver's problem was reported and its alert raised (FR-95), so a resent report raises no
     * second alert.
     *
     * <p>To Be Implemented.
     */
    record ProblemReported() implements RecordedReport {}
}
