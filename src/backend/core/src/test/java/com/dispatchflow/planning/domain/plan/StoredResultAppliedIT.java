package com.dispatchflow.planning.domain.plan;

import static com.dispatchflow.planning.domain.plan.PlanAssertions.assertPlanRefused;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.FIRST;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.LATER;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.NOW;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.TODAY;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.freshIds;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.roomIn;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routeId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.PlanningError.DriverAlreadyHasRoute;
import com.dispatchflow.planning.domain.PlanningError.OrderAlreadyInPlan;
import com.dispatchflow.planning.domain.PlanningError.RouteLocked;
import com.dispatchflow.planning.domain.PlanningError.VehicleAlreadyHasRoute;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.solution.SolvedRoute;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A plan's own checks on a stored result it is given (BR-07, BR-39, FR-147): {@code
 * Plan.applySolveResult} refuses a result that serves an order twice or gives a vehicle or a driver
 * two routes, and checks its locks first. {@code SolveJob.succeed} refuses such a result, so no
 * command reaches one and these are backstops for a check skipped upstream (ADR-112).
 *
 * <p>So each test stores a valid result through the job's commands and damages its rows with SQL
 * into the result the plan must refuse, as a bug or a since-changed rule would leave it; the job's
 * own load check accepts it, since it checks no plan's rules. Only the job's rows are damaged, so
 * the plan is built and saved in memory. It sits beside {@code Plan}, the type it tests, and each
 * test keys its own job, because the database is shared and never cleaned.
 */
@IntegrationTest
class StoredResultAppliedIT {

    private static final long JOB_PREFIX = 0x0190a5e2_6261_636bL;

    /** Far enough ahead that no other test's plan is on this date. */
    private static final DeliveryDate STORED_PLANS_DATE = DeliveryDate.of(LocalDate.of(9_500, 1, 1));

    @Autowired
    private PlanRepository plans;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Test
    void GivenAStoredResultServingAnOrderTwice_WhenApplied_ThenOrderAlreadyInPlan() {
        Plan draft = aPlan().draft();
        JobId job = storeSucceeded(draft, 1, List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2, O2)));
        assertThat(damage(job, "solve_job_stop", "order_id = '" + O1.value() + "'", "route_position = 1"))
                .isOne();
        SolveJob stored = load(job);
        Plan plan = saveInMemory(draft);

        assertPlanRefused(
                plan, () -> plan.applySolveResult(stored, freshIds(0), LATER), new OrderAlreadyInPlan(O1, FIRST));
    }

    @Test
    void GivenAStoredResultGivingAVehicleTwoRoutes_WhenApplied_ThenVehicleAlreadyHasRoute() {
        Plan draft = aPlan().draft();
        JobId job = storeSucceeded(draft, 2, List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2, O2)));
        assertThat(damage(job, "solve_job_route", "vehicle_id = '" + V1.value() + "'", "position = 1"))
                .isOne();
        SolveJob stored = load(job);
        Plan plan = saveInMemory(draft);

        assertPlanRefused(
                plan,
                () -> plan.applySolveResult(stored, freshIds(0), LATER),
                new VehicleAlreadyHasRoute(V1, RouteId.of(PlanningFixtures.uuid(10_000 + 1))));
    }

    @Test
    void GivenAStoredResultGivingADriverTwoRoutes_WhenApplied_ThenDriverAlreadyHasRoute() {
        Plan draft = aPlan().draft();
        JobId job = storeSucceeded(draft, 3, List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2, O2)));
        assertThat(damage(job, "solve_job_route", "driver_id = '" + D1.value() + "'", "position = 1"))
                .isOne();
        SolveJob stored = load(job);
        Plan plan = saveInMemory(draft);

        assertPlanRefused(
                plan,
                () -> plan.applySolveResult(stored, freshIds(0), LATER),
                new DriverAlreadyHasRoute(D1, RouteId.of(PlanningFixtures.uuid(10_000 + 1))));
    }

    @Test
    void
            GivenAStoredResultThatChangesALockedRouteAndServesAnOrderTwice_WhenApplied_ThenTheLockIsRefusedFirstAsRouteLocked() {
        Plan ready = aPlan().ready();
        RouteId v2 = routeId(ready, V2);
        ready.lockRoute(v2, RouteLock.WHOLE_ROUTE, TODAY);
        Plan locked = saveInMemory(ready);
        JobId job = storeSucceeded(locked, 4, List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2, O2, O3)));
        // The stored result changes the locked route anyway, so only the count shows the damage ran.
        assertThat(damage(
                        job,
                        "solve_job_stop",
                        "order_id = '" + O1.value() + "'",
                        "route_position = 1 AND stop_position = 0"))
                .isOne();
        SolveJob stored = load(job);
        Plan plan = saveInMemory(locked);

        assertPlanRefused(plan, () -> plan.applySolveResult(stored, freshIds(500), LATER), new RouteLocked(v2));
    }

    /**
     * The plan requests a daily solve, whose job succeeds with these routes, as its worker would leave
     * it, and is stored; the plan is then solving for it.
     */
    private JobId storeSucceeded(Plan plan, int n, List<SolvedRoute> routes) {
        JobId id = JobId.of(new UUID(JOB_PREFIX, n));
        SolveJob job = plan.requestSolve(
                id, SolverName.OR_TOOLS, SolveLimit.DEFAULT_DAILY, Seed.of(7), roomIn(Lane.DAILY), TODAY, NOW);
        job.claim(NOW);
        job.startSearch(NOW);
        job.succeed(
                ValidatedSolution.of(ValidationReport.of(List.of(), routes, List.of(), List.of())),
                PlanningFixtures.anObjective(),
                PlanningFixtures.someStats(),
                NOW);
        storeADraftOf(plan.id());
        transactions.inTransaction(() -> jobs.add(job));
        return id;
    }

    /**
     * Stores a draft under the plan's ID, unless an earlier test did. Planning's listener hears the
     * job's end, and fails on a plan that doesn't exist; a draft waits for no job, so the listener
     * leaves the job for the test to damage.
     */
    private void storeADraftOf(PlanId plan) {
        transactions.inTransaction(() -> {
            if (plans.find(plan).isEmpty()) {
                plans.add(Plan.open(plan, STORED_PLANS_DATE, PlansOnDate.none(), STORED_PLANS_DATE.value(), NOW));
            }
        });
    }

    /**
     * Sets columns of the job's rows in one of its result tables; every statement is the test's own.
     *
     * @return how many rows it changed, so a test sees its damage reached the row it meant
     */
    private int damage(JobId job, String table, String assignments, String condition) {
        return owner.sql("UPDATE planning." + table + " SET " + assignments + " WHERE solve_job_id = ? AND ("
                        + condition + ")")
                .param(job.value())
                .update();
    }

    private SolveJob load(JobId job) {
        return transactions.inTransaction(() -> jobs.find(job).orElseThrow());
    }
}
