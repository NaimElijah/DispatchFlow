package com.dispatchflow.planning.adapter.out.persistence;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.evaluationOf;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routeId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.stopId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.violation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.adapter.out.persistence.SolveJobPersistenceIT.Scenario;
import com.dispatchflow.planning.adapter.out.persistence.plan.StoredPlans;
import com.dispatchflow.planning.application.port.out.DatePlansView;
import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.RouteView;
import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanDescription;
import com.dispatchflow.planning.domain.plan.PlanningFixtures.PlanBuilder;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.planning.domain.plan.QueuedJobs;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.FixedClock;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link PlanningViews} against a real PostgreSQL (ADR-178 decision 8): each built view written
 * through the aggregates' commands and their repositories, then read and compared with the
 * aggregate as it loads, in every state. What a view can't rebuild, because a row is damaged, is
 * {@link StoredStateInvalid} as the aggregate's own load is.
 *
 * <p>The database is shared, so each test keys its plan on a number of its own and opens it for a
 * date of its own. No job stays unfinished in a lane, which other tests count: the
 * jobs read in each phase are stored in a transaction that is rolled back, and every job a test
 * commits has ended by the end of the test.
 */
@IntegrationTest
class PlanningViewsPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7669_0000L;
    private static final LocalDate FIRST_DATE = LocalDate.of(9_600, 1, 1);
    private static final Instant REQUESTED = Instant.parse("2027-08-10T05:00:00Z");
    private static final Instant AS_OF = Instant.parse("2027-08-10T05:01:30.123456Z");
    private static final Clock CLOCK = new FixedClock(AS_OF, LocalDate.of(2027, 8, 10));

    @Autowired
    private PlanningViews views;

    @Autowired
    private PlanRepository plans;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    /** The states a plan is read in, each reached through the builder's commands. */
    enum State {
        DRAFT(PlanBuilder::draft),
        SOLVING(PlanBuilder::solving),
        READY(PlanBuilder::ready),
        READY_WITH_A_PIN_A_LOCK_A_VIOLATION_AND_BOTH_JOURNALS(PlanBuilder::readyEdited),
        SOLVING_AGAIN(PlanBuilder::solvingAgain),
        PUBLISHED(PlanBuilder::published),
        PUBLISHED_WITH_A_WITHDRAWN_ROUTE_A_LATE_OUTCOME_AND_A_CONFIRMED_RETURN(PlanBuilder::publishedWithFacts),
        COMPLETED(PlanBuilder::completed),
        CANCELLED(PlanBuilder::cancelled),
        ABANDONED(PlanBuilder::abandoned);

        private final Function<PlanBuilder, Plan> build;

        State(Function<PlanBuilder, Plan> build) {
            this.build = build;
        }
    }

    // --- a plan's workspace

    @ParameterizedTest
    @EnumSource(State.class)
    void GivenAPlanInEachState_WhenItsWorkspaceIsRead_ThenItHoldsWhatTheLoadedPlanHolds(State state) {
        Plan plan = state.build.apply(planKeyed(1 + state.ordinal()));
        PlanDescription loaded = PlanDescription.of(plan);

        PlanWorkspaceView workspace = workspace(plan.id());

        assertThat(workspace)
                .isEqualTo(new PlanWorkspaceView(
                        plan.id(),
                        plan.date(),
                        plan.version(),
                        plan.status(),
                        expectedRouteViews(plan),
                        loaded.dropped(),
                        loaded.excluded(),
                        loaded.pins(),
                        loaded.violations(),
                        loaded.undo().size(),
                        loaded.redo().size()));
    }

    @Test
    void GivenAnEditedPlan_WhenItsWorkspaceIsRead_ThenUndoAndRedoAreCountedApart() {
        Plan edited = planKeyed(20).readyEdited();

        PlanWorkspaceView workspace = workspace(edited.id());

        assertThat(workspace.undoableEditCount()).isEqualTo(3);
        assertThat(workspace.redoableEditCount()).isEqualTo(1);
        assertThat(workspace.pins()).isNotEmpty();
        assertThat(workspace.violations()).isNotEmpty();
    }

    @Test
    void GivenEveryDropReasonAndAnExcludedVehicle_WhenTheWorkspaceIsRead_ThenEachComesBackWithItsFact() {
        Plan plan =
                planKeyed(21).solvedAs(StoredSolutions.everyKindOfSolution()).ready();

        PlanWorkspaceView workspace = workspace(plan.id());

        assertThat(workspace.dropped())
                .containsExactlyElementsOf(PlanDescription.of(plan).dropped());
        assertThat(workspace.dropped())
                .extracting(DroppedOrder::reason)
                .extracting(Object::getClass)
                .containsAll(List.of(DropReason.class.getPermittedSubclasses()));
        assertThat(workspace.excludedVehicles())
                .containsExactlyElementsOf(PlanDescription.of(plan).excluded())
                .isNotEmpty();
    }

    @Test
    void GivenARouteWithNoStops_WhenTheWorkspaceIsRead_ThenTheRouteIsThereWithNoTimesAndNoStops() {
        Plan plan =
                planKeyed(22).solvedAs(StoredSolutions.everyKindOfSolution()).ready();

        assertThat(workspace(plan.id()).routes())
                .filteredOn(route -> route.vehicle().equals(StoredSolutions.V2))
                .singleElement()
                .satisfies(route -> {
                    assertThat(route.times()).isEmpty();
                    assertThat(route.stops()).isEmpty();
                });
    }

    @Test
    void GivenAStopALateFactAdded_WhenTheWorkspaceIsRead_ThenItHasItsOutcomeAndNoPlannedTimes() {
        Plan plan = planKeyed(23).publishedWithFacts();

        assertThat(workspace(plan.id()).routes())
                .flatExtracting(RouteView::stops)
                .filteredOn(stop -> stop.lateOutcome().isPresent())
                .singleElement()
                .satisfies(stop -> assertThat(stop.stopPlan()).isEmpty());
    }

    @Test
    void GivenStopsReorderedByAnEdit_WhenTheWorkspaceIsRead_ThenTheyComeInTheirNewOrder() {
        PlanBuilder builder = planKeyed(24);
        Plan ready = builder.ready();
        RouteId route = routeId(ready, V1);
        StopId second = stopId(ready, O2);
        Plan reordered = new StoredPlans(plans, transactions)
                .changeAndSave(
                        ready,
                        plan -> plan.moveStop(
                                second,
                                route,
                                0,
                                evaluationOf(plan).moving(second, route, 0).build(),
                                builder.today()));

        assertThat(workspace(reordered.id()).routes().getFirst().stops())
                .extracting(RouteView.Stop::order)
                .containsExactly(O2, O1);
    }

    @Test
    void GivenTwoPinsAndTwoViolations_WhenTheWorkspaceIsRead_ThenEachListComesInItsOrder() {
        PlanBuilder builder = planKeyed(26);
        StoredPlans stored = new StoredPlans(plans, transactions);
        Plan ready = builder.ready();
        RouteId first = routeId(ready, V1);
        RouteId second = routeId(ready, V2);
        Plan pinned = stored.changeAndSave(
                ready,
                plan -> plan.pin(
                        O3, new PinTarget.ToDriver(D2), evaluationOf(plan).build(), builder.today()));
        Plan pinnedTwice = stored.changeAndSave(
                pinned,
                plan -> plan.pin(
                        O1,
                        new PinTarget.ToVehicle(V1),
                        evaluationOf(plan)
                                .withViolation(violation("BR-05", second))
                                .withViolation(violation("BR-03", first))
                                .build(),
                        builder.today()));

        PlanWorkspaceView workspace = workspace(pinnedTwice.id());

        PlanDescription loaded = PlanDescription.of(pinnedTwice);
        assertThat(workspace.pins()).hasSize(2).isEqualTo(loaded.pins());
        assertThat(workspace.violations()).hasSize(2).isEqualTo(loaded.violations());
    }

    /** One query per list across the whole plan, never one per route (ADR-178 decision 2). */
    @Test
    void GivenPlansOfOneAndThreeRoutes_WhenEachWorkspaceIsRead_ThenBothTakeTheSameStatements() {
        ValidatedSolution oneRoute = ValidatedSolution.of(
                ValidationReport.of(List.of(), List.of(solvedRoute(V1, D1, O1)), List.of(), List.of()));
        PlanId one = planKeyed(27).solvedAs(oneRoute).ready().id();
        PlanId three = planKeyed(28)
                .solvedAs(StoredSolutions.everyKindOfSolution())
                .ready()
                .id();

        assertThat(countStatementsToRead(three))
                .isEqualTo(countStatementsToRead(one))
                .isPositive();
    }

    @Test
    void GivenNoPlanWithTheId_WhenItsWorkspaceIsRead_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> views.findWorkspace(planId(25))))
                .isEmpty();
    }

    // --- one route

    @ParameterizedTest
    @EnumSource(
            value = State.class,
            names = {"DRAFT", "SOLVING"},
            mode = EnumSource.Mode.EXCLUDE)
    void GivenAPlanInEachStateWithRoutes_WhenEachRouteIsRead_ThenItIsTheWorkspacesRoute(State state) {
        Plan plan = state.build.apply(planKeyed(30 + state.ordinal()));

        for (RouteView expected : expectedRouteViews(plan)) {
            assertThat(transactions.inTransaction(() -> views.findRoute(expected.route())))
                    .contains(expected);
        }
    }

    @Test
    void GivenTwoRoutes_WhenTheSecondIsRead_ThenItHoldsItsOwnStopsAlone() {
        Plan plan = planKeyed(45).ready();

        RouteView second = transactions
                .inTransaction(() -> views.findRoute(routeId(plan, V2)))
                .orElseThrow();

        assertThat(second.vehicle()).isEqualTo(V2);
        assertThat(second.stops()).extracting(RouteView.Stop::order).containsExactly(O3);
    }

    @Test
    void GivenNoRouteWithTheId_WhenItIsRead_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> views.findRoute(RouteId.of(key(46, 1)))))
                .isEmpty();
    }

    // --- a date's plans

    @Test
    void GivenADateWithACancelledPlanAndADraft_WhenItsPlansAreRead_ThenTheyComeOldestFirst() {
        Plan cancelled = planKeyed(50).cancelled();
        Instant openedFirst = PlanDescription.of(cancelled).openedAt();
        Instant reopened = openedFirst.plusSeconds(3_600);
        Plan draft = new StoredPlans(plans, transactions)
                .add(Plan.open(
                        planId(51),
                        cancelled.date(),
                        PlansOnDate.none(),
                        cancelled.date().value(),
                        reopened));

        DatePlansView view = plansOn(cancelled.date());

        assertThat(view)
                .isEqualTo(new DatePlansView(
                        cancelled.date(),
                        List.of(
                                new DatePlansView.Entry(
                                        cancelled.id(), cancelled.version(), cancelled.status(), openedFirst),
                                new DatePlansView.Entry(
                                        draft.id(), Version.of(0), new Plan.Status.Draft(), reopened))));
    }

    @Test
    void GivenADateWithNoPlan_WhenItsPlansAreRead_ThenThereAreNone() {
        DeliveryDate empty = date(52);

        assertThat(plansOn(empty)).isEqualTo(new DatePlansView(empty, List.of()));
    }

    // --- a solve job's progress

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void GivenAJobInEachPhase_WhenItsProgressIsRead_ThenItIsThatPhaseWithItsTimesAndFailure(Scenario scenario) {
        JobId id = JobId.of(key(60 + scenario.ordinal(), 1));
        PlanId plan = planId(60 + scenario.ordinal());

        transactions.inRolledBackTransaction(() -> {
            SolveJob job = scenario.build(id, plan);
            SolveJob.Phase phase = job.phase();
            jobs.add(job);

            assertThat(views.findProgress(id, CLOCK))
                    .contains(new SolveProgressView(
                            id, plan, job.lane(), job.solver(), job.limit(), REQUESTED, phase, AS_OF));
        });
    }

    /** A screen measures from the answer's time, so a phase that began after it would show a negative wait. */
    @Test
    void GivenAJobThatEndsJustAfterTheClockIsRead_WhenItsProgressIsRead_ThenThePhaseIsTheOneBeforeIt() {
        JobId id = JobId.of(key(81, 1));
        PlanId plan = planTheListenerLeavesAlone(81);
        transactions.inTransaction(() -> jobs.add(QueuedJobs.queue(id, plan, Lane.REOPTIMIZATION, REQUESTED)));
        Clock jobEndsAsItIsRead = new Clock() {
            @Override
            public Instant now() {
                transactions.inANewTransaction(() -> {
                    SolveJob job = jobs.find(id).orElseThrow();
                    job.fail(SolveFailure.of(SolveFailureReason.INTERRUPTED), AS_OF.plusMillis(1));
                    jobs.save(job);
                });
                return AS_OF;
            }

            @Override
            public LocalDate today() {
                return CLOCK.today();
            }
        };

        SolveProgressView progress = transactions
                .inTransaction(() -> views.findProgress(id, jobEndsAsItIsRead))
                .orElseThrow();

        assertThat(progress.asOf()).isEqualTo(AS_OF);
        assertThat(progress.phase()).isEqualTo(new SolveJob.Phase.Queued());
    }

    @Test
    void GivenNoJobWithTheId_WhenItsProgressIsRead_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> views.findProgress(JobId.of(key(80, 1)), CLOCK)))
                .isEmpty();
    }

    // --- damaged rows (ADR-178 decision 8)

    static Stream<Arguments> damagedPlans() {
        return Stream.of(
                Arguments.of(
                        "a revision below 1", 90, "UPDATE planning.plan SET revision = 0 WHERE id = ?", "RevisionNo"),
                Arguments.of(
                        "a route that returns before it leaves",
                        91,
                        "UPDATE planning.route SET returns_at_seconds = leaves_at_seconds - 1 WHERE plan_id = ?",
                        "RoutePlan"),
                Arguments.of(
                        "a stop served before it is reached",
                        92,
                        "UPDATE planning.planned_stop SET start_seconds = arrival_seconds - 1 WHERE plan_id = ?",
                        "StopPlan"),
                Arguments.of(
                        "a confirmed return before its day",
                        93,
                        "UPDATE planning.route SET confirmed_return_date = times_date, confirmed_return_seconds = -1"
                                + " WHERE plan_id = ?",
                        "SolveTime"),
                Arguments.of(
                        "a drop's earliest time before its day",
                        94,
                        "UPDATE planning.plan_drop SET reason = 'SHIFT', fact_limit_date = '2027-06-15',"
                                + " fact_limit_seconds = 1, earliest_date = '2027-06-15', earliest_seconds = -1"
                                + " WHERE plan_id = ?",
                        "DroppedOrder"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedPlans")
    void GivenADamagedPlan_WhenItsWorkspaceIsRead_ThenStoredStateInvalid(
            String damage, int n, String damaging, String subject) {
        Plan plan = planKeyed(n).published();
        owner.sql(damaging).param(plan.id().value()).update();

        Throwable thrown = catchThrowable(() -> workspace(plan.id()));

        assertThat(storedStateInvalidIn(thrown).subject()).isEqualTo(subject);
    }

    @Test
    void GivenADamagedRevision_WhenTheDatesPlansOrARouteAreRead_ThenStoredStateInvalid() {
        Plan plan = planKeyed(95).published();
        RouteId route = routeId(plan, V1);
        owner.sql("UPDATE planning.plan SET revision = 0 WHERE id = ?")
                .param(plan.id().value())
                .update();

        Throwable byDate = catchThrowable(() -> plansOn(plan.date()));
        Throwable byRoute = catchThrowable(() -> transactions.inTransaction(() -> views.findRoute(route)));

        assertThat(storedStateInvalidIn(byDate).subject()).isEqualTo("RevisionNo");
        assertThat(storedStateInvalidIn(byRoute).subject()).isEqualTo("RevisionNo");
    }

    static Stream<Arguments> damagedJobs() {
        return Stream.of(
                Arguments.of(
                        "an end before the search",
                        100,
                        Scenario.DAILY_SUCCEEDED,
                        "UPDATE planning.solve_job SET ended_at = search_started_at - interval '1 second' WHERE id = ?",
                        "SolveJob",
                        "the phase's times are out of order"),
                Arguments.of(
                        "a rejection without its violations",
                        101,
                        Scenario.DAILY_REJECTED,
                        "DELETE FROM planning.solve_job_violation WHERE solve_job_id = ?",
                        "SolveFailure",
                        "violations are listed exactly for a rejection or an unhonoured lock"),
                Arguments.of(
                        "violations on a failure that lists none",
                        102,
                        Scenario.DAILY_FAILED_IN_THE_QUEUE,
                        "INSERT INTO planning.solve_job_violation (solve_job_id, position, rule) VALUES (?, 0, 'BR-03')",
                        "SolveFailure",
                        "violations are listed exactly for a rejection or an unhonoured lock"),
                Arguments.of(
                        "violations on a job that succeeded",
                        103,
                        Scenario.DAILY_SUCCEEDED,
                        "INSERT INTO planning.solve_job_violation (solve_job_id, position, rule) VALUES (?, 0, 'BR-03')",
                        "SolveJob",
                        "violations belong to a failed job"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedJobs")
    void GivenADamagedJob_WhenItsProgressIsRead_ThenStoredStateInvalid(
            String damage, int n, Scenario ended, String damaging, String subject, String detail) {
        JobId id = JobId.of(key(n, 1));
        PlanId plan = planTheListenerLeavesAlone(n);
        transactions.inTransaction(() -> jobs.add(ended.build(id, plan)));
        owner.sql(damaging).param(id.value()).update();

        Throwable thrown = catchThrowable(() -> transactions.inTransaction(() -> views.findProgress(id, CLOCK)));

        StoredStateInvalid invalid = storedStateInvalidIn(thrown);
        assertThat(invalid.subject()).isEqualTo(subject);
        assertThat(invalid.detail()).isEqualTo(detail);
    }

    // --- reading

    /**
     * A stored draft for a job that ends in a committed transaction. The listener of that end looks for
     * the job's plan, and fails on one that isn't there; a draft waits for no job, so it is left alone.
     */
    private PlanId planTheListenerLeavesAlone(int n) {
        return planKeyed(n).draft().id();
    }

    private long countStatementsToRead(PlanId plan) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        statistics.setStatisticsEnabled(true);
        try {
            workspace(plan);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private PlanWorkspaceView workspace(PlanId plan) {
        return transactions.inTransaction(() -> views.findWorkspace(plan)).orElseThrow();
    }

    private DatePlansView plansOn(DeliveryDate date) {
        return transactions.inTransaction(() -> views.listPlansOn(date));
    }

    /** The route views a plan as loaded should give. */
    private static List<RouteView> expectedRouteViews(Plan plan) {
        return PlanDescription.of(plan).routes().stream()
                .map(route -> new RouteView(
                        plan.id(),
                        plan.date(),
                        plan.status(),
                        route.id(),
                        route.index(),
                        route.vehicle(),
                        route.driver(),
                        route.lock(),
                        route.check(),
                        route.withdrawal(),
                        route.plan(),
                        route.confirmedReturn(),
                        route.stops().stream()
                                .map(stop -> new RouteView.Stop(
                                        stop.id(), stop.order(), stop.attempt(), stop.plan(), stop.late()))
                                .toList()))
                .toList();
    }

    /** Hibernate may wrap what a converter threw, so the refusal can be a cause. */
    private static StoredStateInvalid storedStateInvalidIn(Throwable thrown) {
        return Stream.iterate(thrown, Objects::nonNull, Throwable::getCause)
                .filter(StoredStateInvalid.class::isInstance)
                .map(StoredStateInvalid.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no StoredStateInvalid in the cause chain of " + thrown));
    }

    // --- keys

    private PlanBuilder planKeyed(int n) {
        return aPlan().keyed(KEY_PREFIX + n, date(n)).savedBy(new StoredPlans(plans, transactions));
    }

    private static PlanId planId(int n) {
        return PlanId.of(key(n, 1));
    }

    private static UUID key(int n, long least) {
        return new UUID(KEY_PREFIX + n, least);
    }

    private static DeliveryDate date(int n) {
        return DeliveryDate.of(FIRST_DATE.plusDays(n));
    }
}
