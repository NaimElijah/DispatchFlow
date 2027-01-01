package com.dispatchflow.planning.domain.basis;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.VehicleId;
import java.util.List;

/**
 * What was recorded since a re-optimization proposal's basis, the plan revision and time it was
 * computed from. Accepting the proposal judges these records (BR-25, BR-82, ADR-056). Once
 * accepting is built, its use case gathers them before it calls {@code Plan.accept}. Plan revisions
 * since the basis are the plan's own, so they are not here.
 *
 * @param reportedStops stops with an accepted outcome or an arrival since the basis; a report held
 *     for the dispatcher doesn't count (BR-132, ADR-101)
 * @param cancelledOrders orders cancelled since the basis
 * @param changedOrders orders changed since the basis
 * @param changedVehicles vehicles changed in the fleet since the basis
 * @param changedDrivers drivers whose roster entry changed since the basis
 * @param vehiclesAsSolved whether each vehicle can still drive with the driver the proposal gives
 *     it (BR-20, BR-64); a vehicle the proposal keeps driving with no entry here counts as
 *     unavailable
 */
public record ChangesSinceBasis(
        List<StopId> reportedStops,
        List<OrderId> cancelledOrders,
        List<OrderId> changedOrders,
        List<VehicleId> changedVehicles,
        List<AccountId> changedDrivers,
        List<VehicleAsSolved> vehiclesAsSolved) {

    /** Copies the lists. */
    public ChangesSinceBasis {
        reportedStops = List.copyOf(reportedStops);
        cancelledOrders = List.copyOf(cancelledOrders);
        changedOrders = List.copyOf(changedOrders);
        changedVehicles = List.copyOf(changedVehicles);
        changedDrivers = List.copyOf(changedDrivers);
        vehiclesAsSolved = List.copyOf(vehiclesAsSolved);
    }
}
