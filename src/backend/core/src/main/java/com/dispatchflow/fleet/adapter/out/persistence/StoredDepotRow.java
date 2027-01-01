package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One depot's columns, selected by path for the register read (ADR-178 decision 4): the view never
 * loads the {@code Depot} entity, so each value — the ID, the converted {@link DepotName},
 * and the {@link GeoPoint} and {@link DepotHours} embeddable records, each {@code null} when empty —
 * is read by its path and rebuilt through its own mapping. {@link #toRow()} turns it into the
 * screen's {@link DepotRow}.
 *
 * @param id the depot's ID
 * @param name its name
 * @param location its location, or {@code null} when it has none
 * @param hours its opening hours, or {@code null} when it sets none
 * @param retiredAt when it was retired, or {@code null} while it is active
 */
record StoredDepotRow(
        UUID id,
        DepotName name,
        @Nullable GeoPoint location,
        @Nullable DepotHours hours,
        @Nullable Instant retiredAt) {

    /**
     * The depot as the register screen shows it: a null location or hours reads as empty, and a
     * null retirement time as active.
     */
    DepotRow toRow() {
        return new DepotRow(
                DepotId.of(id), name, Optional.ofNullable(location), Optional.ofNullable(hours), retiredAt == null);
    }
}
