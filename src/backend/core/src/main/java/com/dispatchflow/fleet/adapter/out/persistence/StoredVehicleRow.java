package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.shared.VehicleId;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One vehicle's columns, selected by path for the register read (ADR-178 decision 4): the ID, the
 * {@link VehicleDetails} embeddable record, and the retirement time, read by their paths without
 * loading the {@code Vehicle} aggregate entity. {@link #toRow()} turns it into the screen's {@link
 * VehicleRow}.
 *
 * @param id the vehicle's ID
 * @param details its name, plate, capacity and depots
 * @param retiredAt when it was retired, or {@code null} while it is active
 */
record StoredVehicleRow(
        UUID id, VehicleDetails details, @Nullable Instant retiredAt) {

    /** The vehicle as the register screen shows it; a null retirement reads as active. */
    VehicleRow toRow() {
        return new VehicleRow(VehicleId.of(id), details, retiredAt == null);
    }
}
