package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.VehicleId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * What a succeeded re-optimization hands its job: the validated solution under the re-optimization
 * conventions (ADR-050), and the preview's facts (FR-36, FR-103, FR-334, BR-81). Once
 * re-optimization is built, the worker builds it from the optimizer's answer and the facts it
 * gathered.
 *
 * <p>The late stops, vehicles with no usable position, driver changes and goods hand-overs keep
 * IDs, attempts and durations only, until the optimizer's report settles their shape (ADR-101
 * point 41). Until then no domain type works out FR-36's per-driver changes or FR-334's goods
 * hand-overs (ADR-112).
 *
 * @param solution the validated routes and drops
 * @param factsAt when the facts it was computed from were gathered (BR-25)
 * @param vehicleWithdrawals the vehicles it withdraws mid-route (FR-267)
 * @param objective its objective, term by term (FR-103)
 * @param lateStops the stops it keeps past their window end (BR-107)
 * @param vehiclesWithoutUsablePosition the vehicles with no usable position (BR-81)
 * @param driverChanges what changes for each driver (FR-36)
 * @param ordersNeedingGoodsHandOver the moved stops and new orders whose goods need a hand-over
 *     (FR-334)
 */
public record ReoptimizationResult(
        ValidatedSolution solution,
        Instant factsAt,
        List<VehicleWithdrawal> vehicleWithdrawals,
        ObjectiveTerms objective,
        List<LateStop> lateStops,
        List<VehicleId> vehiclesWithoutUsablePosition,
        List<DriverChange> driverChanges,
        List<OrderId> ordersNeedingGoodsHandOver) {

    /** Checks every part is present, and copies the lists. */
    public ReoptimizationResult {
        Objects.requireNonNull(solution, "solution");
        Objects.requireNonNull(factsAt, "factsAt");
        vehicleWithdrawals = List.copyOf(vehicleWithdrawals);
        Objects.requireNonNull(objective, "objective");
        lateStops = List.copyOf(lateStops);
        vehiclesWithoutUsablePosition = List.copyOf(vehiclesWithoutUsablePosition);
        driverChanges = List.copyOf(driverChanges);
        ordersNeedingGoodsHandOver = List.copyOf(ordersNeedingGoodsHandOver);
    }
}
