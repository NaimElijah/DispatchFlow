package com.dispatchflow.planning.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.application.service.plan.RequestSolveChange;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Version;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Opening a date's plan and requesting its solve through the generated {@code PlanningPlansApi},
 * as the stand-in Dispatcher, against PostgreSQL: the contract's validation, the
 * statuses and headers, and what the calls store.
 *
 * <p>Every test that opens a plan does so for a date of its own, from {@link #FIRST_DATE}, far from
 * the other tests' dates and from any today the tests' clock reads, since the database is shared.
 * The daily lane is shared too, and refuses a sixth queued job (BR-112), so each test starts and
 * ends by ending every unfinished daily job, its own and those other test classes left, as {@code
 * SolveJobPersistenceIT} does inside its transactions: here the calls commit, so the owner does it,
 * as test damage goes (ADR-145 decision 8).
 */
@IntegrationTest
class PlanControllerIT {

    private static final LocalDate FIRST_DATE = LocalDate.of(9000, 1, 1);
    private static final String TRACE_OF_THE_OPENING = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
    private static final String NO_PLAN = "0194d6f0-0000-7000-8000-00000000dead";
    private static final long QUEUED_KEYS = 0x0194d6f0_0000_7000L;
    /** Where the race test's planted jobs start among {@link #QUEUED_KEYS}, past the full lane's five. */
    private static final long RACE_KEYS = 10;
    /** A date always past, whatever today the tests' clock reads. */
    private static final LocalDate A_PAST_DATE = LocalDate.of(2020, 1, 1);

    private static final String PLANS = "/api/v1/plans";
    /** The {@code Accept} the apps' shared client sends by default (ADR-160 decision 4). */
    private static final String APPS_ACCEPT =
            MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private static final String X_APP = "X-App";
    private static final String X_APP_VERSION = "X-App-Version";
    private static final String A_RELEASE = "1.4.0";
    /** The longest a step of the race test waits for another thread, or for the lock's waiter. */
    private static final Duration RACE_WAIT = Duration.ofSeconds(20);

    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";
    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    /** The core's own pool, connected as {@code app}, which sees the state of {@code app}'s sessions. */
    @Autowired
    private JdbcClient app;

    @Autowired
    private Transactions transactions;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private RequestSolveChange requestSolveChange;

    @BeforeEach
    void emptyTheDailyLaneFirst() {
        endEveryUnfinishedDailyJob();
    }

    @AfterEach
    void leaveTheDailyLaneEmpty() {
        endEveryUnfinishedDailyJob();
    }

    // --- openPlan

    @Test
    void GivenADateWithNoPlan_WhenOpenPlan_Then201WithLocationAndETag() {
        MvcTestResult result = openPlan(dateOf(1));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String plan = read(result, "$.planId");
        assertThat(plan).matches(UUID_PATTERN);
        assertThat(result).headers().hasValue(HttpHeaders.LOCATION, PLANS + "/" + plan);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        MvcTestResult opened = getPlan(plan);
        assertThat(read(opened, "$.status.kind")).isEqualTo("DRAFT");
        assertThat(read(opened, "$.date")).isEqualTo(dateOf(1).toString());
    }

    @Test
    void GivenAPastDate_WhenOpenPlan_Then422DateInPast() {
        MvcTestResult result = openPlan(A_PAST_DATE);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("DATE_IN_PAST");
        assertThat(result).bodyJson().extractingPath("$.params.date").asString().isEqualTo(A_PAST_DATE.toString());
    }

    @Test
    void GivenADateWithAPlan_WhenOpenPlan_Then422PlanAlreadyExistsNamingIt() {
        String first = planIdOf(openPlan(dateOf(2)));

        MvcTestResult result = openPlan(dateOf(2));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("PLAN_ALREADY_EXISTS");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.params.existing")
                .asString()
                .isEqualTo(first);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.params.date")
                .asString()
                .isEqualTo(dateOf(2).toString());
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED PLAN_ALREADY_EXISTS");
    }

    @Test
    void GivenAYearPast9999_WhenOpenPlan_Then422DateOutOfRangeAndItsRefusalIsRecorded() {
        MvcTestResult result = mvc.post()
                .uri(PLANS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"+10000-01-01\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("DATE_OUT_OF_RANGE");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED DATE_OUT_OF_RANGE");
    }

    @Test
    void GivenNoDate_WhenOpenPlan_Then400Required() {
        MvcTestResult result = mvc.post()
                .uri(PLANS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo("REQUIRED");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/date");
    }

    /** A lenient reader would take each of these for the date, and open its plan (ADR-212). */
    @ParameterizedTest
    @MethodSource("aDateInOtherForms")
    void GivenADateInAnotherForm_WhenOpeningAPlan_Then400AtTheDate(String date) {
        MvcTestResult result = mvc.post()
                .uri(PLANS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":" + date + "}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_TYPE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/date");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED INVALID_REQUEST");
        assertThat(mvc.get().uri(PLANS + "?date={date}", dateOf(95)).exchange())
                .bodyJson()
                .extractingPath("$.plans")
                .asArray()
                .isEmpty();
    }

    private static Stream<String> aDateInOtherForms() {
        LocalDate date = dateOf(95);
        return Stream.of(
                "\"" + date + "T10:00:00\"",
                "\"" + date + "T23:30:00Z\"",
                "[" + date.getYear() + "," + date.getMonthValue() + "," + date.getDayOfMonth() + "]",
                "\" " + date + " \"");
    }

    @Test
    void GivenAPropertyTheContractDoesNotDeclare_WhenOpenPlan_Then400UnknownProperty() {
        MvcTestResult result = mvc.post()
                .uri(PLANS)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + dateOf(3) + "\",\"solver\":\"pyvrp\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo("UNKNOWN_PROPERTY");
    }

    /**
     * The operation is the generated method's name, which the audit record keeps (ADR-140), and
     * the record names the plan the call opened.
     */
    @Test
    void GivenAnOpenedPlan_WhenItsRecordIsRead_ThenItNamesTheOperationAndThePlan() {
        String traceId = TRACE_OF_THE_OPENING;
        MvcTestResult result = mvc.post()
                .uri(PLANS)
                .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + dateOf(4) + "\"}")
                .exchange();
        String plan = planIdOf(result);

        Map<String, Object> record = owner.sql("""
                        SELECT r.operation, r.outcome, n.kind, n.record_id
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE r.trace_id = ?
                        """).param(traceId).query().singleRow();

        assertThat(record)
                .containsEntry("operation", "openPlan")
                .containsEntry("outcome", "SUCCEEDED")
                .containsEntry("kind", "PLAN")
                .containsEntry("record_id", UUID.fromString(plan));
    }

    /** A client that names itself in both headers is named in the record (ADR-082, ADR-110). */
    @Test
    void GivenXAppWebAndARelease_WhenOpenPlan_ThenTheRecordNamesTheClient() {
        MvcTestResult result = openPlanWithClientHeaders(dateOf(60), List.of("web"), List.of(A_RELEASE));

        assertThat(clientRecordedFor(planIdOf(result)))
                .containsEntry("app", "WEB")
                .containsEntry("app_version", A_RELEASE);
    }

    /** Each case opens its plan on a date of its own, so no case meets another's plan. */
    static Stream<Arguments> clientsTheRecordLeavesOut() {
        return Stream.of(
                Arguments.of("an app spelt otherwise", List.of("WEB"), List.of(A_RELEASE), 61),
                Arguments.of("a release of two numbers", List.of("web"), List.of("1.4"), 62),
                Arguments.of("two X-App lines", List.of("web", "web"), List.of(A_RELEASE), 63));
    }

    /** A client the headers don't name exactly is left out of the record, and never refused (ADR-110). */
    @ParameterizedTest(name = "{0}")
    @MethodSource("clientsTheRecordLeavesOut")
    void GivenAnUnknownXAppOrAMalformedRelease_WhenOpenPlan_Then201AndTheRecordNamesNoClient(
            String what, List<String> apps, List<String> releases, int day) {
        MvcTestResult result = openPlanWithClientHeaders(dateOf(day), apps, releases);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(clientRecordedFor(planIdOf(result)))
                .containsEntry("app", null)
                .containsEntry("app_version", null);
    }

    // --- requestSolve

    /** A call from the stand-in Dispatcher reaches the use case behind the interface. */
    @Test
    void GivenAGeneratedOperationWithACapability_WhenADispatcherCallsIt_ThenTheUseCaseRuns() {
        String plan = planIdOf(openPlan(dateOf(10)));

        MvcTestResult result = requestSolve(plan, "\"0\"", "{\"limitSeconds\":30}");

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        String job = read(result, "$.jobId");
        assertThat(result).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/solve-jobs/" + job);
        assertThat(statusOf(plan)).isEqualTo("SOLVING");
        assertThat(read(getPlan(plan), "$.status.jobId")).isEqualTo(job);
        MvcTestResult progress = getSolveProgress(job);
        assertThat(read(progress, "$.planId")).isEqualTo(plan);
        assertThat(read(progress, "$.phase.kind")).isEqualTo("QUEUED");
        assertThat(limitOf(job)).isEqualTo(30);
        assertThat(laneAndSolverOf(job)).containsEntry("lane", "DAILY").containsEntry("solver", "ortools");
    }

    @Test
    void GivenNoBody_WhenRequestSolve_Then202AndTheJobHasTheDefaultLimit() {
        String plan = planIdOf(openPlan(dateOf(11)));

        MvcTestResult result = mvc.post()
                .uri(PLANS + "/" + plan + "/solves")
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        String job = read(result, "$.jobId");
        assertThat(limitOf(job)).isEqualTo(60);
    }

    /** The contract reads a request's null for an optional field as leaving it out. */
    @Test
    void GivenANullLimit_WhenRequestSolve_Then202AndTheJobHasTheDefaultLimit() {
        String plan = planIdOf(openPlan(dateOf(42)));

        MvcTestResult result = requestSolve(plan, "\"0\"", "{\"limitSeconds\":null}");

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        assertThat(limitOf(read(result, "$.jobId"))).isEqualTo(60);
    }

    @Test
    void GivenAStaleIfMatch_WhenRequestSolve_Then412() {
        String plan = planIdOf(openPlan(dateOf(12)));

        MvcTestResult result = requestSolve(plan, "\"7\"", "{}");

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("STALE_VERSION");
        assertThat(result).bodyJson().extractingPath("$.params.id").asString().isEqualTo(plan);
        assertThat(statusOf(plan)).isEqualTo("DRAFT");
        // The race's one refused record names the plan whose version moved (NFR-93, ADR-162).
        assertThat(namedRecords(traceIdOf(result)))
                .containsExactly(Map.of("kind", "PLAN", "record_id", UUID.fromString(plan)));
    }

    @Test
    void GivenNoIfMatch_WhenRequestSolve_Then400MissingParameter() {
        String plan = planIdOf(openPlan(dateOf(13)));

        MvcTestResult result = mvc.post()
                .uri(PLANS + "/" + plan + "/solves")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo("MISSING_PARAMETER");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo(HttpHeaders.IF_MATCH);
    }

    /** Each case opens its plan on a date of its own, so no case meets another's plan. */
    static Stream<Arguments> malformedIfMatches() {
        return Stream.of(
                Arguments.of("a wildcard", "*", 30),
                Arguments.of("a weak tag", "W/\"0\"", 31),
                Arguments.of("a list", "\"0\", \"1\"", 32),
                Arguments.of("a bare version", "0", 33),
                Arguments.of("a leading zero", "\"00\"", 34),
                // Nineteen digits could pass Long.MAX_VALUE, so the pattern stops at eighteen.
                Arguments.of("nineteen digits", "\"1000000000000000000\"", 35));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedIfMatches")
    void GivenAWildcardOrWeakIfMatch_WhenRequestSolve_Then400WrongFormat(String what, String ifMatch, int day) {
        String plan = planIdOf(openPlan(dateOf(day)));

        MvcTestResult result = requestSolve(plan, ifMatch, "{}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo("WRONG_FORMAT");
        assertThat(statusOf(plan)).isEqualTo("DRAFT");
    }

    /** The largest version the pattern takes still reads as a version, one the plan isn't at. */
    @Test
    void GivenEighteenNinesAsIfMatch_WhenRequestSolve_Then412StaleVersion() {
        String plan = planIdOf(openPlan(dateOf(36)));

        MvcTestResult result = requestSolve(plan, "\"999999999999999999\"", "{}");

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("STALE_VERSION");
        assertThat(statusOf(plan)).isEqualTo("DRAFT");
    }

    @Test
    void GivenTwoIfMatchLines_WhenRequestSolve_Then400WrongFormat() {
        String plan = planIdOf(openPlan(dateOf(15)));

        MvcTestResult result = mvc.post()
                .uri(PLANS + "/" + plan + "/solves")
                .header(HttpHeaders.IF_MATCH, "\"0\"", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo("WRONG_FORMAT");
    }

    @ParameterizedTest
    @CsvSource({"4, TOO_SMALL", "61, TOO_LARGE"})
    void GivenALimitOf4Or61_WhenRequestSolve_Then400TooSmallOrTooLarge(int seconds, String code) {
        String plan = planIdOf(openPlan(dateOf(16 + seconds)));

        MvcTestResult result = requestSolve(plan, "\"0\"", "{\"limitSeconds\":" + seconds + "}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(code);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/limitSeconds");
    }

    @Test
    void GivenASolvingPlan_WhenRequestSolve_Then422PlanNotDraftOrReady() {
        String plan = planIdOf(openPlan(dateOf(90)));
        assertThat(requestSolve(plan, "\"0\"", "{}")).hasStatus(HttpStatus.ACCEPTED);

        MvcTestResult result = requestSolve(plan, "\"1\"", "{}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("PLAN_NOT_DRAFT_OR_READY");
        assertThat(result).bodyJson().extractingPath("$.params.plan").asString().isEqualTo(plan);
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED PLAN_NOT_DRAFT_OR_READY");
        assertThat(countJobsOf(plan)).isEqualTo(1);
    }

    /**
     * The lane's sixth job is refused (BR-112), and the refusal leaves the plan in draft, with no
     * job.
     */
    @Test
    void GivenFiveQueuedDailyJobs_WhenRequestSolve_Then422SolveQueueFull() {
        String plan = planIdOf(openPlan(dateOf(50)));
        for (int n = 1; n <= 5; n++) {
            queueADailyJob(new UUID(QUEUED_KEYS, n));
        }

        MvcTestResult result = requestSolve(plan, "\"0\"", "{}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("SOLVE_QUEUE_FULL");
        assertThat(result).bodyJson().extractingPath("$.params.lane").asString().isEqualTo("DAILY");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.params.limit")
                .asNumber()
                .isEqualTo(5);
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED SOLVE_QUEUE_FULL");
        assertThat(statusOf(plan)).isEqualTo("DRAFT");
        assertThat(countJobsOf(plan)).isZero();
    }

    /**
     * Two requests for one plan, with room for one more job in the lane: the first holds the lane's
     * lock while the second, the HTTP call, waits for it, then queues its job and commits. The call
     * then loads the plan the first saved, so it answers 412 {@code STALE_VERSION}, and not the
     * full lane's 422 it would have met had it loaded the plan before the lock (BR-76, BR-112,
     * ADR-162).
     *
     * <p>That proof holds while the first request commits within the call's {@code lock_timeout} of
     * 2 seconds, as it does at once here. Past it, the call's wait fails, {@code CallRetry} runs it
     * again, and the retry, which loads the plan under the lock, answers 412 too.
     */
    @Test
    void GivenAnotherRequestHoldsTheLanesLock_WhenRequestSolveWaitsForIt_Then412StaleVersionAndOneJob()
            throws Exception {
        String plan = planIdOf(openPlan(dateOf(70)));
        for (long n = 1; n < LaneCapacity.QUEUE_LIMIT; n++) {
            queueADailyJob(new UUID(QUEUED_KEYS, RACE_KEYS + n));
        }
        CompletableFuture<Void> laneLocked = new CompletableFuture<>();
        CompletableFuture<Void> goOn = new CompletableFuture<>();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        boolean passed = false;
        try {
            CompletableFuture<Void> first = CompletableFuture.runAsync(
                    () -> transactions.inTransaction(() -> {
                        jobs.readCapacityUnderLock(Lane.DAILY);
                        laneLocked.complete(null);
                        waitFor(goOn);
                        requestSolveChange.apply(
                                TestActors.dispatcher(),
                                PlanId.of(UUID.fromString(plan)),
                                Optional.empty(),
                                Optional.empty(),
                                Version.of(0));
                    }),
                    threads);
            // A holder that fails before it holds the lane fails the test at once, with its cause.
            first.whenComplete((ignored, failure) -> {
                if (failure != null) {
                    laneLocked.completeExceptionally(failure);
                }
            });
            waitFor(laneLocked);
            Future<MvcTestResult> waiting = threads.submit(() -> requestSolve(plan, "\"0\"", "{}"));
            awaitOneSessionWaitingOnAnAdvisoryLock();
            goOn.complete(null);
            first.get(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);

            MvcTestResult result = waiting.get(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);

            assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
            assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("STALE_VERSION");
            assertThat(countJobsOf(plan)).isEqualTo(1);
            passed = true;
        } finally {
            // Ends a holder still waiting, so its transaction rolls back and lets the lock go, and
            // waits for the call too, so it can't queue a job once the next test has emptied the lane.
            threads.shutdownNow();
            boolean ended = threads.awaitTermination(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            // Asserted only after a passing test, so it never replaces the test's own failure.
            if (passed) {
                assertThat(ended).as("both threads ended").isTrue();
            }
        }
    }

    /** The limit's own bounds pass both the contract's check and the domain's (FR-19). */
    @ParameterizedTest
    @CsvSource({"5, 40", "60, 41"})
    void GivenALimitOf5Or60_WhenRequestSolve_Then202AndTheJobHasThatLimit(int seconds, int day) {
        String plan = planIdOf(openPlan(dateOf(day)));

        MvcTestResult result = requestSolve(plan, "\"0\"", "{\"limitSeconds\":" + seconds + "}");

        assertThat(result).hasStatus(HttpStatus.ACCEPTED);
        assertThat(limitOf(read(result, "$.jobId"))).isEqualTo(seconds);
    }

    @Test
    void GivenAnUnknownPlan_WhenRequestSolve_Then404NotFound() {
        MvcTestResult result = requestSolve(NO_PLAN, "\"0\"", "{}");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo("NOT_FOUND");
        assertThat(result).bodyJson().extractingPath("$.params.kind").asString().isEqualTo("Plan");
    }

    // --- every answer

    /**
     * Successes and refusals of both operations, to the {@code Accept} the apps' API client sends:
     * each is never stored, and is JSON or a problem, never a 406 (ADR-157, ADR-160 decision 4).
     */
    @Test
    void GivenTheAppsAcceptAndAnyAnswer_WhenAnOperationIsCalled_ThenNoStoreNoTransformAndJsonOrAProblem() {
        String plan = planIdOf(openPlan(dateOf(91)));
        List<MvcTestResult> answers = List.of(
                openPlan(dateOf(92)),
                openPlan(dateOf(92)),
                requestSolve(plan, "*", "{}"),
                requestSolve(plan, "\"5\"", "{}"),
                requestSolve(plan, "\"0\"", "{}"),
                mvc.post()
                        .uri(PLANS)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-token")
                        .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + dateOf(93) + "\"}")
                        .exchange());

        assertThat(answers)
                .extracting(answer -> answer.getResponse().getStatus())
                .containsExactly(201, 422, 400, 412, 202, 401);
        assertThat(answers)
                .allSatisfy(answer ->
                        assertThat(answer).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM));
        assertThat(answers)
                .extracting(PlanControllerIT::mediaTypeOf)
                .containsExactly(
                        MediaType.APPLICATION_JSON,
                        MediaType.APPLICATION_PROBLEM_JSON,
                        MediaType.APPLICATION_PROBLEM_JSON,
                        MediaType.APPLICATION_PROBLEM_JSON,
                        MediaType.APPLICATION_JSON,
                        MediaType.APPLICATION_PROBLEM_JSON);
    }

    /** Opens a date's plan as the apps call: with their {@code Accept}. */
    private MvcTestResult openPlan(LocalDate date) {
        return mvc.post()
                .uri(PLANS)
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + date + "\"}")
                .exchange();
    }

    /** Opens a date's plan, sending each of the given values as a line of its client header. */
    private MvcTestResult openPlanWithClientHeaders(LocalDate date, List<String> apps, List<String> releases) {
        return mvc.post()
                .uri(PLANS)
                .header(X_APP, apps.toArray())
                .header(X_APP_VERSION, releases.toArray())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + date + "\"}")
                .exchange();
    }

    /** Requests a plan's solve as the apps call: with their {@code Accept}. */
    private MvcTestResult requestSolve(String plan, String ifMatch, String body) {
        return mvc.post()
                .uri(PLANS + "/" + plan + "/solves")
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    /** An answer's media type, its parameters, such as a charset, left out. */
    private static MediaType mediaTypeOf(MvcTestResult answer) {
        MediaType sent = MediaType.parseMediaType(answer.getResponse().getContentType());
        return new MediaType(sent.getType(), sent.getSubtype());
    }

    /** The client the record of a plan's opening names: its {@code app} and {@code app_version}. */
    private Map<String, Object> clientRecordedFor(String plan) {
        return owner.sql("""
                        SELECT r.app, r.app_version
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE r.operation = 'openPlan' AND n.record_id = ?
                        """).param(UUID.fromString(plan)).query().singleRow();
    }

    /** Waits a bounded time, polling, until exactly one session waits for an advisory lock. */
    private void awaitOneSessionWaitingOnAnAdvisoryLock() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (countSessionsWaitingOnAdvisoryLock() != 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no session waited for the lane's lock within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** This statement runs outside a transaction, so each call reads the sessions' state afresh. */
    private int countSessionsWaitingOnAdvisoryLock() {
        return app.sql("""
                        SELECT count(*) FROM pg_catalog.pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND wait_event = 'advisory'
                        """).query(Integer.class).single();
    }

    /** Waits a bounded time for another thread's step. */
    private static void waitFor(CompletableFuture<Void> step) {
        try {
            step.get(RACE_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted while waiting for the other thread", interrupted);
        } catch (ExecutionException | TimeoutException failed) {
            throw new AssertionError("the other thread's step failed or never came", failed);
        }
    }

    private static String planIdOf(MvcTestResult opened) {
        assertThat(opened).hasStatus(HttpStatus.CREATED);
        return read(opened, "$.planId");
    }

    private static String traceIdOf(MvcTestResult result) {
        return read(result, "$.traceId");
    }

    /** One string of an answer's JSON body. */
    private static String read(MvcTestResult result, String path) {
        return JsonPath.read(bodyOf(result), path);
    }

    private static String bodyOf(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    private MvcTestResult getPlan(String plan) {
        return mvc.get().uri(PLANS + "/" + plan).exchange();
    }

    private MvcTestResult getSolveProgress(String job) {
        return mvc.get().uri("/api/v1/solve-jobs/" + job).exchange();
    }

    private String statusOf(String plan) {
        return read(getPlan(plan), "$.status.kind");
    }

    /** A job's search limit, in seconds. */
    private int limitOf(String job) {
        return JsonPath.read(bodyOf(getSolveProgress(job)), "$.limitSeconds");
    }

    /** What the API doesn't show of a job: the lane it waits in, and its solver. */
    private Map<String, Object> laneAndSolverOf(String job) {
        return owner.sql("SELECT lane, solver FROM planning.solve_job WHERE id = ?")
                .param(UUID.fromString(job))
                .query()
                .singleRow();
    }

    private List<String> recordedOutcomes(String traceId) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(traceId)
                .query(String.class)
                .list();
    }

    /** The records the call's audit records name, each as its kind and its ID. */
    private List<Map<String, Object>> namedRecords(String traceId) {
        return owner.sql("""
                        SELECT n.kind, n.record_id
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE r.trace_id = ?
                        """).param(traceId).query().listOfRows();
    }

    private void endEveryUnfinishedDailyJob() {
        owner.sql("""
                UPDATE planning.solve_job
                SET phase = 'FAILED', failure_reason = 'INTERRUPTED', ended_at = requested_at,
                    claimed_at = NULL, search_started_at = NULL, version = version + 1
                WHERE lane = 'DAILY' AND phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING')
                """).update();
    }

    /** Plants a queued daily job of no plan of these tests', so the lane fills without a solve. */
    private void queueADailyJob(UUID job) {
        owner.sql("""
                        INSERT INTO planning.solve_job
                            (id, version, plan_id, lane, solver, solve_limit, seed, requested_at, phase)
                        VALUES (?, 0, ?, 'DAILY', 'ortools', 45000000000, 7, now(), 'QUEUED')
                        """).params(job, job).update();
    }

    private int countJobsOf(String plan) {
        return owner.sql("SELECT count(*) FROM planning.solve_job WHERE plan_id = ?")
                .param(UUID.fromString(plan))
                .query(Integer.class)
                .single();
    }

    private static LocalDate dateOf(int n) {
        return FIRST_DATE.plusDays(n);
    }
}
