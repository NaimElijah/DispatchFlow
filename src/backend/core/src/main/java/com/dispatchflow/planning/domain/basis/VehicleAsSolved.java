package com.dispatchflow.planning.domain.basis;

import com.dispatchflow.shared.VehicleId;
import java.util.Objects;

/**
 * Whether, when a proposal is accepted, a vehicle can still drive with the driver the proposal
 * gives it (BR-20, BR-64, ADR-055).
 *
 * @param vehicle the vehicle
 * @param isAvailableWithSolvedDriver whether the vehicle is available, and the proposal's driver is
 *     still its driver and holds the Driver role
 */
public record VehicleAsSolved(VehicleId vehicle, boolean isAvailableWithSolvedDriver) {

    /** Checks the vehicle is present. */
    public VehicleAsSolved {
        Objects.requireNonNull(vehicle, "vehicle");
    }
}
