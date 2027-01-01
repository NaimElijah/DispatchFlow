package com.dispatchflow.planning.application.service;

import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.orders.application.api.ServiceAreaCheck;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.TravelRows;
import com.dispatchflow.planning.application.port.out.plan.EvaluationRequest;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.settings.PlanningSettingsRepository;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.application.spi.ExecutionFacts;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.plan.Pin;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanLayout;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.settings.PlanningSettings;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only transactions of {@link SolveRequestAssembler} (TS §2.1, DL §6.3, ADR-052, ADR-129).
 * They store nothing. Each kind of request has two:
 *
 * <ol>
 *   <li>a read of which locations its matrix must span, and whether the plan's stored matrix
 *       serves, before the assembler asks the road network;
 *   <li>a read of the facts the request carries, from Planning's own records and from the other
 *       modules' answers, which builds the request over the matrix the assembler fetched, or over
 *       the stored one.
 * </ol>
 *
 * <p>Only the daily solve's two reads are built.
 *
 * <p>The facts can change between the two reads: for one, an order can be added, moved or
 * cancelled. So each build takes the {@link MatrixNeed} its matrix was fetched for. It refuses with
 * {@code StaleVersion} when the facts it reads now need a location the {@code MatrixNeed} lacks, or
 * when the stored matrix it was to reuse is gone, and the caller reads the locations again. A
 * location the {@code MatrixNeed} holds but the facts no longer use costs nothing.
 */
@Transactional(readOnly = true)
public class SolveRequestAssemblerChange {

    private static final String JOB_KIND = SolveJob.class.getSimpleName();
    private static final String PLAN_KIND = Plan.class.getSimpleName();

    private final PlanRepository plans;
    private final SolveJobRepository jobs;
    private final PlanningSettingsRepository settings;
    private final SolveConfiguration configuration;
    private final StoredMatrices storedMatrices;
    private final FleetFacts fleetFacts;
    private final OrdersForDate ordersForDate;
    private final ServiceAreaCheck serviceArea;
    private final ExecutionFacts executionFacts;

    /**
     * Creates the transaction.
     *
     * @param plans where plans are kept, for the pins, locks and routes a request carries
     * @param jobs where solve jobs are kept, for each job's solver, limit, seed and plan
     * @param settings the planning settings, for the travel model (FR-321, FR-227, FR-21, FR-67)
     * @param configuration the configured rates and break flag (BR-115, BR-120, FR-81, ADR-121)
     * @param storedMatrices each plan's stored matrix (ADR-052)
     * @param fleetFacts Fleet's register and roster
     * @param ordersForDate Customers &amp; Orders' orders of a date
     * @param serviceArea Customers &amp; Orders' service area, for each position's flag (ADR-050)
     * @param executionFacts Live Operations' facts about the plan's own routes and stops, for a
     *     re-optimization
     */
    public SolveRequestAssemblerChange(
            PlanRepository plans,
            SolveJobRepository jobs,
            PlanningSettingsRepository settings,
            SolveConfiguration configuration,
            StoredMatrices storedMatrices,
            FleetFacts fleetFacts,
            OrdersForDate ordersForDate,
            ServiceAreaCheck serviceArea,
            ExecutionFacts executionFacts) {
        this.plans = plans;
        this.jobs = jobs;
        this.settings = settings;
        this.configuration = configuration;
        this.storedMatrices = storedMatrices;
        this.fleetFacts = fleetFacts;
        this.ordersForDate = ordersForDate;
        this.serviceArea = serviceArea;
        this.executionFacts = executionFacts;
    }

    /**
     * Reads which locations the daily solve's matrix must span, and whether the plan's stored matrix
     * was built over exactly those, found by the list's hash (ADR-052).
     *
     * <p>The locations are the depots of the request's vehicles, in the register's order, then the
     * orders' places, in the order of their IDs, each place once: the same facts give the same list,
     * so its hash finds the stored matrix again (ADR-052). An order or a depot with no place adds
     * nothing to the list.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @return the locations, and whether the stored matrix serves; no positions
     * @throws NotFound when no job has the ID, or the job's plan is gone
     * @throws NoOrdersToSolve when the date has no uncancelled order, so no matrix is asked for
     */
    public MatrixNeed dailyMatrixNeed(DeliveryDate date, JobId job) {
        DailyFacts day = readDailyFacts(date, job);
        boolean storedServes =
                storedMatrices.findMatching(day.plan().id(), day.locations()).isPresent();
        return new MatrixNeed(day.locations(), storedServes, List.of());
    }

    /**
     * Reads which locations the re-optimization's matrix must span, whether the plan's stored matrix
     * has every one, and each vehicle's latest position up to {@code factsAt}, for the position rows
     * (ADR-050, ADR-052, ADR-121).
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @param factsAt the time the facts are gathered at (BR-25)
     * @return the locations, whether the stored matrix serves, and the positions
     * @throws NotFound when no job has the ID
     */
    public MatrixNeed reoptimizationMatrixNeed(DeliveryDate date, JobId job, Instant factsAt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Reads which locations an evaluation of the layout must span, and whether the plan's stored
     * matrix has every one, such as a late order's (ADR-121).
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param layout the plan as it is, or as a change would leave it
     * @return the locations, and whether the stored matrix serves; no positions
     * @throws NotFound when the date has no uncancelled plan
     */
    public MatrixNeed evaluationMatrixNeed(DeliveryDate date, PlanLayout layout) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Reads the daily solve's facts and builds its request (FR-15, FR-19, FR-20, FR-91, FR-146,
     * NFR-13, BR-120, FR-81).
     *
     * <p>Its reads must agree, so it reads at REPEATABLE READ (ADR-179): the date's orders, Fleet's
     * register and roster, the plan's pins and drops, and the settings come from one moment, so a
     * vehicle, its driver, its depot and the orders it may serve are the same day's (ADR-179 decision
     * 6). Fleet's and Customers &amp; Orders' services join this transaction and read the same
     * snapshot.
     *
     * <p>It sends the plan's pins and its dispatcher's drops only for the orders it sends, a drop
     * only at the order's current attempt, and no locks until {@code LockRoute} is built. A driver's
     * vehicle is sent only when that vehicle is: a vehicle left out, inactive or marked unavailable,
     * is named by no driver.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @param need what {@link #dailyMatrixNeed} read, which the matrix spans
     * @param newMatrix the matrix {@code TravelTimes.between} gave, or empty to build over the plan's
     *     stored matrix when that was built over the same locations (ADR-052)
     * @return the request
     * @throws NotFound when no job has the ID, or the job's plan is gone
     * @throws NoOrdersToSolve when the date lost its last order since the need was read
     * @throws StaleVersion when the facts read now need a location {@code need} doesn't hold, or the
     *     stored matrix it was to reuse is gone
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SolveRequest assembleDailySolveRequest(
            DeliveryDate date, JobId job, MatrixNeed need, Optional<TravelMatrix> newMatrix) {
        DailyFacts day = readDailyFacts(date, job);
        if (!need.locations().containsAll(day.locations())) {
            throw new StaleVersion(JOB_KIND, job.value());
        }
        TravelMatrix matrix = newMatrix
                .or(() -> storedMatrices.findMatching(day.plan().id(), need.locations()))
                .orElseThrow(() -> new StaleVersion(JOB_KIND, job.value()));
        PlanningSettings current = settings.getCurrent();
        SolveConfiguration.Values configured = configuration.values();
        ProblemFacts.TravelModel travel = new ProblemFacts.TravelModel(
                current.travelBuckets(),
                current.buffer(),
                current.fixedVehicleCost(),
                current.departureAllowance(),
                configured.doorWindowRate(),
                configured.breaksReserved());
        ProblemFacts facts =
                new ProblemFacts(date, day.orders(), day.depots(), day.vehicles(), day.drivers(), travel, matrix);
        PlanLayout layout = day.plan().layout();
        Set<OrderId> sent = day.orders().stream().map(ProblemFacts.Order::order).collect(Collectors.toSet());
        Set<DroppedKey> sentAttempts = day.orders().stream()
                .map(order -> new DroppedKey(order.order(), order.attempt()))
                .collect(Collectors.toSet());
        List<Pin> pins =
                layout.pins().stream().filter(pin -> sent.contains(pin.order())).toList();
        List<OrderId> removedByDispatcher = layout.dropped().stream()
                .filter(drop -> drop.reason() instanceof DropReason.RemovedByDispatcher)
                .filter(drop -> sentAttempts.contains(new DroppedKey(drop.order(), drop.attempt())))
                .map(DroppedOrder::order)
                .toList();
        SolveJob solveJob = day.job();
        return new SolveRequest(
                job,
                solveJob.plan(),
                solveJob.solver(),
                solveJob.limit(),
                solveJob.seed(),
                facts,
                pins,
                removedByDispatcher,
                List.of());
    }

    /**
     * Reads the re-optimization's facts up to {@code factsAt} and builds its request (FR-35, FR-394,
     * BR-115, BR-120, ADR-050, ADR-052).
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @param factsAt the time the facts are gathered at, which becomes the proposal's fact time
     *     (BR-25)
     * @param need what {@link #reoptimizationMatrixNeed} read, which the matrix spans
     * @param newMatrix the matrix {@code TravelTimes.between} gave over the new list of locations, or
     *     empty to build over the plan's stored matrix when that has every location (ADR-121)
     * @param positionRows the rows {@code TravelTimes.from} gave from each vehicle's latest position
     * @return the request
     * @throws NotFound when no job has the ID
     * @throws StaleVersion when the facts read now need a location {@code need} doesn't hold
     */
    public ReoptimizationRequest assembleReoptimizationRequest(
            DeliveryDate date,
            JobId job,
            Instant factsAt,
            MatrixNeed need,
            Optional<TravelMatrix> newMatrix,
            TravelRows positionRows) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Reads the date's facts now and builds the request to evaluate a layout of the date's plan
     * (FR-23, FR-233, BR-21, FR-395, BR-120, FR-81).
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param layout the plan as it is, or as a change would leave it
     * @param planVersion the version the layout was read from
     * @param need what {@link #evaluationMatrixNeed} read, which the matrix spans
     * @param newMatrix the matrix {@code TravelTimes.between} gave over the new list of locations, or
     *     empty to build over the plan's stored matrix when that has every location (ADR-121)
     * @return the request
     * @throws NotFound when the date has no uncancelled plan
     * @throws StaleVersion when the facts read now need a location {@code need} doesn't hold, or the
     *     stored matrix it was to build over is gone
     */
    public EvaluationRequest assembleEvaluationRequest(
            DeliveryDate date,
            PlanLayout layout,
            Version planVersion,
            MatrixNeed need,
            Optional<TravelMatrix> newMatrix) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Reads a daily solve's facts: its job and plan, the date's orders in the order of their IDs, and
     * the vehicles rostered to an available driver, active and not marked unavailable, with their
     * depots and the available drivers (ADR-105). {@code FleetFacts.getRosterOn} gives only active
     * drivers (ADR-062).
     */
    private DailyFacts readDailyFacts(DeliveryDate date, JobId job) {
        SolveJob solveJob = jobs.find(job).orElseThrow(() -> new NotFound(JOB_KIND, job.value()));
        Plan plan = plans.find(solveJob.plan())
                .orElseThrow(() -> new NotFound(PLAN_KIND, solveJob.plan().value()));
        List<OrderFact> orderFacts = ordersForDate.listUncancelledOn(date).stream()
                .sorted(Comparator.comparing((OrderFact fact) -> fact.order().value()))
                .toList();
        if (orderFacts.isEmpty()) {
            throw new NoOrdersToSolve();
        }
        RegisterFacts register = fleetFacts.getFleetRegister();
        RosterFacts roster = fleetFacts.getRosterOn(date);
        List<RosteredDriver> available =
                roster.drivers().stream().filter(RosteredDriver::isAvailable).toList();
        Set<VehicleId> drivenByTheAvailable =
                available.stream().flatMap(driver -> driver.vehicle().stream()).collect(Collectors.toSet());
        Set<VehicleId> markedUnavailable = Set.copyOf(roster.unavailableVehicles());
        List<VehicleFact> sentVehicles = register.vehicles().stream()
                .filter(VehicleFact::isActive)
                .filter(vehicle -> !markedUnavailable.contains(vehicle.vehicle()))
                .filter(vehicle -> drivenByTheAvailable.contains(vehicle.vehicle()))
                .toList();
        Set<VehicleId> sentVehicleIds =
                sentVehicles.stream().map(VehicleFact::vehicle).collect(Collectors.toSet());
        Set<DepotId> usedDepots = new HashSet<>();
        sentVehicles.forEach(vehicle -> {
            usedDepots.add(vehicle.startDepot());
            usedDepots.add(vehicle.endDepot());
        });
        List<ProblemFacts.Depot> depots = register.depots().stream()
                .filter(depot -> usedDepots.contains(depot.depot()))
                .map(SolveRequestAssemblerChange::toDepot)
                .toList();
        List<ProblemFacts.Vehicle> vehicles = sentVehicles.stream()
                .map(vehicle -> new ProblemFacts.Vehicle(
                        vehicle.vehicle(),
                        vehicle.weightCapacity(),
                        vehicle.volumeCapacity(),
                        vehicle.startDepot(),
                        vehicle.endDepot()))
                .toList();
        List<ProblemFacts.Driver> drivers = available.stream()
                .map(driver -> new ProblemFacts.Driver(
                        driver.driver(), driver.shift(), driver.vehicle().filter(sentVehicleIds::contains)))
                .toList();
        List<ProblemFacts.Order> orders =
                orderFacts.stream().map(SolveRequestAssemblerChange::toOrder).toList();
        Set<GeoPoint> locations = new LinkedHashSet<>();
        depots.forEach(depot -> depot.location().ifPresent(locations::add));
        orders.forEach(order -> order.location().ifPresent(locations::add));
        return new DailyFacts(solveJob, plan, orders, depots, vehicles, drivers, List.copyOf(locations));
    }

    private static ProblemFacts.Depot toDepot(DepotFact depot) {
        return new ProblemFacts.Depot(
                depot.depot(),
                depot.location(),
                depot.hours().map(hours -> new ProblemFacts.Hours(hours.opens(), hours.closes())));
    }

    private static ProblemFacts.Order toOrder(OrderFact order) {
        return new ProblemFacts.Order(
                order.order(),
                order.attempt(),
                order.location(),
                order.isOutsideServiceArea(),
                order.window(),
                order.weight(),
                order.volume(),
                order.serviceTime(),
                order.priority(),
                order.leaveAtDoor());
    }

    /**
     * The facts of the day that each of a daily solve's two reads gathers, and the locations they
     * put in the matrix.
     *
     * @param job the claimed job
     * @param plan its plan
     * @param orders the date's orders, in the order of their IDs
     * @param depots the request's vehicles' depots
     * @param vehicles the request's vehicles
     * @param drivers the date's available drivers
     * @param locations the depots' places, then the orders', each once
     */
    private record DailyFacts(
            SolveJob job,
            Plan plan,
            List<ProblemFacts.Order> orders,
            List<ProblemFacts.Depot> depots,
            List<ProblemFacts.Vehicle> vehicles,
            List<ProblemFacts.Driver> drivers,
            List<GeoPoint> locations) {}

    /** An order at one attempt, as a dispatcher's drop names it. */
    private record DroppedKey(OrderId order, Attempt attempt) {}

    /**
     * What the road network must be asked before a request is built. The locations include
     * customers' places and the positions are vehicles' places, so it prints redacted.
     *
     * @param locations every location the request's matrix must span, depots included
     * @param canUseStoredMatrix whether the plan's stored matrix already spans them, so no new one
     *     is asked
     * @param positions each vehicle's latest position, the sources of a re-optimization's position
     *     rows; empty for a daily solve and an evaluation
     */
    public record MatrixNeed(List<GeoPoint> locations, boolean canUseStoredMatrix, List<GeoPoint> positions)
            implements PersonalData {

        /** Copies the lists. */
        public MatrixNeed {
            locations = List.copyOf(locations);
            positions = List.copyOf(positions);
        }

        /**
         * Returns a form that hides the places.
         *
         * @return {@code MatrixNeed[redacted]}
         */
        @Override
        public String toString() {
            return "MatrixNeed[redacted]";
        }
    }
}
