package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.drop.ExclusionCause;
import com.dispatchflow.planning.domain.solution.ObjectiveTerms;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.SolvedRoute;
import com.dispatchflow.planning.domain.solution.SolvedStop;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.adapter.out.optimizer.model.Cost;
import com.dispatchflow.shared.adapter.out.optimizer.model.Drop;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropCapacity;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropDepotHours;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropDisplaced;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropMissingLocation;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropNoVehicleAvailable;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropPinNotHonoured;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropRemovedByDispatcher;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropShift;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropTimeWindow;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropUnreachableLocation;
import com.dispatchflow.shared.adapter.out.optimizer.model.DropVehicleLimit;
import com.dispatchflow.shared.adapter.out.optimizer.model.DroppedPin;
import com.dispatchflow.shared.adapter.out.optimizer.model.DroppedPinTargetNotSent;
import com.dispatchflow.shared.adapter.out.optimizer.model.DroppedPinToDriver;
import com.dispatchflow.shared.adapter.out.optimizer.model.DroppedPinToVehicle;
import com.dispatchflow.shared.adapter.out.optimizer.model.Failed;
import com.dispatchflow.shared.adapter.out.optimizer.model.IterationLimitUsed;
import com.dispatchflow.shared.adapter.out.optimizer.model.Leg;
import com.dispatchflow.shared.adapter.out.optimizer.model.Rejected;
import com.dispatchflow.shared.adapter.out.optimizer.model.Route;
import com.dispatchflow.shared.adapter.out.optimizer.model.SolutionLimitUsed;
import com.dispatchflow.shared.adapter.out.optimizer.model.SolveOutcome;
import com.dispatchflow.shared.adapter.out.optimizer.model.SolveStatsReached;
import com.dispatchflow.shared.adapter.out.optimizer.model.Solved;
import com.dispatchflow.shared.adapter.out.optimizer.model.Stop;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Turns the optimization API's answer into a {@link DailyAnswer}, the anti-corruption layer's other
 * half (DL §13, #156, #198). It alone builds a {@link ValidationReport}, so only an answer the
 * optimizer's validator accepted becomes a {@link ValidatedSolution} (BR-15):
 *
 * <ul>
 *   <li>{@code SOLVED}: {@code Solved}, with its routes, drops and excluded vehicles, the objective's
 *       seven terms and the stats; a route with no stops has no plan (#156 item 13);
 *   <li>{@code REJECTED}: {@code Failed} with {@link SolveFailure#rejected} and every violation, and
 *       the stats (BR-57);
 *   <li>{@code FAILED}: {@code Failed} with the reason of the same name, {@code SOLVER_FAILED} or
 *       {@code NO_SOLUTION_WITHIN_BUDGET}, never {@code VALIDATOR_REJECTED} (ADR-121), and the stats,
 *       which have no replay count (#156 item 21).
 * </ul>
 *
 * <p>Every index turns back into the core's ID through {@link Positions}, and every time into seconds
 * of the request's date. An answer it can't map whole, a kind, cause, reason or rule code it doesn't
 * know (#156 item 7), an index outside the request, a part the contract requires missing, or a value
 * the domain refuses, throws {@link UnknownAnswer}.
 */
final class DailyAnswerMapper {

    /** The answer's seconds, as {@link Duration}s keep them: to the nanosecond. */
    private static final int NANOSECOND_DIGITS = 9;

    private DailyAnswerMapper() {}

    /**
     * Maps an answer.
     *
     * @param outcome the answer's outcome
     * @param positions what the request's positions stand for
     * @param date the request's date, which every time counts from
     * @return the core's answer
     * @throws UnknownAnswer when the answer can't be mapped whole
     */
    static DailyAnswer map(SolveOutcome outcome, Positions positions, DeliveryDate date) {
        try {
            return switch (outcome) {
                case Solved solved -> solved(solved, positions, date);
                case Rejected rejected -> rejected(rejected, positions);
                case Failed failed -> failed(failed);
                default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "kind");
            };
        } catch (RuleViolation refused) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, refused.error().code());
        }
    }

    private static DailyAnswer solved(Solved solved, Positions positions, DeliveryDate date) {
        List<SolvedRoute> routes = present(solved.getRoutes(), "routes").stream()
                .map(route -> route(route, positions, date))
                .toList();
        List<DroppedOrder> dropped = present(solved.getDrops(), "drops").stream()
                .map(drop -> dropped(drop, positions, date))
                .toList();
        List<ExcludedVehicle> excluded = present(solved.getExcludedVehicles(), "excludedVehicles").stream()
                .map(vehicle -> new ExcludedVehicle(
                        positions.vehicle(vehicle.getVehicleIndex()),
                        known(ExclusionCause.values(), vehicle.getCause(), "cause")))
                .toList();
        ValidatedSolution solution = ValidatedSolution.of(ValidationReport.of(List.of(), routes, dropped, excluded));
        return new DailyAnswer.Solved(
                solution, objective(present(solved.getCost(), "cost")), replayableStats(solved.getStats()));
    }

    private static DailyAnswer rejected(Rejected rejected, Positions positions) {
        List<Violation> violations = present(rejected.getViolations(), "violations").stream()
                .map(violation -> violation(violation, positions))
                .toList();
        if (violations.isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "violations");
        }
        return new DailyAnswer.Failed(
                SolveFailure.rejected(violations), Optional.of(replayableStats(rejected.getStats())));
    }

    private static DailyAnswer failed(Failed failed) {
        SolveFailureReason reason = switch (present(failed.getFailureReason(), "failureReason")) {
            case "SOLVER_FAILED" -> SolveFailureReason.SOLVER_FAILED;
            case "NO_SOLUTION_WITHIN_BUDGET" -> SolveFailureReason.NO_SOLUTION_WITHIN_BUDGET;
            default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, failed.getFailureReason());
        };
        return new DailyAnswer.Failed(SolveFailure.of(reason), Optional.of(stats(failed.getStats())));
    }

    /** A route, with a plan exactly when it has stops, as the contract sends it (#156 item 13). */
    private static SolvedRoute route(Route route, Positions positions, DeliveryDate date) {
        List<Stop> stops = present(route.getStops(), "stops");
        List<SolvedStop> solvedStops = stops.stream()
                .map(stop -> {
                    Positions.OrderAt order = positions.order(stop.getOrderIndex());
                    StopTimes times = StopTimes.of(
                            time(date, stop.getArrival(), "arrival"),
                            time(date, stop.getStart(), "start"),
                            time(date, stop.getDeparture(), "departure"));
                    return new SolvedStop(
                            order.order(),
                            order.attempt(),
                            new StopPlan(times, leg(present(stop.getLegIn(), "legIn"))));
                })
                .toList();
        boolean timed = route.getLeavesAt() != null || route.getReturnsAt() != null || route.getLegToEnd() != null;
        if (timed == stops.isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "leavesAt");
        }
        Optional<RoutePlan> plan = stops.isEmpty()
                ? Optional.empty()
                : Optional.of(new RoutePlan(
                        time(date, route.getLeavesAt(), "leavesAt"),
                        time(date, route.getReturnsAt(), "returnsAt"),
                        leg(present(route.getLegToEnd(), "legToEnd"))));
        return new SolvedRoute(
                positions.vehicle(route.getVehicleIndex()),
                positions.driver(route.getDriverIndex()),
                plan,
                solvedStops);
    }

    private static DroppedOrder dropped(Drop drop, Positions positions, DeliveryDate date) {
        Positions.OrderAt order = positions.order(drop.getOrderIndex());
        DropReason reason = switch (present(drop.getReason(), "reason")) {
            case DropMissingLocation missing -> new DropReason.MissingLocation();
            case DropNoVehicleAvailable none -> new DropReason.NoVehicleAvailable();
            case DropUnreachableLocation unreachable -> new DropReason.UnreachableLocation();
            case DropRemovedByDispatcher removed -> new DropReason.RemovedByDispatcher();
            case DropPinNotHonoured pin ->
                new DropReason.PinNotHonoured(
                        pinTarget(present(pin.getPin(), "pin"), order, positions),
                        present(pin.getTargetOut(), "targetOut"));
            case DropCapacity capacity ->
                new DropReason.Capacity(
                        Weight.kilograms(present(capacity.getWeightKilograms(), "weightKilograms")),
                        Volume.litres(present(capacity.getVolumeLitres(), "volumeLitres")),
                        Weight.kilograms(present(
                                capacity.getLargestWeightCapacityKilograms(), "largestWeightCapacityKilograms")),
                        Volume.litres(
                                present(capacity.getLargestVolumeCapacityLitres(), "largestVolumeCapacityLitres")));
            case DropTimeWindow window ->
                new DropReason.TimeWindow(
                        DaySeconds.of(date, present(window.getWindowEnd(), "windowEnd")),
                        time(date, window.getEarliestArrival(), "earliestArrival"));
            case DropShift shift ->
                new DropReason.Shift(
                        DaySeconds.of(date, present(shift.getLatestReturn(), "latestReturn")),
                        time(date, shift.getEarliestReturn(), "earliestReturn"));
            case DropDepotHours hours ->
                new DropReason.DepotHours(
                        DaySeconds.of(date, present(hours.getDepotCloses(), "depotCloses")),
                        time(date, hours.getEarliestReturn(), "earliestReturn"));
            case DropVehicleLimit limit -> new DropReason.VehicleLimit();
            case DropDisplaced displaced -> new DropReason.Displaced();
            default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "reason");
        };
        return new DroppedOrder(order.order(), order.attempt(), reason);
    }

    /** The pin an order was dropped under; one sent as not sent takes the request's own target. */
    private static PinTarget pinTarget(DroppedPin pin, Positions.OrderAt order, Positions positions) {
        return switch (pin) {
            case DroppedPinToVehicle toVehicle ->
                new PinTarget.ToVehicle(positions.vehicle(toVehicle.getVehicleIndex()));
            case DroppedPinToDriver toDriver -> new PinTarget.ToDriver(positions.driver(toDriver.getDriverIndex()));
            case DroppedPinTargetNotSent notSent -> positions.pinOf(order.order());
            default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "pin");
        };
    }

    private static Violation violation(
            com.dispatchflow.shared.adapter.out.optimizer.model.Violation violation, Positions positions) {
        return new Violation(
                RuleCode.of(present(violation.getRule(), "rule")),
                // The solve's violations name no route: its routes have no IDs yet (#156 item 19).
                Optional.empty(),
                Optional.ofNullable(violation.getOrderIndex())
                        .map(index -> positions.order(index).order()),
                Optional.ofNullable(violation.getVehicleIndex()).map(positions::vehicle),
                Optional.ofNullable(violation.getDriverIndex()).map(positions::driver),
                Optional.ofNullable(violation.getSeconds()).map(Duration::ofSeconds),
                Optional.ofNullable(violation.getKilograms()),
                Optional.ofNullable(violation.getLitres()));
    }

    private static ObjectiveTerms objective(Cost cost) {
        return new ObjectiveTerms(
                duration(cost.getTravel(), "travel"),
                duration(cost.getDrops(), "drops"),
                duration(cost.getDoorWindow(), "doorWindow"),
                duration(cost.getFixedVehicles(), "fixedVehicles"),
                duration(cost.getLateness(), "lateness"),
                duration(cost.getOrphanedStops(), "orphanedStops"),
                duration(cost.getMovedStops(), "movedStops"));
    }

    /** A solved or rejected answer's stats, which always carry the count that replays the search. */
    private static SolveStats replayableStats(
            com.dispatchflow.shared.adapter.out.optimizer.model.@Nullable SolveStats answered) {
        SolveStats stats = stats(answered);
        if (stats.reached().isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "reached");
        }
        return stats;
    }

    private static SolveStats stats(com.dispatchflow.shared.adapter.out.optimizer.model.@Nullable SolveStats answered) {
        com.dispatchflow.shared.adapter.out.optimizer.model.SolveStats stats = present(answered, "stats");
        @Nullable SolveStatsReached reached = stats.getReached();
        Optional<SolveStats.Reached> count = Optional.empty();
        if (reached != null) {
            count = Optional.of(
                    switch (reached) {
                        case IterationLimitUsed iterations ->
                            new SolveStats.Reached(
                                    SolveStats.Counted.ITERATIONS, present(iterations.getIterations(), "iterations"));
                        case SolutionLimitUsed solutions ->
                            new SolveStats.Reached(
                                    SolveStats.Counted.SOLUTIONS, present(solutions.getSolutions(), "solutions"));
                        default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "reached");
                    });
        }
        return new SolveStats(
                present(stats.getVersion(), "version"), count, duration(stats.getSearchSeconds(), "searchSeconds"));
    }

    private static TravelLeg leg(Leg leg) {
        return TravelLeg.of(
                Duration.ofSeconds(present(leg.getSeconds(), "seconds")), present(leg.getMetres(), "metres"));
    }

    private static SolveTime time(DeliveryDate date, @Nullable Long seconds, String field) {
        return SolveTime.of(date, present(seconds, field));
    }

    /** Seconds, which may hold a fraction, as a duration to the nanosecond. */
    private static Duration duration(@Nullable BigDecimal seconds, String field) {
        BigDecimal nanos =
                present(seconds, field).movePointRight(NANOSECOND_DIGITS).setScale(0, RoundingMode.HALF_EVEN);
        try {
            return Duration.ofNanos(nanos.longValueExact());
        } catch (ArithmeticException tooLong) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, field);
        }
    }

    /** The constant of a closed list of the core's that the answer's code names. */
    private static <E extends Enum<E>> E known(E[] constants, @Nullable String code, String field) {
        String named = present(code, field);
        return Arrays.stream(constants)
                .filter(constant -> constant.name().equals(named))
                .findFirst()
                .orElseThrow(() -> new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, named));
    }

    /**
     * A part the contract requires. The generated models don't refuse a missing one, so an answer
     * that lacks it would otherwise fail later, as a null.
     */
    private static <T> T present(@Nullable T value, String field) {
        if (value == null) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, field);
        }
        return value;
    }
}
