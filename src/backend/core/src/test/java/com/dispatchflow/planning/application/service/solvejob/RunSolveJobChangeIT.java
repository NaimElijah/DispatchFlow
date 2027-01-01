package com.dispatchflow.planning.application.service.solvejob;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.anObjective;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.someStats;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenedPlan;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.domain.PlanningError.JobAlreadyEnded;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.settings.PlanningSettings;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveResult;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainAssertions;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link RunSolveJobChange}'s transactions on the real database, beside {@code RunSolveJobTest}'s
 * fakes: the claim, the search's start and the job's end each commit the job and its audit record,
 * the end its event too, and a job that was ended first refuses the answer (ADR-129, ADR-128,
 * ADR-187). Each job is queued through the real {@code OpenPlan} and {@code RequestSolve}.
 *
 * <p>The tests share one database with other tests, and its daily lane holds 5 queued jobs at most.
 * So each test ends every unfinished daily job before and after it, as {@code PlanControllerIT}
 * does, and claims only its own.
 */
@IntegrationTest
class RunSolveJobChangeIT {

    /** Far enough ahead that no other test's plan is on these dates, and none is past. */
    private static final LocalDate FIRST_DATE = LocalDate.of(9_100, 1, 1);

    private static final ValidatedSolution SOLUTION = ValidatedSolution.of(ValidationReport.of(
            List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O3)), List.of(), List.of()));

    @Autowired
    private OpenPlan openPlan;

    @Autowired
    private RequestSolve requestSolve;

    @Autowired
    private RunSolveJobChange change;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private StoredMatrices storedMatrices;

    @Autowired
    private Transactions transactions;

    @Autowired
    private RecordedEvents events;

    @Autowired
    private JdbcClient jdbc;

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
    void GivenAQueuedDailyJob_WhenItIsClaimedStartedAndSolved_ThenEachStepCommitsAndTheResultIsStored() {
        CallContext call = callTraced("1");
        QueuedJob queued = openPlanAndRequestSolve(FIRST_DATE);

        RunSolveJobChange.Claimed claimed = change.claim(Lane.DAILY, call).orElseThrow();
        assertThat(change.hasEnded(queued.job())).isFalse();
        change.startSearch(queued.job(), call);
        SolveRequest request = requestFor(queued);
        change.endDailyJob(queued.job(), request, new DailyAnswer.Solved(SOLUTION, anObjective(), someStats()), call);

        assertThat(claimed)
                .isEqualTo(new RunSolveJobChange.Claimed(queued.job(), queued.plan(), DeliveryDate.of(FIRST_DATE)));
        SolveResult result = transactions.inTransaction(
                () -> jobs.find(queued.job()).orElseThrow().result().orElseThrow());
        assertThat(result.routes()).isEqualTo(SOLUTION.routes());
        assertThat(result.objective()).isEqualTo(anObjective());
        assertThat(result.stats()).isEqualTo(someStats());
        TravelMatrix solvedWith = request.facts().matrix();
        assertThat(storedMatrices.findMatching(queued.plan(), solvedWith.locations()))
                .contains(solvedWith);
        assertThat(events.committed())
                .filteredOn(SolveSucceeded.class::isInstance)
                .map(SolveSucceeded.class::cast)
                .singleElement()
                .satisfies(succeeded -> assertThat(succeeded.job()).isEqualTo(queued.job()));
        assertThat(countRecordsOf(call, queued.job())).isEqualTo(3);
        assertThat(change.hasEnded(queued.job())).isTrue();
    }

    @Test
    void GivenAnEmptyDailyLane_WhenAJobIsClaimed_ThenNoneIsAndNothingIsRecorded() {
        CallContext call = callTraced("2");

        assertThat(change.claim(Lane.DAILY, call)).isEmpty();

        assertThat(jdbc.sql("SELECT count(*) FROM audit.audit_record WHERE trace_id = ?")
                        .param(call.traceId())
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenAResultThatServesAnOrderTwice_WhenTheJobEnds_ThenItIsStoredRejectedWithItsStats() {
        CallContext call = callTraced("3");
        QueuedJob queued = openPlanAndRequestSolve(FIRST_DATE.plusDays(1));
        change.claim(Lane.DAILY, call).orElseThrow();
        change.startSearch(queued.job(), call);
        ValidatedSolution twice = ValidatedSolution.of(ValidationReport.of(
                List.of(), List.of(solvedRoute(V1, D1, O1, O2), solvedRoute(V2, D2, O1)), List.of(), List.of()));

        change.endDailyJob(
                queued.job(), requestFor(queued), new DailyAnswer.Solved(twice, anObjective(), someStats()), call);

        SolveJob.Phase phase = transactions.inTransaction(
                () -> jobs.find(queued.job()).orElseThrow().phase());
        assertThat(phase).isInstanceOfSatisfying(SolveJob.Phase.Failed.class, failed -> {
            assertThat(failed.failure())
                    .isEqualTo(SolveFailure.rejected(List.of(Violation.onOrder(RuleCode.ORDER_ONCE, O1))));
            assertThat(failed.stats()).contains(someStats());
        });
        assertThat(events.committed()).filteredOn(SolveFailed.class::isInstance).hasSize(1);
    }

    @Test
    void GivenAJobTheWatchdogEnded_WhenTheAnswerArrives_ThenJobAlreadyEndedAndTheWatchdogsEndStands() {
        CallContext call = callTraced("4");
        QueuedJob queued = openPlanAndRequestSolve(FIRST_DATE.plusDays(2));
        change.claim(Lane.DAILY, call).orElseThrow();
        change.startSearch(queued.job(), call);
        failJobAsOverrun(queued.job());

        DomainAssertions.assertRefused(
                () -> change.endDailyJob(
                        queued.job(),
                        requestFor(queued),
                        new DailyAnswer.Solved(SOLUTION, anObjective(), someStats()),
                        call),
                new JobAlreadyEnded(queued.job()));

        SolveJob.Phase phase = transactions.inTransaction(
                () -> jobs.find(queued.job()).orElseThrow().phase());
        assertThat(phase)
                .isInstanceOfSatisfying(
                        SolveJob.Phase.Failed.class,
                        failed -> assertThat(failed.failure().reason()).isEqualTo(SolveFailureReason.OVERRAN));
        assertThat(change.hasEnded(queued.job())).isTrue();
        assertThat(countRecordsOf(call, queued.job())).isEqualTo(2);
    }

    @Test
    void GivenAClaimedJob_WhenItFailsWithNoAnswer_ThenItIsStoredFailedAndSolveFailedIsCommitted() {
        CallContext call = callTraced("5");
        QueuedJob queued = openPlanAndRequestSolve(FIRST_DATE.plusDays(3));
        change.claim(Lane.DAILY, call).orElseThrow();

        change.fail(queued.job(), SolveFailure.of(SolveFailureReason.NO_ORDERS), call);

        assertThat(events.committed())
                .filteredOn(SolveFailed.class::isInstance)
                .map(SolveFailed.class::cast)
                .singleElement()
                .satisfies(failed -> assertThat(failed.reason()).isEqualTo(SolveFailureReason.NO_ORDERS));
        assertThat(countRecordsOf(call, queued.job())).isEqualTo(2);
    }

    /** A plan opened on a date and its daily solve requested, through the real use cases. */
    private QueuedJob openPlanAndRequestSolve(LocalDate date) {
        OpenedPlan opened = openPlan.open(TestActors.dispatcher(), date);
        JobId job = requestSolve.request(
                TestActors.dispatcher(), opened.plan(), Optional.empty(), Optional.empty(), opened.version());
        return new QueuedJob(opened.plan(), job, DeliveryDate.of(date));
    }

    /** What the job's request held; ending a job reads only its matrix, which a success stores. */
    private static SolveRequest requestFor(QueuedJob queued) {
        PlanningSettings settings = PlanningSettings.startingValues();
        GeoPoint depot = GeoPoint.of(31.2520, 34.7915);
        ProblemFacts facts = new ProblemFacts(
                queued.date(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                new ProblemFacts.TravelModel(
                        settings.travelBuckets(),
                        settings.buffer(),
                        settings.fixedVehicleCost(),
                        settings.departureAllowance(),
                        new SolveConfiguration.Factor(BigDecimal.valueOf(5)),
                        false),
                new TravelMatrix(List.of(depot), List.of(0), List.of(0)));
        return new SolveRequest(
                queued.job(),
                queued.plan(),
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                Seed.of(1),
                facts,
                List.of(),
                List.of(),
                List.of());
    }

    /** A worker's server step, with a trace ID of its own, so a test finds its own audit records. */
    private static CallContext callTraced(String last) {
        return CallContext.serverStep("runSolveJob", "7f1c0de5a11ce5b0b5e55e1f0000000" + last);
    }

    /** How many of the call's audit records name the job. */
    private long countRecordsOf(CallContext call, JobId job) {
        return jdbc.sql("""
                        SELECT count(*)
                        FROM audit.audit_record r
                        JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE r.trace_id = ? AND r.operation = 'runSolveJob' AND n.kind = 'JOB' AND n.record_id = ?
                        """)
                .params(call.traceId(), job.value())
                .query(Long.class)
                .single();
    }

    private void endEveryUnfinishedDailyJob() {
        owner.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'INTERRUPTED', ended_at = requested_at,
                    claimed_at = NULL, search_started_at = NULL, version = version + 1
                WHERE lane = 'DAILY' AND phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING')
                """).update();
    }

    /**
     * Fails a running job as the watchdog will once it is built, past its limit, in a transaction
     * of its own that commits first: it ends as <em>overran</em>, and keeps only its end, as a
     * failed job does (BR-32).
     */
    private void failJobAsOverrun(JobId job) {
        owner.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'OVERRAN', ended_at = search_started_at,
                    claimed_at = NULL, search_started_at = NULL, version = version + 1
                WHERE id = ? AND phase = 'RUNNING'
                """).param(job.value()).update();
    }

    /**
     * A queued job, its plan and the plan's date.
     *
     * @param plan the plan
     * @param job its job
     * @param date the plan's date
     */
    private record QueuedJob(PlanId plan, JobId job, DeliveryDate date) {}
}
