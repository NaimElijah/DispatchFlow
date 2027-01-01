package com.dispatchflow.planning.domain.basis;

import com.dispatchflow.shared.VehicleId;
import java.util.Objects;

/**
 * Whether a vehicle still meets BR-20 with the driver a proposal gives it, when the proposal is
 * accepted (BR-64, ADR-055).
 *
 * @param vehicle the vehicle
 * @param isAvailableWithSolvedDriver whether it is available and its driver holds the Driver role
 *     and is its driver
 */
public record VehicleAsSolved(VehicleId vehicle, boolean isAvailableWithSolvedDriver) {

    /** Checks the vehicle is present. */
    public VehicleAsSolved {
        Objects.requireNonNull(vehicle, "vehicle");
    }
}
