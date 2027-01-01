package com.dispatchflow.planning.application.service.solvejob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.order.OrderDesk;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenedPlan;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The defect path of {@link RunSolveJob#runNext}, kept proven on PostgreSQL (ADR-187 decisions 5
 * and 9, architecture.md). When a claimed job stops on something the step doesn't name — here
 * {@code FleetFacts.getFleetRegister()} thrown while the assembler reads the facts — the step fails
 * the job as <em>interrupted</em> once the read has rolled back, commits {@code SolveFailed}, and
 * throws {@link SolveJobDefect} naming the job, its cause the thrown exception. {@code
 * RunSolveJobIT} covers the optimizer-unavailable path a stored fleet reaches; this one keeps the
 * interrupted path {@code RunSolveJobTest} proves only over fakes.
 *
 * <p>The mock replaces the one {@code FleetFacts} bean, the production {@code FleetFactsService},
 * by type: the test stand-in that was primary over it is gone (#210). {@code enforceOverride} fails
 * the start if no such bean exists, rather than letting the test pass on a mock nothing replaced. The test places an order on its date through the API's use cases ({@link OrderDesk}, #211), so
 * the assembler reads it through the real {@code OrdersForDate}, then reaches the throwing {@code
 * getFleetRegister()} ({@code SolveRequestAssemblerChange}); with no order it would end as {@code
 * NO_ORDERS} before asking the fleet.
 *
 * <p>The bean override gives this class a Spring context and a PostgreSQL container of its own, not
 * the one every other {@code *IT} shares: it is the one exception besides {@code
 * @TomcatIntegrationTest} ({@code src/test/CLAUDE.md}, {@link IntegrationTest}). So it needs no date
 * kept apart from another test's, though it still ends every unfinished daily job before and after.
 */
@IntegrationTest
class RunSolveJobDefectIT {

    /** Counted from today: an order's date is neither past nor more than a year ahead (BR-141). */
    private static final LocalDate DATE = DaysAhead.of(120);

    @MockitoBean(enforceOverride = true)
    private FleetFacts fleetFacts;

    @Autowired
    private OpenPlan openPlan;

    @Autowired
    private RequestSolve requestSolve;

    @Autowired
    private RunSolveJob runSolveJob;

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
    void GivenAClaimedJobWhoseFactsThrow_WhenRunNext_ThenItFailsAsInterruptedAndThrowsTheDefectNamingTheJob() {
        RuntimeException thrown = new IllegalStateException("the fleet facts are unavailable in this test");
        given(fleetFacts.getFleetRegister()).willThrow(thrown);
        OrderDesk desk = new OrderDesk(registerCustomer, placeCustomerLocation, placeOrder);
        desk.placeOrder(desk.registerCustomerAt("RunSolveJobDefectIT", GeoPoint.of(31.2530, 34.7880)), DATE);
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), DATE);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        CallContext call = CallContext.serverStep("runSolveJob", "7f1c0de5a11ce5b0b5e55e1f0000000a");

        assertThatThrownBy(() -> runSolveJob.runNext(Lane.DAILY, call))
                .isInstanceOfSatisfying(SolveJobDefect.class, defect -> {
                    assertThat(defect.job()).isEqualTo(job);
                    assertThat(defect.getCause()).isSameAs(thrown);
                    assertThat(defect.getSuppressed()).isEmpty();
                });

        SolveJob.Phase phase =
                transactions.inTransaction(() -> jobs.find(job).orElseThrow().phase());
        assertThat(phase)
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason()).isEqualTo(SolveFailureReason.INTERRUPTED));
        assertThat(events.committed())
                .filteredOn(SolveFailed.class::isInstance)
                .map(SolveFailed.class::cast)
                .singleElement()
                .satisfies(failed -> {
                    assertThat(failed.job()).isEqualTo(job);
                    assertThat(failed.plan()).isEqualTo(opened.plan());
                    assertThat(failed.lane()).isEqualTo(Lane.DAILY);
                    assertThat(failed.reason()).isEqualTo(SolveFailureReason.INTERRUPTED);
                });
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
