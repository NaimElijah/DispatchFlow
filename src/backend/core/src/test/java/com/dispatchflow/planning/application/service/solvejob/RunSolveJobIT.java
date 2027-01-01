package com.dispatchflow.planning.application.service.solvejob;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.fleet.application.service.FleetDesk;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.order.OrderDesk;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.StraightLineTravelTimes;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenedPlan;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link RunSolveJob#runNext} as the context wires it, end to end on PostgreSQL: the claim's
 * transaction, the assembler's read-only ones at READ COMMITTED and REPEATABLE READ on a pool
 * pinned to READ COMMITTED, the stand-ins and the tests' travel times (ADR-187). Fleet's {@code
 * FleetFacts} reads the depot, vehicles, drivers and roster each test stores through the API's use
 * cases ({@link FleetDesk}, #210); Customers &amp; Orders' {@code OrdersForDate} reads the orders
 * each test places on its own date the same way ({@link OrderDesk}, #211), and the tests' travel
 * times build the matrix, so the step runs the whole solve and reaches the optimizer. Every
 * integration test keeps the optimizer unavailable, at a closed loopback port ({@link
 * IntegrationTest#NO_OPTIMIZER}, #198), so the call fails as <em>optimizer unavailable</em>: the
 * step ends the job with that reason and commits {@code SolveFailed}, without throwing (FR-65,
 * ADR-051). The job succeeds only once a reachable optimizer answers it. A date with no orders
 * would end the job as {@code NO_ORDERS} instead.
 *
 * <p>It ends every unfinished daily job before and after, as {@code RunSolveJobChangeIT} does, so it
 * claims its own job in the shared database. The fleet register is one record the register's tests
 * empty, and a fill reads every driver record, which the driver tests share, so before each test it
 * empties the register and deletes every driver record, as the driver tests do.
 */
@IntegrationTest
class RunSolveJobIT {

    /** Within a year, as an order's date must be (BR-141), and on no other test's day. */
    private static final LocalDate DATE = DaysAhead.of(110);

    /** The day after {@link #DATE}, for the test that reads the job's request, which opens its own plan. */
    private static final LocalDate NEXT_DATE = DaysAhead.of(111);

    /** The day after {@link #NEXT_DATE}, for the test that reads the job's fleet. */
    private static final LocalDate FLEET_DATE = DaysAhead.of(112);

    /** The day after {@link #FLEET_DATE}, for the test that solves twice over the same locations. */
    private static final LocalDate MATRIX_DATE = DaysAhead.of(113);

    /** The seeded Driver accounts the tests roster. */
    private static final AccountId DRIVER = TestActors.of("driver-2").account();

    private static final AccountId OTHER_DRIVER = TestActors.of("driver-3").account();

    /** Where the tests' depot stands, in Be'er Sheva, inside the service area. */
    private static final GeoPoint DEPOT_AT = GeoPoint.of(31.2518, 34.7913);

    /** Points in Be'er Sheva, beside the depot, inside the service area. */
    private static final List<GeoPoint> POINTS =
            List.of(GeoPoint.of(31.2530, 34.7880), GeoPoint.of(31.2495, 34.7925), GeoPoint.of(31.2560, 34.7960));

    @Autowired
    private OpenPlan openPlan;

    @Autowired
    private RequestSolve requestSolve;

    @Autowired
    private RunSolveJob runSolveJob;

    @Autowired
    private SolveRequestAssembler assembler;

    @Autowired
    private RegisterCustomer registerCustomer;

    @Autowired
    private PlaceCustomerLocation placeCustomerLocation;

    @Autowired
    private PlaceOrder placeOrder;

    @Autowired
    private AddDepot addDepot;

    @Autowired
    private AddVehicle addVehicle;

    @Autowired
    private RegisterDriver registerDriver;

    @Autowired
    private FillDayRoster fillDayRoster;

    @Autowired
    private FleetQueries fleetQueries;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private StoredMatrices storedMatrices;

    @Autowired
    private StraightLineTravelTimes travelTimes;

    @Autowired
    private Transactions transactions;

    @Autowired
    private RecordedEvents events;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void emptyTheDailyLaneAndTheFleetFirst() {
        endEveryUnfinishedDailyJob();
        events.clear();
        owner.sql("DELETE FROM fleet.vehicle").update();
        owner.sql("DELETE FROM fleet.depot").update();
        owner.sql("DELETE FROM fleet.fleet_register").update();
        owner.sql("DELETE FROM fleet.driver_weekly_shift").update();
        owner.sql("DELETE FROM fleet.driver").update();
    }

    @AfterEach
    void leaveTheDailyLaneEmpty() {
        endEveryUnfinishedDailyJob();
    }

    @Test
    void
            GivenAQueuedJobAndAnUnreachableOptimizer_WhenRunNext_ThenItFailsAsOptimizerUnavailableAndItsEventIsCommitted() {
        rosterTwoVehiclesOn(DATE);
        placeOrdersOn(DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        CallContext call = CallContext.serverStep("runSolveJob", "7f1c0de5a11ce5b0b5e55e1f00000009");

        boolean ran = runSolveJob.runNext(Lane.DAILY, call);

        assertThat(ran).isTrue();
        SolveJob.Phase phase =
                transactions.inTransaction(() -> jobs.find(job).orElseThrow().phase());
        assertThat(phase)
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason())
                                .isEqualTo(SolveFailureReason.OPTIMIZER_UNAVAILABLE));
        assertThat(events.committed())
                .filteredOn(SolveFailed.class::isInstance)
                .map(SolveFailed.class::cast)
                .singleElement()
                .satisfies(failed -> {
                    assertThat(failed.job()).isEqualTo(job);
                    assertThat(failed.plan()).isEqualTo(opened.plan());
                    assertThat(failed.lane()).isEqualTo(Lane.DAILY);
                    assertThat(failed.reason()).isEqualTo(SolveFailureReason.OPTIMIZER_UNAVAILABLE);
                });
    }

    @Test
    void GivenOrdersPlacedThroughTheApi_WhenASolveJobReadsOrdersForDate_ThenItGetsEveryOne() {
        List<OrderId> placed = placeOrdersOn(NEXT_DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), NEXT_DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());

        ProblemFacts facts = assembler
                .assembleDailySolveRequest(DeliveryDate.of(NEXT_DATE), job)
                .facts();

        assertThat(facts.orders()).extracting(ProblemFacts.Order::order).containsExactlyInAnyOrderElementsOf(placed);
        assertThat(facts.orders()).allSatisfy(order -> {
            assertThat(order.location()).isPresent();
            assertThat(order.isOutsideServiceArea()).isFalse();
            assertThat(order.window())
                    .isEqualTo(TimeWindow.on(DeliveryDate.of(NEXT_DATE), LocalTime.of(8, 0), LocalTime.of(18, 0)));
            assertThat(order.serviceTime()).isEqualTo(Duration.ofMinutes(5));
            assertThat(order.leaveAtDoor()).isFalse();
        });
        assertThat(facts.orders())
                .extracting(order -> order.location().orElseThrow())
                .containsExactlyInAnyOrderElementsOf(POINTS);
    }

    @Test
    void GivenARosterInTheDatabase_WhenASolveJobReadsFleetFacts_ThenItGetsItsDrivers() {
        Fleet fleet = rosterTwoVehiclesOn(FLEET_DATE);
        placeOrdersOn(FLEET_DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), FLEET_DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());

        ProblemFacts facts = assembler
                .assembleDailySolveRequest(DeliveryDate.of(FLEET_DATE), job)
                .facts();

        TimeWindow shift = TimeWindow.on(DeliveryDate.of(FLEET_DATE), FleetDesk.SHIFT_START, FleetDesk.SHIFT_END);
        assertThat(facts.drivers())
                .containsExactly(
                        new ProblemFacts.Driver(DRIVER, shift, Optional.of(fleet.van())),
                        new ProblemFacts.Driver(OTHER_DRIVER, shift, Optional.of(fleet.otherVan())));
        assertThat(facts.vehicles())
                .extracting(ProblemFacts.Vehicle::vehicle)
                .containsExactly(fleet.van(), fleet.otherVan());
        assertThat(facts.vehicles())
                .allSatisfy(vehicle -> assertThat(vehicle.startDepot()).isEqualTo(fleet.depot()));
        assertThat(facts.depots()).singleElement().satisfies(depot -> {
            assertThat(depot.depot()).isEqualTo(fleet.depot());
            assertThat(depot.location()).contains(DEPOT_AT);
        });
    }

    /**
     * The second request over the same locations reuses the matrix the first stored, so the road
     * network is asked once (ADR-052). The optimizer is unreachable in every integration test, so no
     * job here succeeds: the test stores the first request's matrix itself, as a succeeded job's end
     * does ({@code RunSolveJobChange.endDailyJob}).
     */
    @Test
    void GivenTwoSolvesOverTheSameLocations_WhenTheirRequestsAreBuilt_ThenTravelTimesIsCalledOnce() {
        rosterTwoVehiclesOn(MATRIX_DATE);
        placeOrdersOn(MATRIX_DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), MATRIX_DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        int askedBefore = travelTimes.asked().size();
        TravelMatrix first = assembler
                .assembleDailySolveRequest(DeliveryDate.of(MATRIX_DATE), job)
                .facts()
                .matrix();
        transactions.inTransaction(() -> storedMatrices.store(opened.plan(), job, first));

        TravelMatrix second = assembler
                .assembleDailySolveRequest(DeliveryDate.of(MATRIX_DATE), job)
                .facts()
                .matrix();

        assertThat(travelTimes.asked()).hasSize(askedBefore + 1);
        assertThat(second).isEqualTo(first);
    }

    /** The depot and the two vehicles {@link #rosterTwoVehiclesOn} stores. */
    private record Fleet(DepotId depot, VehicleId van, VehicleId otherVan) {}

    /**
     * Stores a depot and two vehicles, registers {@link #DRIVER} and {@link #OTHER_DRIVER} with one
     * vehicle each by default, and fills the date's roster from those defaults.
     */
    private Fleet rosterTwoVehiclesOn(LocalDate date) {
        FleetDesk desk = new FleetDesk(addDepot, addVehicle, registerDriver, fillDayRoster, fleetQueries);
        DepotId depot = desk.addDepotAt(DEPOT_AT);
        VehicleId van = desk.addVehicleAt("Van 1", "1111111", depot);
        VehicleId otherVan = desk.addVehicleAt("Van 2", "2222222", depot);
        desk.registerDriverWithVehicle(DRIVER, van);
        desk.registerDriverWithVehicle(OTHER_DRIVER, otherVan);
        assertThat(desk.fillRoster(date).fillResult().filledDrivers()).containsExactly(DRIVER, OTHER_DRIVER);
        return new Fleet(depot, van, otherVan);
    }

    /** One order for each of three customers, each placed by hand at one of {@link #POINTS}. */
    private List<OrderId> placeOrdersOn(LocalDate date) {
        OrderDesk desk = new OrderDesk(registerCustomer, placeCustomerLocation, placeOrder);
        return POINTS.stream()
                .map(point -> {
                    CustomerId customer = desk.registerCustomerAt("RunSolveJobIT " + date, point);
                    return desk.placeOrder(customer, date);
                })
                .toList();
    }

    private void endEveryUnfinishedDailyJob() {
        owner.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'INTERRUPTED', ended_at = requested_at,
                    claimed_at = NULL, search_started_at = NULL, version = version + 1
                WHERE lane = 'DAILY' AND phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING')
                """).update();
    }
}
