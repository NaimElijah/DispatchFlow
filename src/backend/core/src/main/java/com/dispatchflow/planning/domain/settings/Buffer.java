package com.dispatchflow.planning.domain.settings;

import com.dispatchflow.planning.domain.PlanningError.BufferTooHigh;
import com.dispatchflow.planning.domain.PlanningError.NegativeBuffer;
import com.dispatchflow.shared.RuleViolation;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * The safety margin added to travel times, in percent: 10 to begin with, calibrated from pilot
 * arrivals (FR-227, DL §17 "Buffer"). It is held in its normal form, from 0% to {@link #HIGHEST}
 * (BR-138), which the optimization API's contract also refuses beyond.
 *
 * @param percent the margin, from zero to {@link #HIGHEST}
 */
public record Buffer(BigDecimal percent) {

    /** The highest buffer BR-138 allows: 100%, which doubles every travel time. */
    public static final BigDecimal HIGHEST = BigDecimal.valueOf(100);

    /** The buffer FR-227 starts with: 10%. */
    public static final Buffer STARTING = new Buffer(BigDecimal.TEN);

    /**
     * Checks the margin and normalizes it.
     *
     * @throws RuleViolation with {@link NegativeBuffer} when it is below zero, and with {@link
     *     BufferTooHigh} when it is above {@link #HIGHEST}
     */
    public Buffer {
        Objects.requireNonNull(percent, "percent");
        if (percent.signum() < 0) {
            throw new RuleViolation(new NegativeBuffer());
        }
        if (percent.compareTo(HIGHEST) > 0) {
            throw new RuleViolation(new BufferTooHigh());
        }
        percent = percent.stripTrailingZeros();
    }

    /**
     * Creates the buffer.
     *
     * @param percent the margin in percent
     * @return the buffer
     * @throws RuleViolation with {@link NegativeBuffer} when it is below zero, and with {@link
     *     BufferTooHigh} when it is above {@link #HIGHEST}
     */
    public static Buffer percent(BigDecimal percent) {
        return new Buffer(percent);
    }
}
