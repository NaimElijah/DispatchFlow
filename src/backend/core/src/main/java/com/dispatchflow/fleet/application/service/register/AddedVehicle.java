package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.util.Objects;

/**
 * The outcome of registering a vehicle: the new vehicle's ID, and the register's version once the
 * add was stored, which the answer's {@code ETag} carries (FR-05, BR-76).
 *
 * @param vehicle the new vehicle's ID
 * @param version the register's version after the add
 */
public record AddedVehicle(VehicleId vehicle, Version version) {

    /** Checks both parts are present. */
    public AddedVehicle {
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(version, "version");
    }
}
