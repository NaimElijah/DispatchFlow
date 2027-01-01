package com.dispatchflow.planning.application.spi;

import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One reported stop of a date, as a re-optimization takes it as fact (ADR-050 point 1, BR-10,
 * BR-91): its status, when the driver arrived and the time of its outcome. A time from a
 * driver's phone is corrected for the phone's clock (BR-114). A held report is not a fact until a
 * dispatcher confirms it (BR-132).
 *
 * <p>To Be Implemented.
 *
 * @param stop the stop
 * @param status what stands at the stop
 * @param arrivedAt when the driver arrived, if an arrival is recorded: the corrected time of the
 *     arrival's report (BR-114)
 * @param outcomeAt for a delivered or failed stop, the time of the first outcome at the stop: the
 *     corrected time of the driver's report (BR-114), or, for an outcome a dispatcher recorded on
 *     the driver's behalf, the server's time it was recorded (FR-73); a later correction or a
 *     repeated report doesn't move it
 */
public record LiveStopFact(StopId stop, Status status, Optional<Instant> arrivedAt, Optional<Instant> outcomeAt) {

    /**
     * What stands at a reported stop.
     *
     * <p>To Be Implemented.
     */
    public enum Status {
        /** The driver arrived, with no outcome yet, so the stop is in progress. */
        ARRIVED,
        /** The effective outcome is delivered. */
        DELIVERED,
        /** The effective outcome is failed. */
        FAILED
    }

    /** Checks every part is present, possibly empty. */
    public LiveStopFact {
        Objects.requireNonNull(stop, "stop");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(arrivedAt, "arrivedAt");
        Objects.requireNonNull(outcomeAt, "outcomeAt");
    }
}
