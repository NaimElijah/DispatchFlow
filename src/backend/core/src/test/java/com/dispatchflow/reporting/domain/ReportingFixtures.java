package com.dispatchflow.reporting.domain;

import com.dispatchflow.reporting.domain.baseline.Distance;
import com.dispatchflow.reporting.domain.baseline.DriverHours;
import com.dispatchflow.reporting.domain.baseline.PlannedFigures;
import com.dispatchflow.reporting.domain.baseline.Withdrawal;
import com.dispatchflow.reporting.domain.baseline.WithdrawalCause;
import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The values Reporting's tests share. The day is Sunday 13 June 2027, when Israel is at UTC+3, so
 * the 10:00 to 12:00 window is 07:00Z to 09:00Z. The window's ends are also written as instant
 * literals, so no expected value comes from the code under test.
 */
public final class ReportingFixtures {

    /** The delivery date, 13 June 2027. */
    public static final DeliveryDate DAY = DeliveryDate.of(LocalDate.of(2027, 6, 13));

    /** 10:00 to 12:00 on {@link #DAY}. */
    public static final TimeWindow WINDOW = TimeWindow.on(DAY, LocalTime.of(10, 0), LocalTime.of(12, 0));

    /** The instant {@link #WINDOW} opens. */
    public static final Instant WINDOW_START = Instant.parse("2027-06-13T07:00:00Z");

    /** The instant {@link #WINDOW} ends. */
    public static final Instant WINDOW_END = Instant.parse("2027-06-13T09:00:00Z");

    /** The plan whose baseline the tests compute. */
    public static final PlanId PLAN = PlanId.of(UUID.fromString("0190a5e2-0000-7000-a000-000000000001"));

    /** The first order. */
    public static final OrderId ORDER_A = orderId(1);

    /** The second order. */
    public static final OrderId ORDER_B = orderId(2);

    /** The third order. */
    public static final OrderId ORDER_C = orderId(3);

    /** The fourth order, the one a revision adds. */
    public static final OrderId ORDER_D = orderId(4);

    /** The first stop. */
    public static final StopId STOP_A = stopId(1);

    /** The second stop. */
    public static final StopId STOP_B = stopId(2);

    /** The third stop. */
    public static final StopId STOP_C = stopId(3);

    /** The fourth stop. */
    public static final StopId STOP_D = stopId(4);

    /** The first vehicle. */
    public static final VehicleId VEHICLE_1 = vehicleId(1);

    /** The second vehicle. */
    public static final VehicleId VEHICLE_2 = vehicleId(2);

    /** The third vehicle. */
    public static final VehicleId VEHICLE_3 = vehicleId(3);

    /** Vehicle 1, marked unavailable mid-route: the baseline leaves it out (FR-271). */
    public static final Withdrawal UNAVAILABLE_1 = new Withdrawal(VEHICLE_1, WithdrawalCause.VEHICLE_UNAVAILABLE);

    /** Vehicle 2, whose driver's shift ran out: the baseline gives it its whole shift (FR-271). */
    public static final Withdrawal SHIFT_RAN_OUT_2 = new Withdrawal(VEHICLE_2, WithdrawalCause.SHIFT_RAN_OUT);

    /** The plan: A at 11:00, B a second after its window, C dropped; one of three on time. */
    public static final PlannedFigures PLAN_FIGURES = new PlannedFigures(
            Distance.of(84_250),
            DriverHours.of(Duration.ofMinutes(390)),
            PlannedOrders.of(List.of(
                    servedOrder(ORDER_A, 39_600),
                    servedOrder(ORDER_B, 43_201),
                    new PlannedOrder(ORDER_C, WINDOW, new PlannedService.Dropped()))));

    /** The baseline: A at 10:30, B at 11:59:59, C at 12:00; three of three on time. */
    public static final PlannedFigures BASELINE_FIGURES = new PlannedFigures(
            Distance.of(97_600),
            DriverHours.of(Duration.ofMinutes(435)),
            PlannedOrders.of(
                    List.of(servedOrder(ORDER_A, 37_800), servedOrder(ORDER_B, 43_199), servedOrder(ORDER_C, 43_200))));

    /** A recomputed baseline after a withdrawal: A and B on time, C dropped. */
    public static final PlannedFigures RECOMPUTED_FIGURES = new PlannedFigures(
            Distance.of(91_000),
            DriverHours.of(Duration.ofMinutes(400)),
            PlannedOrders.of(List.of(
                    servedOrder(ORDER_A, 36_000),
                    servedOrder(ORDER_B, 40_000),
                    new PlannedOrder(ORDER_C, WINDOW, new PlannedService.Dropped()))));

    /** The plan after a revision added D: A and D on time, B late, C dropped; two of four on time. */
    public static final PlannedFigures PLAN_WITH_ADDED_ORDER = new PlannedFigures(
            Distance.of(88_000),
            DriverHours.of(Duration.ofMinutes(400)),
            PlannedOrders.of(List.of(
                    servedOrder(ORDER_A, 39_600),
                    servedOrder(ORDER_B, 43_201),
                    new PlannedOrder(ORDER_C, WINDOW, new PlannedService.Dropped()),
                    servedOrder(ORDER_D, 40_000))));

    /** The baseline solved again on the same four orders: all four on time. */
    public static final PlannedFigures BASELINE_WITH_ADDED_ORDER = new PlannedFigures(
            Distance.of(99_500),
            DriverHours.of(Duration.ofMinutes(450)),
            PlannedOrders.of(List.of(
                    servedOrder(ORDER_A, 37_800),
                    servedOrder(ORDER_B, 43_199),
                    servedOrder(ORDER_C, 43_200),
                    servedOrder(ORDER_D, 41_000))));

    private ReportingFixtures() {}

    /** An order in {@link #WINDOW}, planned to start this many seconds into {@link #DAY}. */
    public static PlannedOrder servedOrder(OrderId order, long startSeconds) {
        return new PlannedOrder(order, WINDOW, new PlannedService.Served(DaySeconds.of(DAY, startSeconds)));
    }

    /** A delivered stop with a hard window, reached then and delivered two minutes later. */
    public static StopResult deliveredStopReachedAt(StopId stop, OrderId order, Instant arrivedAt) {
        return new StopResult(
                stop,
                order,
                WINDOW,
                false,
                Optional.of(arrivedAt),
                new StopOutcome.Delivered(arrivedAt.plusSeconds(120)));
    }

    /** A delivered leave-at-door stop, reached then and delivered two minutes later. */
    public static StopResult deliveredDoorStopReachedAt(StopId stop, OrderId order, Instant arrivedAt) {
        return new StopResult(
                stop,
                order,
                WINDOW,
                true,
                Optional.of(arrivedAt),
                new StopOutcome.Delivered(arrivedAt.plusSeconds(120)));
    }

    /** A failed stop, reached as {@link #WINDOW} opens. */
    public static StopResult failedStop(StopId stop, OrderId order) {
        return new StopResult(stop, order, WINDOW, false, Optional.of(WINDOW_START), new StopOutcome.Failed());
    }

    /** A stop with neither an arrival nor an outcome. */
    public static StopResult notReportedStop(StopId stop, OrderId order) {
        return new StopResult(stop, order, WINDOW, false, Optional.empty(), new StopOutcome.NotReported());
    }

    private static OrderId orderId(int n) {
        return OrderId.of(UUID.fromString("0190a5e2-0000-7000-b000-00000000000" + n));
    }

    private static StopId stopId(int n) {
        return StopId.of(UUID.fromString("0190a5e2-0000-7000-c000-00000000000" + n));
    }

    private static VehicleId vehicleId(int n) {
        return VehicleId.of(UUID.fromString("0190a5e2-0000-7000-d000-00000000000" + n));
    }
}
