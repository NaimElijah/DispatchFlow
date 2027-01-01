package com.dispatchflow.planning.domain.plan;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.basis.ChangesSinceBasis;
import com.dispatchflow.planning.domain.basis.VehicleAsSolved;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.reconciliation.LateFact;
import com.dispatchflow.planning.domain.solution.Evaluation;
import com.dispatchflow.planning.domain.solution.ObjectiveTerms;
import com.dispatchflow.planning.domain.solution.ReoptimizationResult;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.RouteTimes;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.SolvedRoute;
import com.dispatchflow.planning.domain.solution.SolvedStop;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.StopTiming;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.domain.solution.VehicleWithdrawal;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.WithdrawalCause;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.AsSaved;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.FreshIds;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Test data for Planning: fixed IDs and times, and the builders of a plan ({@link #aPlan()}) and a
 * solve job ({@link #aJob()}). Every state is reached through the aggregates' own commands, then
 * saved in memory by {@link AsSaved#saveInMemory}, unless a plan's builder is given other {@link
 * Saves}, so each test starts with no pending events.
 */
public final class PlanningFixtures {

    static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2027, 6, 15));
    static final LocalDate TODAY = DATE.value();
    static final LocalDate TOMORROW = TODAY.plusDays(1);
    static final LocalDate YESTERDAY = TODAY.minusDays(1);
    static final Instant NOW = Instant.parse("2027-06-15T04:00:00Z");
    static final Instant LATER = NOW.plusSeconds(60);

    static final PlanId PLAN = PlanId.of(uuid(1));
    static final PlanId OTHER_PLAN = PlanId.of(uuid(2));
    static final JobId JOB = JobId.of(uuid(10));
    static final JobId SECOND_JOB = JobId.of(uuid(11));
    static final ProposalId PROPOSAL = ProposalId.of(uuid(20));
    static final AccountId DISPATCHER = AccountId.of(uuid(30));

    /** The first test vehicle's ID. */
    public static final VehicleId V1 = VehicleId.of(uuid(101));
    /** The second test vehicle's ID. */
    public static final VehicleId V2 = VehicleId.of(uuid(102));
    /** The third test vehicle's ID. */
    public static final VehicleId V3 = VehicleId.of(uuid(103));
    /** The first test driver's ID. */
    public static final AccountId D1 = AccountId.of(uuid(201));
    /** The second test driver's ID. */
    public static final AccountId D2 = AccountId.of(uuid(202));

    static final AccountId D3 = AccountId.of(uuid(203));
    /** The first test order's ID. */
    public static final OrderId O1 = OrderId.of(uuid(301));
    /** The second test order's ID. */
    public static final OrderId O2 = OrderId.of(uuid(302));
    /** The third test order's ID. */
    public static final OrderId O3 = OrderId.of(uuid(303));

    static final OrderId O4 = OrderId.of(uuid(304));
    static final OrderId O5 = OrderId.of(uuid(305));
    static final OrderId O6 = OrderId.of(uuid(306));
    static final Attempt FIRST = Attempt.FIRST;

    private static final long KEY_PREFIX = 0x0190a5e27c3b7defL;
    private static final long FRESH_BASE = 10_000;
    private static final int FRESH_COUNT = 215;

    /** Keeps a plan between two of its builder's commands as a save in memory, on the same instance. */
    private static final Saves IN_MEMORY = new Saves() {
        @Override
        public Plan add(Plan opened) {
            return saveInMemory(opened);
        }

        @Override
        public Plan changeAndSave(Plan plan, Consumer<Plan> command) {
            command.accept(plan);
            return saveInMemory(plan);
        }
    };

    private PlanningFixtures() {}

    /** Returns the fixed test UUID numbered {@code n}. */
    public static UUID uuid(long n) {
        return new UUID(KEY_PREFIX, n);
    }

    static FreshIds freshIds(long from) {
        return freshIds(KEY_PREFIX, from);
    }

    private static FreshIds freshIds(long prefix, long from) {
        return FreshIds.of(IntStream.range(0, FRESH_COUNT)
                .mapToObj(i -> new UUID(prefix, FRESH_BASE + from + i))
                .toList());
    }

    /** A solve's time on {@link #DATE}, which may pass its end. */
    public static SolveTime solveTime(long seconds) {
        return SolveTime.of(DATE, seconds);
    }

    /** A time that must lie in {@link #DATE}, such as a drop fact's limit. */
    public static DaySeconds daySeconds(long seconds) {
        return DaySeconds.of(DATE, seconds);
    }

    static StopPlan stopPlan(long arrival) {
        return new StopPlan(
                StopTimes.of(solveTime(arrival), solveTime(arrival), solveTime(arrival + 300)),
                TravelLeg.of(Duration.ofSeconds(600), 5_000));
    }

    /**
     * Returns times for a route that leaves 25,200 seconds into {@code DATE} and returns at {@code
     * returnsAt}, with a last leg of 10 minutes and 5 km.
     */
    public static Optional<RoutePlan> routePlan(long returnsAt) {
        return Optional.of(
                new RoutePlan(solveTime(25_200), solveTime(returnsAt), TravelLeg.of(Duration.ofSeconds(600), 5_000)));
    }

    /** A solved route; one with no stops is not driven, so the validator gives it no times. */
    public static SolvedRoute solvedRoute(VehicleId vehicle, AccountId driver, OrderId... orders) {
        List<SolvedStop> stops = new ArrayList<>();
        for (int i = 0; i < orders.length; i++) {
            stops.add(new SolvedStop(orders[i], FIRST, stopPlan(28_800 + 1_200L * i)));
        }
        return new SolvedRoute(vehicle, driver, orders.length == 0 ? Optional.empty() : routePlan(50_000), stops);
    }

    static DroppedOrder dropped(OrderId order, DropReason reason) {
        return new DroppedOrder(order, FIRST, reason);
    }

    /** The standard result: V1/D1 serves O1, O2; V2/D2 serves O3; O4 is displaced and O5 has no location. */
    static ValidatedSolution standardSolution() {
        return ValidatedSolution.of(ValidationReport.of(
                List.of(),
                List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)),
                List.of(dropped(O4, new DropReason.Displaced()), dropped(O5, new DropReason.MissingLocation())),
                List.of()));
    }

    /**
     * A daily solve's objective with a different value in each term, so a term read from the wrong
     * column shows.
     */
    public static ObjectiveTerms anObjective() {
        return new ObjectiveTerms(
                Duration.ofSeconds(7_200),
                Duration.ofSeconds(3_600),
                Duration.ofSeconds(900),
                Duration.ofSeconds(600),
                Duration.ofSeconds(120),
                Duration.ofSeconds(60),
                Duration.ofSeconds(30));
    }

    /** The stats of a search that reached 1,234 iterations in 45 seconds. */
    public static SolveStats someStats() {
        return new SolveStats(
                "ortools 9.15.6755",
                Optional.of(new SolveStats.Reached(SolveStats.Counted.ITERATIONS, 1_234)),
                Duration.ofMillis(45_250));
    }

    /**
     * The stats of a search that returned nothing, so they have no count to replay it by: a failed
     * answer's.
     */
    public static SolveStats statsWithoutAReachedCount() {
        return new SolveStats("ortools 9.15.6755", Optional.empty(), Duration.ofMillis(45_250));
    }

    static LaneCapacity roomIn(Lane lane) {
        return LaneCapacity.readUnderLock(lane, List.of(), List.of());
    }

    /** Returns a violation of the rule with this code on a route. */
    public static Violation violation(String rule, RouteId route) {
        return Violation.onRoute(RuleCode.of(rule), route);
    }

    static PlanDescription.RouteDescription routeOf(Plan plan, VehicleId vehicle) {
        return PlanDescription.of(plan).routes().stream()
                .filter(route ->
                        route.vehicle().equals(vehicle) && route.withdrawal().isEmpty())
                .findFirst()
                .orElseThrow();
    }

    /** Returns the ID of the vehicle's route that isn't withdrawn; fails when it has none. */
    public static RouteId routeId(Plan plan, VehicleId vehicle) {
        return routeOf(plan, vehicle).id();
    }

    /** Returns the ID of the order's first stop on the plan's routes; fails when it has none. */
    public static StopId stopId(Plan plan, OrderId order) {
        return PlanDescription.of(plan).routes().stream()
                .flatMap(route -> route.stops().stream())
                .filter(stop -> stop.order().equals(order))
                .map(PlanDescription.StopDescription::id)
                .findFirst()
                .orElseThrow();
    }

    static List<OrderId> ordersOn(Plan plan, VehicleId vehicle) {
        return routeOf(plan, vehicle).stops().stream()
                .map(PlanDescription.StopDescription::order)
                .toList();
    }

    /** Starts building a plan in the state the caller asks for. */
    public static PlanBuilder aPlan() {
        return new PlanBuilder();
    }

    static JobBuilder aJob() {
        return new JobBuilder();
    }

    /** Starts an evaluation that describes the plan as it is, at its current version. */
    public static EvaluationBuilder evaluationOf(Plan plan) {
        return new EvaluationBuilder(plan.version(), plan.layout());
    }

    /** An evaluation of the layout one of the plan's queries returned, as the use case asks for it. */
    static EvaluationBuilder evaluationOf(Plan plan, PlanLayout after) {
        return new EvaluationBuilder(plan.version(), after);
    }

    /**
     * How a builder keeps a plan between two of its commands: saved in memory on the same
     * instance, or through a repository, as a persistence integration test does.
     */
    public interface Saves {

        /**
         * Saves a plan never saved.
         *
         * @param opened the plan as {@code Plan.open} returned it
         * @return the plan as it loads again
         */
        Plan add(Plan opened);

        /**
         * Runs one command on a saved plan, and saves it.
         *
         * @param plan the plan as it last loaded
         * @param command the command, given the plan to change
         * @return the plan as it loads again
         */
        Plan changeAndSave(Plan plan, Consumer<Plan> command);
    }

    /**
     * Builds a plan in a named state, through its own commands. By default it keys the plan on
     * {@link #PLAN} and {@link #DATE} and keeps it in memory between commands.
     */
    public static final class PlanBuilder {

        private ValidatedSolution solution = standardSolution();
        private long keys = KEY_PREFIX;
        private DeliveryDate date = DATE;
        private Saves saves = IN_MEMORY;

        /**
         * Solves the plan as the given solution, in place of the standard one.
         *
         * @param newSolution the solution its first solve applies
         * @return this builder
         */
        public PlanBuilder solvedAs(ValidatedSolution newSolution) {
            this.solution = newSolution;
            return this;
        }

        /**
         * Keys the plan, its new routes and stops and its late stop on a prefix of its own, and opens
         * it for a date of its own, as tests that share one database need.
         *
         * @param keyPrefix the most significant bits of the plan's ID and of the IDs of its new
         *     routes, stops and re-optimization; the daily jobs {@code JOB} and {@code SECOND_JOB}
         *     keep theirs
         * @param onDate the plan's date, which is also the date its commands take as today, except
         *     completing and abandoning it, which take the day after
         * @return this builder
         */
        public PlanBuilder keyed(long keyPrefix, DeliveryDate onDate) {
            this.keys = keyPrefix;
            this.date = onDate;
            return this;
        }

        /**
         * Keeps the plan between commands through the given saves.
         *
         * @param through how the plan is saved and loaded again
         * @return this builder
         */
        public PlanBuilder savedBy(Saves through) {
            this.saves = through;
            return this;
        }

        /** Builds a plan as just opened, a draft. */
        public Plan draft() {
            return saves.add(Plan.open(PlanId.of(key(1)), date, PlansOnDate.none(), today(), NOW));
        }

        /** Builds a plan waiting for the daily solve {@code JOB}. */
        public Plan solving() {
            return saves.changeAndSave(
                    draft(),
                    plan -> plan.requestSolve(
                            JOB,
                            SolverName.OR_TOOLS,
                            SolveLimit.DEFAULT_DAILY,
                            Seed.of(7),
                            roomIn(Lane.DAILY),
                            today(),
                            NOW));
        }

        /** Builds a ready plan: a solving one with the builder's solution applied. */
        public Plan ready() {
            return saves.changeAndSave(
                    solving(),
                    plan -> plan.applySolveResult(succeededJob(plan.id(), JOB, solution), freshIds(keys, 0), NOW));
        }

        /** Ready, then solving again: a failed solve returns it to ready. */
        public Plan solvingAgain() {
            return saves.changeAndSave(
                    ready(),
                    plan -> plan.requestSolve(
                            SECOND_JOB,
                            SolverName.OR_TOOLS,
                            SolveLimit.DEFAULT_DAILY,
                            Seed.of(8),
                            roomIn(Lane.DAILY),
                            today(),
                            LATER));
        }

        /**
         * Ready with a pin, a lock, an open violation, three edits to undo and one to redo: O5 is
         * pinned to V1, O1 moved to the front of V2 with BR-03 there, V1 locked, and O4's pin undone.
         */
        public Plan readyEdited() {
            Plan ready = ready();
            RouteId v1 = routeId(ready, V1);
            RouteId v2 = routeId(ready, V2);
            StopId o1 = stopId(ready, O1);
            Violation late = violation("BR-03", v2);
            Plan pinned = saves.changeAndSave(
                    ready,
                    plan -> plan.pin(
                            O5, new PinTarget.ToVehicle(V1), evaluationOf(plan).build(), today()));
            Plan moved = saves.changeAndSave(
                    pinned,
                    plan -> plan.moveStop(
                            o1,
                            v2,
                            0,
                            evaluationOf(plan)
                                    .moving(o1, v2, 0)
                                    .withViolation(late)
                                    .build(),
                            today()));
            Plan locked = saves.changeAndSave(moved, plan -> plan.lockRoute(v1, RouteLock.WHOLE_ROUTE, today()));
            Plan pinnedTwice = saves.changeAndSave(
                    locked,
                    plan -> plan.pin(
                            O4,
                            new PinTarget.ToVehicle(V2),
                            evaluationOf(plan).withViolation(late).build(),
                            today()));
            return saves.changeAndSave(
                    pinnedTwice,
                    plan -> plan.undo(evaluationOf(plan).withViolation(late).build(), today()));
        }

        /** Builds a plan published at revision 1. */
        public Plan published() {
            return saves.changeAndSave(ready(), plan -> plan.publish(checksFor(plan), DISPATCHER, today(), LATER));
        }

        /**
         * Published at revision 4: V1 withdrawn after O1, kept on its route (revision 2); O4 served
         * late on V2 from the drops (revision 3); V2 handed to D3 with a confirmed broken shift
         * (revision 4).
         */
        public Plan publishedWithFacts() {
            Plan withdrawn = saves.changeAndSave(published(), plan -> {
                SolveJob job = plan.requestReoptimization(
                        JobId.of(key(60)),
                        SolverName.OR_TOOLS,
                        Seed.of(1),
                        roomIn(Lane.REOPTIMIZATION),
                        today(),
                        LATER);
                job.claim(LATER);
                job.startSearch(LATER);
                ValidatedSolution reoptimized = ValidatedSolution.of(ValidationReport.of(
                        List.of(),
                        List.of(solvedRoute(V1, D1), solvedRoute(V2, D2, O3, O2)),
                        List.of(dropped(O4, new DropReason.Displaced()), dropped(O5, new DropReason.MissingLocation())),
                        List.of()));
                ReoptimizationProposal proposal = job.succeed(
                        ProposalId.of(key(61)),
                        reoptimizationResult(
                                reoptimized, new VehicleWithdrawal(V1, WithdrawalCause.VEHICLE_UNAVAILABLE)),
                        LATER);
                plan.accept(proposal, noChanges(V2), freshIds(keys, 700), DISPATCHER, today(), LATER);
            });
            RouteId v2 = routeId(withdrawn, V2);
            Plan late = saves.changeAndSave(
                    withdrawn,
                    plan -> plan.reconcileLateOutcome(new LateFact(StopId.of(key(62)), O4, FIRST, v2), LATER));
            return saves.changeAndSave(late, plan -> {
                Evaluation breaks = evaluationOf(plan)
                        .handingOver(v2, D3)
                        .withViolation(violation("BR-06", v2))
                        .returningAt(70_000)
                        .build();
                plan.handOver(v2, new NewDriver(D3, true, true), Optional.of(breaks), true, DISPATCHER, today(), LATER);
            });
        }

        /** Builds a completed plan: a published one, completed the next day. */
        public Plan completed() {
            return saves.changeAndSave(published(), plan -> plan.complete(tomorrow()));
        }

        /** Builds a cancelled plan: a published one, cancelled before any route started. */
        public Plan cancelled() {
            return saves.changeAndSave(published(), plan -> plan.cancel(StartedRoutes.none(), today(), LATER));
        }

        /** Builds an abandoned plan: a ready one, abandoned the next day. */
        public Plan abandoned() {
            return saves.changeAndSave(ready(), plan -> plan.abandon(tomorrow()));
        }

        /**
         * The date the plan's commands take as today: its own date, so none of them is refused as
         * past. Completing and abandoning it take the day after instead.
         *
         * @return the date
         */
        public LocalDate today() {
            return date.value();
        }

        private LocalDate tomorrow() {
            return today().plusDays(1);
        }

        private UUID key(long n) {
            return new UUID(keys, n);
        }
    }

    /** A daily job of {@link #PLAN} that succeeded with a solution. */
    static SolveJob succeededJob(JobId id, ValidatedSolution solution) {
        return succeededJob(PLAN, id, solution);
    }

    /** A daily job of a plan that succeeded with a solution. */
    private static SolveJob succeededJob(PlanId plan, JobId id, ValidatedSolution solution) {
        SolveJob job = SolveJob.queue(
                id,
                plan,
                Lane.DAILY,
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                Seed.of(7),
                Optional.empty(),
                roomIn(Lane.DAILY),
                NOW);
        job.claim(NOW);
        job.startSearch(NOW);
        job.succeed(solution, anObjective(), someStats(), NOW);
        return saveInMemory(job);
    }

    /** The checks under which a ready plan publishes: every route staffed, every order accounted for. */
    static PublishingChecks checksFor(Plan plan) {
        List<RouteStaffing> staffing = PlanDescription.of(plan).routes().stream()
                .map(route -> new RouteStaffing(route.vehicle(), route.driver(), true))
                .toList();
        Instant before = NOW.minusSeconds(3_600);
        List<DateOrder> orders = new ArrayList<>();
        PlanDescription.of(plan)
                .routes()
                .forEach(route -> route.stops()
                        .forEach(stop -> orders.add(new DateOrder(stop.order(), stop.attempt(), before, before))));
        PlanDescription.of(plan)
                .dropped()
                .forEach(drop -> orders.add(new DateOrder(drop.order(), drop.attempt(), before, before)));
        return new PublishingChecks(staffing, orders, evaluationOf(plan).build());
    }

    /** Builds a job in a named phase. */
    static final class JobBuilder {

        private Lane lane = Lane.DAILY;

        JobBuilder reoptimizing() {
            this.lane = Lane.REOPTIMIZATION;
            return this;
        }

        SolveJob queued() {
            SolveLimit limit = lane == Lane.DAILY ? SolveLimit.DEFAULT_DAILY : SolveLimit.REOPTIMIZATION;
            Optional<RevisionNo> basis = lane == Lane.DAILY ? Optional.empty() : Optional.of(RevisionNo.FIRST);
            return saveInMemory(
                    SolveJob.queue(JOB, PLAN, lane, SolverName.OR_TOOLS, limit, Seed.of(7), basis, roomIn(lane), NOW));
        }

        SolveJob buildingMatrix() {
            SolveJob job = queued();
            job.claim(NOW.plusSeconds(10));
            return saveInMemory(job);
        }

        SolveJob running() {
            SolveJob job = buildingMatrix();
            job.startSearch(NOW.plusSeconds(20));
            return saveInMemory(job);
        }

        SolveJob succeeded() {
            SolveJob job = running();
            if (lane == Lane.DAILY) {
                job.succeed(standardSolution(), anObjective(), someStats(), NOW.plusSeconds(60));
            } else {
                job.succeed(PROPOSAL, reoptimizationResult(standardSolution()), NOW.plusSeconds(60));
            }
            return saveInMemory(job);
        }

        SolveJob failed() {
            SolveJob job = running();
            job.fail(SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), NOW.plusSeconds(60));
            return saveInMemory(job);
        }
    }

    /** A vehicle of a numbered fleet, beyond the standard three. */
    static VehicleId fleetVehicleId(int n) {
        return VehicleId.of(uuid(5_000 + n));
    }

    /** The driver of {@link #fleetVehicleId} {@code n}. */
    static AccountId fleetDriverId(int n) {
        return AccountId.of(uuid(6_000 + n));
    }

    /**
     * A published plan whose first fifteen routes, those of fleet vehicles 1 to 15 at indexes 1 to
     * 15, a re-optimization withdrew, and a second one gave fleet vehicles 1 to {@code routedAgain}
     * new routes at the next indexes. It is at revision 3, and no route holds a stop.
     */
    static Plan fifteenWithdrawnAndRoutedAgain(int routedAgain) {
        List<SolvedRoute> fleet = IntStream.rangeClosed(1, 15)
                .mapToObj(n -> solvedRoute(fleetVehicleId(n), fleetDriverId(n)))
                .toList();
        Plan plan = aPlan().solvedAs(ValidatedSolution.of(ValidationReport.of(List.of(), fleet, List.of(), List.of())))
                .published();
        VehicleWithdrawal[] withdrawals = IntStream.rangeClosed(1, 15)
                .mapToObj(n -> new VehicleWithdrawal(fleetVehicleId(n), WithdrawalCause.SHIFT_RAN_OUT))
                .toArray(VehicleWithdrawal[]::new);
        plan.accept(proposalOn(plan, List.of(), withdrawals), noChanges(), freshIds(700), DISPATCHER, TODAY, LATER);
        saveInMemory(plan);
        VehicleId[] again = IntStream.rangeClosed(1, routedAgain)
                .mapToObj(PlanningFixtures::fleetVehicleId)
                .toArray(VehicleId[]::new);
        plan.accept(
                proposalOn(plan, fleet.subList(0, routedAgain)),
                noChanges(again),
                freshIds(800),
                DISPATCHER,
                TODAY,
                LATER);
        return saveInMemory(plan);
    }

    /**
     * A re-optimization of a published plan from its current revision, as its job leaves it, with no
     * drops.
     */
    static ReoptimizationProposal proposalOn(Plan plan, List<SolvedRoute> routes, VehicleWithdrawal... withdrawn) {
        SolveJob job = plan.requestReoptimization(
                JobId.of(uuid(14)), SolverName.OR_TOOLS, Seed.of(1), roomIn(Lane.REOPTIMIZATION), TODAY, LATER);
        job.claim(LATER);
        job.startSearch(LATER);
        ValidatedSolution solution = ValidatedSolution.of(ValidationReport.of(List.of(), routes, List.of(), List.of()));
        return job.succeed(PROPOSAL, reoptimizationResult(solution, withdrawn), LATER);
    }

    static ReoptimizationResult reoptimizationResult(ValidatedSolution solution, VehicleWithdrawal... withdrawn) {
        Duration none = Duration.ZERO;
        return new ReoptimizationResult(
                solution,
                LATER,
                List.of(withdrawn),
                new ObjectiveTerms(none, none, none, none, none, none, none),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

    static ChangesSinceBasis noChanges(VehicleId... meetingBr20) {
        return new ChangesSinceBasis(
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(meetingBr20).stream()
                        .map(vehicle -> new VehicleAsSolved(vehicle, true))
                        .toList());
    }

    /**
     * Builds an {@link Evaluation} that describes a plan as a change would leave it: starts from a
     * layout, the plan's or one its queries returned, and takes the same edit the plan will. Like the
     * validator, it gives a route with no stops no times (ADR-113).
     */
    public static final class EvaluationBuilder {

        private final Version version;
        private final Map<RouteId, List<StopId>> routes = new LinkedHashMap<>();
        private final Map<RouteId, VehicleId> vehicles = new LinkedHashMap<>();
        private final Map<RouteId, AccountId> drivers = new LinkedHashMap<>();
        private final List<Violation> violations = new ArrayList<>();
        private final Set<StopId> untimed = new HashSet<>();
        private long returnsAt = 50_000;

        EvaluationBuilder(Version version, PlanLayout layout) {
            this.version = version;
            layout.routes().forEach(route -> {
                routes.put(
                        route.route(),
                        new ArrayList<>(route.stops().stream()
                                .map(PlanLayout.LaidOutStop::stop)
                                .toList()));
                vehicles.put(route.route(), route.vehicle());
                drivers.put(route.route(), route.driver());
            });
        }

        /** The route as a hand-over leaves it: judged with its new driver. */
        public EvaluationBuilder handingOver(RouteId route, AccountId driver) {
            drivers.put(route, driver);
            return this;
        }

        /** Moves a stop to a position on a route, counted without the stop. */
        public EvaluationBuilder moving(StopId stop, RouteId to, int position) {
            removing(stop);
            routes.get(to).add(position, stop);
            return this;
        }

        /** Takes a stop off whichever route has it. */
        public EvaluationBuilder removing(StopId stop) {
            routes.values().forEach(stops -> stops.remove(stop));
            return this;
        }

        /** Adds a stop to a route at a position. */
        public EvaluationBuilder inserting(RouteId route, int position, StopId stop) {
            routes.get(route).add(position, stop);
            return this;
        }

        /** Adds a violation to what the validator found. */
        public EvaluationBuilder withViolation(Violation violation) {
            violations.add(violation);
            return this;
        }

        /**
         * Sets when every route with stops returns, in seconds into {@code DATE}, in place of
         * 50,000.
         */
        public EvaluationBuilder returningAt(long seconds) {
            this.returnsAt = seconds;
            return this;
        }

        /** The stop as the validator gives one it can't reach (BR-14): no times. */
        public EvaluationBuilder untimed(StopId stop) {
            untimed.add(stop);
            return this;
        }

        /**
         * Builds the evaluation: each stop gets times by its position unless marked {@link
         * #untimed}, and a route with no stops gets none.
         */
        public Evaluation build() {
            List<RouteTimes> times = new ArrayList<>();
            routes.forEach((route, stops) -> {
                List<StopTiming> timings = new ArrayList<>();
                for (int i = 0; i < stops.size(); i++) {
                    StopId stop = stops.get(i);
                    Optional<StopPlan> plan =
                            untimed.contains(stop) ? Optional.empty() : Optional.of(stopPlan(30_000 + 900L * i));
                    timings.add(new StopTiming(stop, plan));
                }
                Optional<RoutePlan> plan = stops.isEmpty() ? Optional.empty() : routePlan(returnsAt);
                times.add(new RouteTimes(route, vehicles.get(route), drivers.get(route), plan, timings));
            });
            return Evaluation.checked(version, violations, times);
        }

        /** Builds an evaluation saying the validator couldn't be reached, at the same version. */
        public Evaluation unavailable() {
            return Evaluation.unavailable(version);
        }
    }
}
