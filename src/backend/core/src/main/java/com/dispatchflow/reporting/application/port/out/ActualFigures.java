package com.dispatchflow.reporting.application.port.out;

import com.dispatchflow.reporting.domain.baseline.Distance;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * What a plan's vehicles actually drove, beside its planned figures (FR-106). The actuals come from
 * the apps' report times and the position traces (Q-40, NFR-249). Each figure is empty when it was
 * not measured, and nothing measures them from the traces yet. The actual arrivals are not here:
 * {@link PlannedVsActualView} holds them.
 *
 * <p>To Be Implemented.
 *
 * @param distance the distance driven over every route, or empty when it was not measured
 * @param drivingTime the time driven over every route, or empty when it was not measured
 */
public record ActualFigures(Optional<Distance> distance, Optional<Duration> drivingTime) {

    /** Checks both parts are present, possibly empty. */
    public ActualFigures {
        Objects.requireNonNull(distance, "distance");
        Objects.requireNonNull(drivingTime, "drivingTime");
    }
}
