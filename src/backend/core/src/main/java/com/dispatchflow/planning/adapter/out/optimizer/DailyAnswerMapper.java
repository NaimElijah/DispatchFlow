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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Turns the optimization API's answer into a {@link DailyAnswer}, the anti-corruption layer's other
 * half (DL §13). It alone builds a {@link ValidationReport}, so only an answer the optimizer's
 * validator accepted becomes a {@link ValidatedSolution} (BR-15):
 *
 * <ul>
 *   <li>{@code SOLVED}: {@code Solved}, with its routes, drops and excluded vehicles, the objective's
 *       seven terms and the stats; a route with no stops has no plan (ADR-112);
 *   <li>{@code REJECTED}: {@code Failed} with {@link SolveFailure#rejected} and every violation, and
 *       the stats (BR-57);
 *   <li>{@code FAILED}: {@code Failed} with the reason of the same name, {@code SOLVER_FAILED} or
 *       {@code NO_SOLUTION_WITHIN_BUDGET}, never {@code VALIDATOR_REJECTED} (ADR-121), and the
 *       stats, which need no replay count (ADR-198).
 * </ul>
 *
 * <p>The stats of a solved or rejected answer must carry the count that replays the search
 * (ADR-198).
 *
 * <p>Every index turns back into the core's ID through {@link Positions}, and every time into
 * seconds of the request's date. It throws {@link UnknownAnswer} for an answer it can't map whole,
 * such as one with:
 *
 * <ul>
 *   <li>a kind, cause or reason it doesn't know;
 *   <li>an index outside the request;
 *   <li>a part missing, or one that contradicts another;
 *   <li>a value the domain refuses, such as a rule code that is no row ID, or one too large or too
 *       precise to hold.
 * </ul>
 */
final class DailyAnswerMapper {

    /** The decimal places from a second to a nanosecond, the finest a {@link Duration} keeps. */
    private static final int NANOSECOND_DIGITS = 9;

    /**
     * The most digits an answer's whole seconds may have. A duration is built from a {@code long}
     * of nanoseconds, which holds at most 9,223,372,036 seconds, a number of 10 digits.
     */
    private static final int MOST_WHOLE_SECOND_DIGITS = 10;

    /**
     * The most digits a violation's kilograms or litres may have before the point. They say by how
     * much a load passes a capacity. One order's weight or volume has at most 6 or 7 such digits,
     * so no day's load comes near 12.
     */
    private static final int MOST_WHOLE_QUANTITY_DIGITS = 12;

    /**
     * The most decimals a number of seconds, kilograms or litres may have. The check reads a
     * number's digits before anything expands it: one as short as {@code 1e30000000} would
     * otherwise take seconds to expand, and a larger exponent the core's memory, as {@code
     * Quantities} guards weights and volumes.
     */
    private static final int MOST_DECIMALS = 100;

    /** The longest solver version kept, far past any version an optimizer names itself with. */
    private static final int LONGEST_SOLVER_VERSION = 200;

    private DailyAnswerMapper() {}

    /**
     * Maps an answer.
     *
     * @param outcome the answer's outcome
     * @param positions what the request's positions stand for
     * @param date the request's date, which every time counts from
     * @return the core's answer
     * @throws UnknownAnswer when the answer can't be mapped whole, a solved answer among them that
     *     neither routes nor drops one of the request's orders (FR-18)
     */
    static DailyAnswer map(SolveOutcome outcome, Positions positions, DeliveryDate date) {
        try {
            return switch (outcome) {
                case Solved solved -> toDailyAnswer(solved, positions, date);
                case Rejected rejected -> toDailyAnswer(rejected, positions);
                case Failed failed -> toDailyAnswer(failed);
                default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "kind");
            };
        } catch (RuleViolation refused) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, refused.error().code());
        }
    }

    private static DailyAnswer toDailyAnswer(Solved solved, Positions positions, DeliveryDate date) {
        List<Route> answeredRoutes = requireListWithoutNulls(solved.getRoutes(), "routes");
        List<Drop> drops = requireListWithoutNulls(solved.getDrops(), "drops");
        requireEveryOrderOnce(answeredRoutes, drops, positions);
        List<SolvedRoute> routes = answeredRoutes.stream()
                .map(route -> toSolvedRoute(route, positions, date))
                .toList();
        List<DroppedOrder> dropped = drops.stream()
                .map(drop -> toDroppedOrder(drop, positions, date))
                .toList();
        List<ExcludedVehicle> excluded =
                requireListWithoutNulls(solved.getExcludedVehicles(), "excludedVehicles").stream()
                        .map(vehicle -> new ExcludedVehicle(
                                positions.requireVehicleAt(vehicle.getVehicleIndex()),
                                requireKnownConstant(ExclusionCause.values(), vehicle.getCause(), "cause")))
                        .toList();
        ValidatedSolution solution = ValidatedSolution.of(ValidationReport.of(List.of(), routes, dropped, excluded));
        return new DailyAnswer.Solved(
                solution,
                toObjectiveTerms(requirePresent(solved.getCost(), "cost")),
                toReplayableStats(solved.getStats()));
    }

    /**
     * Checks that every order the answer routes or drops is one of the request's, and that none of
     * the request's is left out, since the contract's drops list every order no route serves
     * (FR-18). An order left out would be missing from the plan, and the dispatcher never told. An
     * order listed twice is the domain's to refuse.
     */
    private static void requireEveryOrderOnce(List<Route> routes, List<Drop> drops, Positions positions) {
        Set<Integer> accounted = new HashSet<>();
        for (Route route : routes) {
            for (Stop stop : requireListWithoutNulls(route.getStops(), "stops")) {
                accounted.add(requirePresent(stop.getOrderIndex(), "orderIndex"));
            }
        }
        for (Drop drop : drops) {
            accounted.add(requirePresent(drop.getOrderIndex(), "orderIndex"));
        }
        for (Integer index : accounted) {
            positions.requireOrderAt(index);
        }
        if (accounted.size() != positions.orders().size()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "drops");
        }
    }

    private static DailyAnswer toDailyAnswer(Rejected rejected, Positions positions) {
        List<Violation> violations = requireListWithoutNulls(rejected.getViolations(), "violations").stream()
                .map(violation -> toViolation(violation, positions))
                .toList();
        if (violations.isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "violations");
        }
        return new DailyAnswer.Failed(
                SolveFailure.rejected(violations), Optional.of(toReplayableStats(rejected.getStats())));
    }

    private static DailyAnswer toDailyAnswer(Failed failed) {
        SolveFailureReason reason = switch (requirePresent(failed.getFailureReason(), "failureReason")) {
            case "SOLVER_FAILED" -> SolveFailureReason.SOLVER_FAILED;
            case "NO_SOLUTION_WITHIN_BUDGET" -> SolveFailureReason.NO_SOLUTION_WITHIN_BUDGET;
            default -> throw UnknownAnswer.unknownValue(failed.getFailureReason());
        };
        return new DailyAnswer.Failed(SolveFailure.of(reason), Optional.of(toSolveStats(failed.getStats())));
    }

    /** A route, with a plan exactly when it has stops, as the contract sends it (ADR-112). */
    private static SolvedRoute toSolvedRoute(Route route, Positions positions, DeliveryDate date) {
        List<Stop> stops = requireListWithoutNulls(route.getStops(), "stops");
        List<SolvedStop> solvedStops = stops.stream()
                .map(stop -> {
                    Positions.OrderAt order = positions.requireOrderAt(stop.getOrderIndex());
                    StopTimes times = StopTimes.of(
                            toSolveTime(date, stop.getArrival(), "arrival"),
                            toSolveTime(date, stop.getStart(), "start"),
                            toSolveTime(date, stop.getDeparture(), "departure"));
                    return new SolvedStop(
                            order.order(),
                            order.attempt(),
                            new StopPlan(times, toTravelLeg(requirePresent(stop.getLegIn(), "legIn"))));
                })
                .toList();
        boolean timed = route.getLeavesAt() != null || route.getReturnsAt() != null || route.getLegToEnd() != null;
        if (timed == stops.isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "leavesAt");
        }
        Optional<RoutePlan> plan = stops.isEmpty()
                ? Optional.empty()
                : Optional.of(new RoutePlan(
                        toSolveTime(date, route.getLeavesAt(), "leavesAt"),
                        toSolveTime(date, route.getReturnsAt(), "returnsAt"),
                        toTravelLeg(requirePresent(route.getLegToEnd(), "legToEnd"))));
        return new SolvedRoute(
                positions.requireVehicleAt(route.getVehicleIndex()),
                positions.requireDriverAt(route.getDriverIndex()),
                plan,
                solvedStops);
    }

    private static DroppedOrder toDroppedOrder(Drop drop, Positions positions, DeliveryDate date) {
        Positions.OrderAt order = positions.requireOrderAt(drop.getOrderIndex());
        DropReason reason = switch (requirePresent(drop.getReason(), "reason")) {
            case DropMissingLocation missing -> new DropReason.MissingLocation();
            case DropNoVehicleAvailable none -> new DropReason.NoVehicleAvailable();
            case DropUnreachableLocation unreachable -> new DropReason.UnreachableLocation();
            case DropRemovedByDispatcher removed -> new DropReason.RemovedByDispatcher();
            case DropPinNotHonoured pin ->
                new DropReason.PinNotHonoured(
                        toPinTarget(requirePresent(pin.getPin(), "pin"), order, positions),
                        requirePresent(pin.getTargetOut(), "targetOut"));
            case DropCapacity capacity ->
                new DropReason.Capacity(
                        Weight.kilograms(requirePresent(capacity.getWeightKilograms(), "weightKilograms")),
                        Volume.litres(requirePresent(capacity.getVolumeLitres(), "volumeLitres")),
                        Weight.kilograms(requirePresent(
                                capacity.getLargestWeightCapacityKilograms(), "largestWeightCapacityKilograms")),
                        Volume.litres(requirePresent(
                                capacity.getLargestVolumeCapacityLitres(), "largestVolumeCapacityLitres")));
            case DropTimeWindow window ->
                new DropReason.TimeWindow(
                        DaySeconds.of(date, requirePresent(window.getWindowEnd(), "windowEnd")),
                        toSolveTime(date, window.getEarliestArrival(), "earliestArrival"));
            case DropShift shift ->
                new DropReason.Shift(
                        DaySeconds.of(date, requirePresent(shift.getLatestReturn(), "latestReturn")),
                        toSolveTime(date, shift.getEarliestReturn(), "earliestReturn"));
            case DropDepotHours hours ->
                new DropReason.DepotHours(
                        DaySeconds.of(date, requirePresent(hours.getDepotCloses(), "depotCloses")),
                        toSolveTime(date, hours.getEarliestReturn(), "earliestReturn"));
            case DropVehicleLimit limit -> new DropReason.VehicleLimit();
            case DropDisplaced displaced -> new DropReason.Displaced();
            default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "reason");
        };
        return new DroppedOrder(order.order(), order.attempt(), reason);
    }

    /**
     * Returns the target of the pin an order was dropped under. For a pin sent as {@code
     * TARGET_NOT_SENT}, that is the target the request held.
     */
    private static PinTarget toPinTarget(DroppedPin pin, Positions.OrderAt order, Positions positions) {
        return switch (pin) {
            case DroppedPinToVehicle toVehicle ->
                new PinTarget.ToVehicle(positions.requireVehicleAt(toVehicle.getVehicleIndex()));
            case DroppedPinToDriver toDriver ->
                new PinTarget.ToDriver(positions.requireDriverAt(toDriver.getDriverIndex()));
            case DroppedPinTargetNotSent notSent -> positions.requirePin(order.order());
            default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "pin");
        };
    }

    private static Violation toViolation(
            com.dispatchflow.shared.adapter.out.optimizer.model.Violation violation, Positions positions) {
        return new Violation(
                RuleCode.of(requirePresent(violation.getRule(), "rule")),
                // The solve's violations name no route: its routes have no IDs yet.
                Optional.empty(),
                Optional.ofNullable(violation.getOrderIndex())
                        .map(index -> positions.requireOrderAt(index).order()),
                Optional.ofNullable(violation.getVehicleIndex()).map(positions::requireVehicleAt),
                Optional.ofNullable(violation.getDriverIndex()).map(positions::requireDriverAt),
                Optional.ofNullable(violation.getSeconds()).map(Duration::ofSeconds),
                Optional.ofNullable(violation.getKilograms())
                        .map(kilograms -> requireFewEnoughDigits(kilograms, MOST_WHOLE_QUANTITY_DIGITS, "kilograms")),
                Optional.ofNullable(violation.getLitres())
                        .map(litres -> requireFewEnoughDigits(litres, MOST_WHOLE_QUANTITY_DIGITS, "litres")));
    }

    private static ObjectiveTerms toObjectiveTerms(Cost cost) {
        return new ObjectiveTerms(
                toDuration(cost.getTravel(), "travel"),
                toDuration(cost.getDrops(), "drops"),
                toDuration(cost.getDoorWindow(), "doorWindow"),
                toDuration(cost.getFixedVehicles(), "fixedVehicles"),
                toDuration(cost.getLateness(), "lateness"),
                toDuration(cost.getOrphanedStops(), "orphanedStops"),
                toDuration(cost.getMovedStops(), "movedStops"));
    }

    /** A solved or rejected answer's stats, which always carry the count that replays the search. */
    private static SolveStats toReplayableStats(
            com.dispatchflow.shared.adapter.out.optimizer.model.@Nullable SolveStats answered) {
        SolveStats stats = toSolveStats(answered);
        if (stats.reachedCount().isEmpty()) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, "reached");
        }
        return stats;
    }

    private static SolveStats toSolveStats(
            com.dispatchflow.shared.adapter.out.optimizer.model.@Nullable SolveStats answered) {
        com.dispatchflow.shared.adapter.out.optimizer.model.SolveStats stats = requirePresent(answered, "stats");
        @Nullable SolveStatsReached reached = stats.getReached();
        Optional<SolveStats.Reached> count = Optional.empty();
        if (reached != null) {
            count = Optional.of(
                    switch (reached) {
                        case IterationLimitUsed iterations ->
                            new SolveStats.Reached(
                                    SolveStats.Counted.ITERATIONS,
                                    requirePresent(iterations.getIterations(), "iterations"));
                        case SolutionLimitUsed solutions ->
                            new SolveStats.Reached(
                                    SolveStats.Counted.SOLUTIONS,
                                    requirePresent(solutions.getSolutions(), "solutions"));
                        default -> throw new UnknownAnswer(UnknownAnswer.UNKNOWN_VALUE, "reached");
                    });
        }
        String version = requirePresent(stats.getVersion(), "version");
        if (version.length() > LONGEST_SOLVER_VERSION) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, "version");
        }
        return new SolveStats(version, count, toDuration(stats.getSearchSeconds(), "searchSeconds"));
    }

    private static TravelLeg toTravelLeg(Leg leg) {
        return TravelLeg.of(
                Duration.ofSeconds(requirePresent(leg.getSeconds(), "seconds")),
                requirePresent(leg.getMetres(), "metres"));
    }

    private static SolveTime toSolveTime(DeliveryDate date, @Nullable Long seconds, String field) {
        return SolveTime.of(date, requirePresent(seconds, field));
    }

    /** Seconds, which may hold a fraction, as a duration to the nanosecond. */
    private static Duration toDuration(@Nullable BigDecimal seconds, String field) {
        BigDecimal nanos = requireFewEnoughDigits(requirePresent(seconds, field), MOST_WHOLE_SECOND_DIGITS, field)
                .movePointRight(NANOSECOND_DIGITS)
                .setScale(0, RoundingMode.HALF_EVEN);
        try {
            return Duration.ofNanos(nanos.longValueExact());
        } catch (ArithmeticException tooLong) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, field);
        }
    }

    /**
     * A number with at most the given whole digits and {@link #MOST_DECIMALS} decimals, read from its
     * precision and scale before anything expands it, in long arithmetic so no scale overflows.
     */
    private static BigDecimal requireFewEnoughDigits(BigDecimal value, int mostWholeDigits, String field) {
        long wholeDigits = (long) value.precision() - value.scale();
        if (wholeDigits > mostWholeDigits || value.scale() > MOST_DECIMALS) {
            throw new UnknownAnswer(UnknownAnswer.VALUE_REFUSED, field);
        }
        return value;
    }

    /** The constant of a closed list of the core's that the answer's code names. */
    private static <E extends Enum<E>> E requireKnownConstant(E[] constants, @Nullable String code, String field) {
        String named = requirePresent(code, field);
        return Arrays.stream(constants)
                .filter(constant -> constant.name().equals(named))
                .findFirst()
                .orElseThrow(() -> UnknownAnswer.unknownValue(named));
    }

    /**
     * A part the contract requires. The generated models don't refuse a missing one, so an answer
     * that lacks it would otherwise fail later, as a null.
     */
    private static <T> T requirePresent(@Nullable T value, String field) {
        if (value == null) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, field);
        }
        return value;
    }

    /** A list the contract requires, none of whose elements is null, which JSON may still send. */
    private static <T> List<T> requireListWithoutNulls(@Nullable List<T> list, String field) {
        List<T> elements = requirePresent(list, field);
        if (elements.stream().anyMatch(Objects::isNull)) {
            throw new UnknownAnswer(UnknownAnswer.MALFORMED, field);
        }
        return elements;
    }
}
