package com.dispatchflow.planning.adapter.in.web;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routeId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.stopId;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.adapter.out.persistence.plan.StoredPlans;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveJobRepository;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.drop.ExclusionCause;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanDescription;
import com.dispatchflow.planning.domain.plan.PlanningFixtures.PlanBuilder;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.planning.domain.plan.QueuedJobs;
import com.dispatchflow.planning.domain.plan.RemovalCause;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolvedRoute;
import com.dispatchflow.planning.domain.solution.SolvedStop;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.ValidationReport;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.method.ControllerAdviceBean;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The planning screen's four reads through the generated interfaces, as the stand-in Dispatcher,
 * against PostgreSQL (#214): a date's plans, a plan, a solve's progress and a route's line. The plans
 * are stored through the aggregate's commands, so what comes back is what a solve applied.
 *
 * <p>A route's line here is one with no stops, which needs no depot or order. Those are Fleet's and
 * Customers &amp; Orders', whose services aren't built yet, so {@code RouteControllerTest} draws the
 * others over fakes. The database is shared and never cleaned, so each test keys its plan on a number
 * of its own and opens it for a date of its own.
 */
@IntegrationTest
class PlanReadsIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7264_0000L;
    private static final LocalDate FIRST_DATE = LocalDate.of(9_700, 1, 1);
    private static final String PLANS = "/api/v1/plans";
    private static final String NO_RECORD = "0194d6f0-0000-7000-8000-00000000dead";
    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private PlanRepository plans;

    @Autowired
    private SolveJobRepository jobs;

    @Autowired
    private Transactions transactions;

    @Autowired
    private ApplicationContext context;

    // --- getPlan

    @Test
    void GivenAReadyPlan_WhenGetPlan_ThenItsRoutesStopsAndDropsMatchTheAppliedResult() {
        Plan ready = planKeyed(1).ready();

        MvcTestResult answer = getPlan(ready.id());

        assertThat(answer).hasStatusOk();
        assertThat(answer).bodyJson().isStrictlyEqualTo("""
                        {
                          "planId": "%s",
                          "date": "%s",
                          "status": {"kind": "READY"},
                          "routes": [
                            {
                              "routeId": "%s", "index": 1, "vehicleId": "%s", "driverId": "%s", "withdrawn": false,
                              "leavesAt": "2027-06-15T04:00:00Z", "returnsAt": "2027-06-15T10:53:20Z",
                              "distanceMetres": 15000, "drivingSeconds": 1800,
                              "stops": [
                                {"stopId": "%s", "orderId": "%s", "attempt": 1, "plannedArrival": "2027-06-15T05:00:00Z"},
                                {"stopId": "%s", "orderId": "%s", "attempt": 1, "plannedArrival": "2027-06-15T05:20:00Z"}
                              ]
                            },
                            {
                              "routeId": "%s", "index": 2, "vehicleId": "%s", "driverId": "%s", "withdrawn": false,
                              "leavesAt": "2027-06-15T04:00:00Z", "returnsAt": "2027-06-15T10:53:20Z",
                              "distanceMetres": 10000, "drivingSeconds": 1200,
                              "stops": [
                                {"stopId": "%s", "orderId": "%s", "attempt": 1, "plannedArrival": "2027-06-15T05:00:00Z"}
                              ]
                            }
                          ],
                          "dropped": [
                            {"orderId": "%s", "attempt": 1, "reason": {"kind": "DISPLACED"}},
                            {"orderId": "%s", "attempt": 1, "reason": {"kind": "MISSING_LOCATION"}}
                          ],
                          "excluded": [],
                          "ruleCheck": "EVERY_RULE_KEPT"
                        }
                        """.formatted(
                        ready.id().value(),
                        ready.date().value(),
                        routeId(ready, V1).value(),
                        V1.value(),
                        D1.value(),
                        stopId(ready, O1).value(),
                        O1.value(),
                        stopId(ready, O2).value(),
                        O2.value(),
                        routeId(ready, V2).value(),
                        V2.value(),
                        D2.value(),
                        stopId(ready, O3).value(),
                        O3.value(),
                        PlanDescription.of(ready).dropped().get(0).order().value(),
                        PlanDescription.of(ready).dropped().get(1).order().value()));
    }

    @Test
    void GivenAReadyPlan_WhenGetPlan_ThenTheETagIsItsStoredVersion() {
        Plan ready = planKeyed(2).ready();

        assertThat(getPlan(ready.id()))
                .headers()
                .hasValue(HttpHeaders.ETAG, "\"" + ready.version().value() + "\"");
    }

    /** The demo's dropped order: FR-144's "weighs 450 kg; the largest vehicle carries 400 kg". */
    @Test
    void GivenAnOrderNoVehicleCanCarry_WhenGetPlan_ThenItsDropHasItsWeightAndTheLargestCapacity() {
        DroppedOrder tooHeavy = new DroppedOrder(
                O2,
                Attempt.of(2),
                new DropReason.Capacity(kilograms("450"), litres("900.5"), kilograms("400"), litres("2000")));
        Plan ready = planKeyed(3)
                .solvedAs(solution(List.of(solvedRoute(V1, D1, O1)), List.of(tooHeavy)))
                .ready();

        MvcTestResult answer = getPlan(ready.id());
        assertThat(read(answer, "$.dropped[0].attempt", Integer.class)).isEqualTo(2);
        assertThat(read(answer, "$.dropped[0].reason", Map.class))
                .isEqualTo(Map.of(
                        "kind", "CAPACITY",
                        "weight", 450,
                        "volume", 900.5,
                        "largestWeightCapacity", 400,
                        "largestVolumeCapacity", 2000));
    }

    @Test
    void GivenAVehicleTheSolveLeftOut_WhenGetPlan_ThenItIsNamedWithItsCause() {
        ExcludedVehicle excluded = new ExcludedVehicle(V3, ExclusionCause.DEPOT_WITHOUT_LOCATION);
        Plan ready = planKeyed(4)
                .solvedAs(ValidatedSolution.of(
                        ValidationReport.of(List.of(), List.of(solvedRoute(V1, D1, O1)), List.of(), List.of(excluded))))
                .ready();

        assertThat(read(getPlan(ready.id()), "$.excluded", List.class))
                .isEqualTo(List.of(Map.of("vehicleId", V3.value().toString(), "cause", "DEPOT_WITHOUT_LOCATION")));
    }

    /** Israel skips 02:00 on 26 March 2027 and repeats 01:00 on 31 October; the last case is past midnight. */
    @ParameterizedTest
    @CsvSource({
        "10, 2027-03-26, 28800, 2027-03-26T06:00:00Z",
        "11, 2027-10-31,  9000, 2027-10-30T23:30:00Z",
        "12, 2027-06-15, 90000, 2027-06-15T22:00:00Z"
    })
    void GivenAnArrivalOnAClockChangeDayOrPastMidnight_WhenGetPlan_ThenItIsTheExactInstantInUtc(
            int n, LocalDate date, long seconds, String instant) {
        SolveTime arrival = SolveTime.of(DeliveryDate.of(date), seconds);
        // Later than the arrival, as at a window not open yet, so neither can pass for it.
        SolveTime start = SolveTime.of(DeliveryDate.of(date), seconds + 1_200);
        SolveTime departure = SolveTime.of(DeliveryDate.of(date), seconds + 1_500);
        TravelLeg leg = TravelLeg.of(Duration.ofSeconds(60), 100);
        SolvedRoute route = new SolvedRoute(
                V1,
                D1,
                Optional.empty(),
                List.of(new SolvedStop(O1, Attempt.of(2), new StopPlan(StopTimes.of(arrival, start, departure), leg))));
        Plan ready = planKeyed(n).solvedAs(solution(List.of(route), List.of())).ready();

        MvcTestResult answer = getPlan(ready.id());
        assertThat(read(answer, "$.routes[0].stops[0].plannedArrival", String.class))
                .isEqualTo(instant);
        assertThat(read(answer, "$.routes[0].stops[0].attempt", Integer.class)).isEqualTo(2);
    }

    @Test
    void GivenAStopWithNoPlannedArrival_WhenGetPlan_ThenTheFieldIsLeftOut() {
        Plan published = planKeyed(13).publishedWithFacts();

        List<Map<String, Object>> stops = read(getPlan(published.id()), "$.routes[*].stops[*]", List.class);

        assertThat(stops)
                .filteredOn(stop -> !stop.containsKey("plannedArrival"))
                .hasSize(1);
        assertThat(stops).noneMatch(stop -> stop.containsValue(null));
    }

    @Test
    void GivenAWithdrawnRoute_WhenGetPlan_ThenItIsThereMarkedWithdrawn() {
        Plan published = planKeyed(14).publishedWithFacts();

        assertThat(read(getPlan(published.id()), "$.routes[*].withdrawn", List.class))
                .isEqualTo(List.of(true, false));
    }

    /** V1 was withdrawn after a stop, so it has no way to its end. V2 took a stop nobody has timed. */
    @Test
    void GivenRoutesTheValidatorHasNotTimedWhole_WhenGetPlan_ThenTheirDistanceAndDrivingTimeAreLeftOut() {
        Plan published = planKeyed(18).publishedWithFacts();

        MvcTestResult answer = getPlan(published.id());

        List<Map<String, Object>> routes = read(answer, "$.routes[*]", List.class);
        assertThat(routes)
                .hasSize(2)
                .noneMatch(route -> route.containsKey("distanceMetres") || route.containsKey("drivingSeconds"));
    }

    /** Its last hand-over broke the new driver's shift, which the dispatcher confirmed (FR-304). */
    @Test
    void GivenABrokenShiftConfirmedAtAHandOver_WhenGetPlan_ThenNoRuleIsSaidToBeBroken() {
        Plan published = planKeyed(26).publishedWithFacts();

        assertThat(read(getPlan(published.id()), "$.ruleCheck", String.class)).isEqualTo("EVERY_RULE_KEPT");
    }

    @Test
    void GivenAStopTakenOffAReadyPlan_WhenGetPlan_ThenItsRouteIsNotYetCheckedAndHasNoDistance() {
        Plan ready = planKeyed(19).ready();
        StoredPlans stored = new StoredPlans(plans, transactions);
        stored.changeAndSave(
                ready,
                plan -> plan.removeStopOf(
                        O1, Attempt.FIRST, RemovalCause.ORDER_CANCELLED, Instant.parse("2027-06-15T04:10:00Z")));

        MvcTestResult answer = getPlan(ready.id());

        List<Map<String, Object>> routes = read(answer, "$.routes[*]", List.class);
        assertThat(routes.get(0)).doesNotContainKeys("distanceMetres", "drivingSeconds");
        assertThat(routes.get(1)).containsEntry("distanceMetres", 10_000).containsEntry("drivingSeconds", 1_200);
        assertThat(read(answer, "$.ruleCheck", String.class)).isEqualTo("NOT_YET_CHECKED");
    }

    @Test
    void GivenAReadyPlanWithAnOpenViolation_WhenGetPlan_ThenTheRuleCheckSaysRulesBroken() {
        Plan edited = planKeyed(24).readyEdited();

        assertThat(read(getPlan(edited.id()), "$.ruleCheck", String.class)).isEqualTo("RULES_BROKEN");
    }

    @Test
    void GivenADraftWithNoRoute_WhenGetPlan_ThenThereIsNoRuleCheck() {
        Plan draft = planKeyed(23).draft();

        assertThat(read(getPlan(draft.id()), "$", Map.class)).doesNotContainKey("ruleCheck");
    }

    /** The models name their kind, and Jackson's type property names it too: it must be written once. */
    @Test
    void GivenValuesOfSeveralKinds_WhenGetPlan_ThenNoPropertyIsWrittenTwice() {
        MvcTestResult answer = getPlan(planKeyed(15).solvingAgain().id());
        JsonMapper strict = JsonMapper.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .build();

        assertThat(strict.readTree(bodyOf(answer)).path("status").path("kind").asString())
                .isEqualTo("SOLVING");
    }

    @Test
    void GivenThePlansOwnTagAsIfNoneMatch_WhenGetPlan_Then304WithNoBody() {
        Plan ready = planKeyed(16).ready();

        MvcTestResult answer = mvc.get()
                .uri(PLANS + "/" + ready.id().value())
                .header(HttpHeaders.IF_NONE_MATCH, "\"" + ready.version().value() + "\"")
                .exchange();

        assertThat(answer).hasStatus(HttpStatus.NOT_MODIFIED);
        assertThat(bodyOf(answer)).isEmpty();
    }

    /** {@code If-Match} guards a change, so it means nothing on a read, and Spring ignores it there. */
    @Test
    void GivenAnOlderTagAsIfMatch_WhenGetPlan_ThenThePlanComesWithItsCurrentTag() {
        Plan ready = planKeyed(17).ready();

        MvcTestResult answer = mvc.get()
                .uri(PLANS + "/" + ready.id().value())
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .exchange();

        assertThat(answer).hasStatusOk();
        assertThat(answer)
                .headers()
                .hasValue(HttpHeaders.ETAG, "\"" + ready.version().value() + "\"");
    }

    // --- listPlansOnDate

    @Test
    void GivenACancelledPlanAndADraft_WhenListPlansOnDate_ThenTheyComeOldestFirst() {
        Plan cancelled = planKeyed(20).cancelled();
        PlanId second = PlanId.of(new UUID(KEY_PREFIX + 21, 1));
        Instant reopened = PlanDescription.of(cancelled).openedAt().plusMillis(3_600_500);
        new StoredPlans(plans, transactions)
                .add(Plan.open(
                        second,
                        cancelled.date(),
                        PlansOnDate.none(),
                        cancelled.date().value(),
                        reopened));

        MvcTestResult answer = listPlans(cancelled.date().value().toString());

        assertThat(answer).hasStatusOk();
        assertThat(read(answer, "$.date", String.class))
                .isEqualTo(cancelled.date().value().toString());
        assertThat(read(answer, "$.plans[*].planId", List.class))
                .isEqualTo(List.of(
                        cancelled.id().value().toString(), second.value().toString()));
        assertThat(read(answer, "$.plans[*].status.kind", List.class)).isEqualTo(List.of("CANCELLED", "DRAFT"));
        assertThat(read(answer, "$.plans[1].openedAt", String.class))
                .isEqualTo(reopened.toString())
                .endsWith(".500Z");
    }

    @Test
    void GivenADateWithNoPlan_WhenListPlansOnDate_ThenTheListIsEmpty() {
        MvcTestResult answer = listPlans(dateOf(22).toString());

        assertThat(answer).hasStatusOk();
        assertThat(read(answer, "$.plans", List.class)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0000-06-15", "+10000-01-01"})
    void GivenAYearOutside1To9999_WhenListPlansOnDate_Then422DateOutOfRange(String date) {
        MvcTestResult answer = listPlans(date);

        assertThat(answer).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(answer, "$.code", String.class)).isEqualTo("DATE_OUT_OF_RANGE");
    }

    @Test
    void GivenNoDate_WhenListPlansOnDate_Then400MissingParameter() {
        MvcTestResult answer = mvc.get().uri(PLANS).exchange();

        assertThat(answer).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(answer, "$.errors[0].code", String.class)).isEqualTo("MISSING_PARAMETER");
        assertThat(read(answer, "$.errors[0].parameter", Map.class)).isEqualTo(Map.of("name", "date", "in", "query"));
    }

    // --- getSolveProgress

    @Test
    void GivenAFailedJob_WhenGetSolveProgress_ThenItsReasonIsShown() {
        JobId job = JobId.of(new UUID(KEY_PREFIX + 30, 1));
        // The listener of a job's end looks for its plan: a draft waits for no job, so it stays as it is.
        PlanId plan = planKeyed(30).draft().id();
        Instant requested = Instant.parse("2027-06-15T05:00:00Z");
        transactions.inTransaction(() -> {
            SolveJob failed = QueuedJobs.queue(job, plan, Lane.DAILY, requested);
            failed.fail(SolveFailure.of(SolveFailureReason.ROAD_NETWORK_UNAVAILABLE), requested.plusMillis(1_250));
            jobs.add(failed);
        });

        MvcTestResult answer = getSolveProgress(job.value().toString());

        assertThat(answer).hasStatusOk();
        assertThat(read(answer, "$.jobId", String.class)).isEqualTo(job.value().toString());
        assertThat(read(answer, "$.planId", String.class))
                .isEqualTo(plan.value().toString());
        assertThat(read(answer, "$.limitSeconds", Integer.class)).isEqualTo(60);
        assertThat(read(answer, "$.requestedAt", String.class)).isEqualTo("2027-06-15T05:00:00Z");
        assertThat(read(answer, "$.phase", Map.class))
                .isEqualTo(Map.of(
                        "kind", "FAILED",
                        "failureReason", "ROAD_NETWORK_UNAVAILABLE",
                        "endedAt", "2027-06-15T05:00:01.250Z"));
        assertThat(read(answer, "$.asOf", String.class))
                .matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d{3})?Z");
    }

    // --- getRouteShape

    @Test
    void GivenARouteWithNoStops_WhenGetRouteShape_ThenItsIndexComesWithAnEmptyLine() {
        Plan ready = planKeyed(40)
                .solvedAs(solution(List.of(solvedRoute(V1, D1, O1), solvedRoute(V2, D2)), List.of()))
                .ready();
        String route = routeId(ready, V2).value().toString();

        MvcTestResult answer = getRouteShape(route);

        assertThat(answer).hasStatusOk();
        assertThat(read(answer, "$", Map.class)).isEqualTo(Map.of("routeId", route, "index", 2, "line", List.of()));
    }

    // --- every read

    @ParameterizedTest
    @CsvSource({"/plans/%s, Plan", "/solve-jobs/%s, SolveJob", "/routes/%s/shape, Route"})
    void GivenNoRecordWithTheId_WhenItIsRead_Then404NamingItsKind(String path, String kind) {
        MvcTestResult answer =
                mvc.get().uri("/api/v1" + path.formatted(NO_RECORD)).exchange();

        assertThat(answer).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(answer, "$.code", String.class)).isEqualTo("NOT_FOUND");
        assertThat(read(answer, "$.params", Map.class)).isEqualTo(Map.of("kind", kind, "id", NO_RECORD));
    }

    @ParameterizedTest
    @CsvSource(
            ignoreLeadingAndTrailingWhitespace = false,
            value = {
                "/plans/{value},planId,path,not-an-id",
                "/plans/{value},planId,path,1-1-1-1-1",
                "/plans/{value},planId,path, 0194d6f0-0000-7000-8000-00000000dead ",
                "/solve-jobs/{value},jobId,path,1-1-1-1-1",
                "/routes/{value}/shape,routeId,path,1-1-1-1-1",
                "/plans?date={value},date,query,15-06",
                "/plans?date={value},date,query,2035-05-07T10:00:00",
                "/plans?date={value},date,query,2035-05-07Z",
                "/plans?date={value},date,query,2035-05-07+03:00",
                "/plans?date={value},date,query, 2035-05-07 ",
                "/plans?date={value},date,query,+02035-05-07",
                "/plans?date={value}&date=2035-05-08,date,query,2035-05-07",
                "/plans?date={value},date,query,''"
            })
    void GivenAnIdOrADateOfAnotherForm_WhenItIsRead_Then400NamingTheParameter(
            String path, String parameter, String place, String value) {
        MvcTestResult answer = mvc.get().uri("/api/v1" + path, value).exchange();

        assertThat(answer).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(answer, "$.code", String.class)).isEqualTo("INVALID_REQUEST");
        assertThat(read(answer, "$.errors[0].code", String.class)).isEqualTo("WRONG_TYPE");
        assertThat(read(answer, "$.errors[0].parameter", Map.class)).isEqualTo(Map.of("name", parameter, "in", place));
    }

    /** RFC 9562 has an ID's hexadecimal digits read in either case. */
    @Test
    void GivenAnIdInCapitals_WhenItIsRead_ThenItIsTheSameRecord() {
        Plan draft = planKeyed(51).draft();

        MvcTestResult answer = mvc.get()
                .uri(PLANS + "/" + draft.id().value().toString().toUpperCase(Locale.ROOT))
                .exchange();

        assertThat(answer).hasStatusOk();
        assertThat(read(answer, "$.planId", String.class))
                .isEqualTo(draft.id().value().toString());
    }

    @Test
    void GivenEachRead_WhenItAnswers_ThenNoBrowserKeepsItAndNoProxyRewritesIt() {
        Plan ready = planKeyed(50).ready();

        assertThat(List.of(
                        getPlan(ready.id()),
                        listPlans(ready.date().value().toString()),
                        getSolveProgress(NO_RECORD),
                        getRouteShape(NO_RECORD)))
                .allSatisfy(answer ->
                        assertThat(answer).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM));
    }

    /** Asked after {@code web}'s, it would never be: the handler of the unexpected takes any exception. */
    @Test
    void GivenTheWholeApplication_WhenItsErrorHandlersAreOrdered_ThenPlanningsComesBeforeWebs() {
        assertThat(ControllerAdviceBean.findAnnotatedBeans(context))
                .extracting(advice -> advice.getBeanType().getSimpleName())
                .containsSubsequence(
                        "PlanningErrorHandler", "ContractErrorHandler", "KernelErrorHandler", "UnexpectedErrorHandler");
    }

    // --- calls and values

    private MvcTestResult getPlan(PlanId plan) {
        return mvc.get().uri(PLANS + "/" + plan.value()).exchange();
    }

    /** The date is a template variable, so a {@code +} in it is sent as itself and not as a space. */
    private MvcTestResult listPlans(String date) {
        return mvc.get().uri(PLANS + "?date={date}", date).exchange();
    }

    private MvcTestResult getSolveProgress(String job) {
        return mvc.get().uri("/api/v1/solve-jobs/" + job).exchange();
    }

    private MvcTestResult getRouteShape(String route) {
        return mvc.get().uri("/api/v1/routes/" + route + "/shape").exchange();
    }

    private static <T> T read(MvcTestResult answer, String path, Class<T> type) {
        return type.cast(JsonPath.read(bodyOf(answer), path));
    }

    private static String bodyOf(MvcTestResult answer) {
        try {
            return answer.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    private static ValidatedSolution solution(List<SolvedRoute> routes, List<DroppedOrder> dropped) {
        return ValidatedSolution.of(ValidationReport.of(List.of(), routes, dropped, List.of()));
    }

    private static Weight kilograms(String amount) {
        return Weight.kilograms(new BigDecimal(amount));
    }

    private static Volume litres(String amount) {
        return Volume.litres(new BigDecimal(amount));
    }

    private PlanBuilder planKeyed(int n) {
        return aPlan().keyed(KEY_PREFIX + n, DeliveryDate.of(dateOf(n))).savedBy(new StoredPlans(plans, transactions));
    }

    private static LocalDate dateOf(int n) {
        return FIRST_DATE.plusDays(n);
    }
}
