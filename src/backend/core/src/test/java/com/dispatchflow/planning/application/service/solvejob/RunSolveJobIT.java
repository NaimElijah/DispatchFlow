package com.dispatchflow.planning.application.service.solvejob;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.order.OrderDesk;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenedPlan;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.TimeWindow;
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
 * transaction, the assembler's read-only ones at READ COMMITTED and REPEATABLE READ on a pool pinned
 * to READ COMMITTED, the stand-ins and the tests' travel times (ADR-187). The seed stand-in serves
 * Fleet's facts in every integration test (#113); Customers &amp; Orders' {@code OrdersForDate}
 * reads the orders each test places on its own date through the API's use cases ({@link
 * OrderDesk}, #211), and the tests' travel times build the matrix, so the step runs the whole solve
 * and reaches the optimizer. Every integration test keeps the optimizer unavailable, at a closed
 * loopback port ({@link IntegrationTest#NO_OPTIMIZER}, #198), so the call fails as <em>optimizer
 * unavailable</em>: the step ends the job with that reason and commits {@code SolveFailed}, without
 * throwing (FR-65, ADR-051). The job succeeds only once a reachable optimizer answers it. A date with
 * no orders would end the job as {@code NO_ORDERS} instead. When #210 replaces the fleet's seed
 * stand-in with the real read, this test must store its own depot and roster too.
 *
 * <p>It ends every unfinished daily job before and after, as {@code RunSolveJobChangeIT} does, so it
 * claims its own job in the shared database.
 */
@IntegrationTest
class RunSolveJobIT {

    /** Within a year, as an order's date must be (BR-141), and on no other test's day. */
    private static final LocalDate DATE = DaysAhead.of(110);

    /** The day after {@link #DATE}, for the test that reads the job's request, which opens its own plan. */
    private static final LocalDate NEXT_DATE = DaysAhead.of(111);

    /** Points in Be'er Sheva, beside the seeded depot, inside the service area. */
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
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    private RecordedEvents events;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void emptyTheDailyLaneFirst() {
        endEveryUnfinishedDailyJob();
        events.clear();
    }

    @AfterEach
    void leaveTheDailyLaneEmpty() {
        endEveryUnfinishedDailyJob();
    }

    @Test
    void
            GivenAQueuedJobAndAnUnreachableOptimizer_WhenRunNext_ThenItFailsAsOptimizerUnavailableAndItsEventIsCommitted() {
        placeOrdersOn(DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        CallContext call = CallContext.serverStep("runSolveJob", "7f1c0de5a11ce5b0b5e55e1f00000009");

        boolean ran = runSolveJob.runNext(Lane.DAILY, call);

        assertThat(ran).isTrue();
        SolveJob.Phase phase =
                transactions.inTransaction(() -> jobs.get(job).orElseThrow().phase());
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

        ProblemFacts facts = assembler.daily(DeliveryDate.of(NEXT_DATE), job).facts();

        assertThat(facts.orders()).extracting(ProblemFacts.Order::order).containsExactlyInAnyOrderElementsOf(placed);
        assertThat(facts.orders()).allSatisfy(order -> {
            assertThat(order.location()).isPresent();
            assertThat(order.outsideServiceArea()).isFalse();
            assertThat(order.window())
                    .isEqualTo(TimeWindow.on(DeliveryDate.of(NEXT_DATE), LocalTime.of(8, 0), LocalTime.of(18, 0)));
            assertThat(order.serviceTime()).isEqualTo(Duration.ofMinutes(5));
            assertThat(order.leaveAtDoor()).isFalse();
        });
        assertThat(facts.orders())
                .extracting(order -> order.location().orElseThrow())
                .containsExactlyInAnyOrderElementsOf(POINTS);
    }

    /** One order for each of three customers, each placed by hand at one of {@link #POINTS}. */
    private List<OrderId> placeOrdersOn(LocalDate date) {
        OrderDesk desk = new OrderDesk(registerCustomer, placeCustomerLocation, placeOrder);
        return POINTS.stream()
                .map(point -> {
                    CustomerId customer = desk.customerAt("RunSolveJobIT " + date, point);
                    return desk.place(customer, date);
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
