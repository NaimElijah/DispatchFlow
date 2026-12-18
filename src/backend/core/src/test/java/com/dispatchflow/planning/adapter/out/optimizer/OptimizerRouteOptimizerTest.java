package com.dispatchflow.planning.adapter.out.optimizer;

import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O3;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.OFF_DUTY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.ORDINARY_DAY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.SPRING_FORWARD;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V2;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.solution.ObjectiveTerms;
import com.dispatchflow.planning.domain.solution.RoutePlan;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.SolvedRoute;
import com.dispatchflow.planning.domain.solution.SolvedStop;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.planning.domain.solution.StopTimes;
import com.dispatchflow.planning.domain.solution.TravelLeg;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.out.optimizer.OptimizerJson;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.slf4j.MDC;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;

/**
 * Planning's optimizer adapter against a stub optimizer on loopback (#198): what it sends for a daily
 * solve, and what it makes of each answer, status and failure the contract and ADR-051 name. No
 * Spring context and no database. The stub answers in the contract's own shapes.
 */
class OptimizerRouteOptimizerTest {

    private static final String SOLVE = "/v1/solve";
    private static final String PROBLEM_JSON = "application/problem+json";

    /** A grace in milliseconds, so the timeout test waits the 5-second limit and no more (ADR-051). */
    private static final String SHORT_GRACE = "200ms";

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    /** Text an answer carries that no log line may repeat (NFR-19). */
    private static final String ANSWER_TEXT = "Rehov Herzl 7, entrance code 4411";

    @RegisterExtension
    static final WireMockExtension optimizer = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OptimizerRouteOptimizer.class);

    @AfterEach
    void clearTheTraceId() {
        MDC.remove(Problems.TRACE_ID);
    }

    // ---------------------------------------------------------------------------- the request

    @Test
    void GivenADailySolve_WhenSent_ThenItIsTheContractsRequestByPosition() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        JSONAssert.assertEquals("""
                {
                  "solver": "ortools",
                  "seed": 4242,
                  "budget": {"kind": "TIME_LIMIT", "seconds": 45},
                  "inputs": {
                    "matrix": {
                      "locationCount": 3,
                      "durations": "AAAAAKQBAAD/////mgEAAAAAAAAsAQAA/////zYBAAAAAAAA",
                      "distances": "AAAAAKwNAAD/////SA0AAAAAAADECQAA/////ygKAAAAAAAA"
                    },
                    "orders": [
                      {"locationIndex": 1, "weightKilograms": 12.5, "volumeLitres": 40, "serviceSeconds": 300,
                       "windowStart": 36000, "windowEnd": 43200, "priority": 3, "leaveAtDoor": false,
                       "outsideServiceArea": false, "pin": {"kind": "TO_VEHICLE", "vehicleIndex": 0}},
                      {"locationIndex": 2, "weightKilograms": 20, "volumeLitres": 60, "serviceSeconds": 600,
                       "windowStart": 46800, "windowEnd": 54000, "priority": 1, "leaveAtDoor": true,
                       "outsideServiceArea": true, "pin": {"kind": "TARGET_NOT_SENT"}},
                      {"locationIndex": null, "weightKilograms": 1, "volumeLitres": 2, "serviceSeconds": 120,
                       "windowStart": 32400, "windowEnd": 61200, "priority": 5, "leaveAtDoor": false,
                       "outsideServiceArea": false}
                    ],
                    "depots": [{"locationIndex": 0, "hours": {"opens": 25200, "closes": 72000}}],
                    "vehicles": [
                      {"startDepotIndex": 0, "endDepotIndex": 0, "weightCapacityKilograms": 800,
                       "volumeCapacityLitres": 6000, "driverIndex": 0},
                      {"startDepotIndex": 0, "endDepotIndex": 0, "weightCapacityKilograms": 500,
                       "volumeCapacityLitres": 4000, "driverIndex": 1}
                    ],
                    "drivers": [{"shiftStart": 28800, "shiftEnd": 57600}, {"shiftStart": 32400, "shiftEnd": 61200}],
                    "orderIndexesRemovedByDispatcher": [2],
                    "travel": {
                      "buckets": [{"start": 25200, "end": 34200, "factor": 1.3}, {"start": 55800, "end": 66600, "factor": 1.3}],
                      "offPeakFactor": 1,
                      "bufferFraction": 0.1
                    },
                    "dayLengthSeconds": 86400,
                    "fixedVehicleCostSeconds": 0,
                    "doorWindowRate": 10,
                    "breaksReserved": false,
                    "departureAllowanceSeconds": 900
                  }
                }
                """, sentBody(), JSONCompareMode.STRICT);
    }

    @Test
    void GivenAMatrix_WhenSent_ThenItIsBase64LittleEndianInt32() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        JsonNode matrix = sent().get("inputs").get("matrix");
        assertThat(littleEndianInt32(matrix.get("durations").asString()))
                .containsExactly(0, 420, -1, 410, 0, 300, -1, 310, 0);
        assertThat(littleEndianInt32(matrix.get("distances").asString()))
                .containsExactly(0, 3_500, -1, 3_400, 0, 2_500, -1, 2_600, 0);
    }

    @Test
    void GivenOrdersInsideAndOutsideTheServiceArea_WhenSent_ThenEachCarriesItsFlag() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        JsonNode orders = sent().get("inputs").get("orders");
        assertThat(orders.get(0).get("outsideServiceArea").asBoolean()).isFalse();
        assertThat(orders.get(1).get("outsideServiceArea").asBoolean()).isTrue();
    }

    @Test
    void GivenTheBufferAndTheAllowance_WhenSent_ThenAFractionAndSeconds() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        JsonNode inputs = sent().get("inputs");
        assertThat(inputs.get("travel").get("bufferFraction").decimalValue()).isEqualByComparingTo("0.1");
        assertThat(inputs.get("departureAllowanceSeconds").asLong()).isEqualTo(900);
    }

    @Test
    void GivenAClockChangeDay_WhenSent_ThenTimesAreElapsedSecondsOfA23HourDay() throws Exception {
        answer(okJson(SOLVED.replace("36000", "32400")));

        adapter().solve(DailyRequests.on(SPRING_FORWARD, DailyRequests.LIMIT));

        JsonNode inputs = sent().get("inputs");
        assertThat(inputs.get("dayLengthSeconds").asLong()).isEqualTo(82_800);
        // 10:00 comes 9 hours after midnight once 02:00 has jumped to 03:00 (ADR-088).
        assertThat(inputs.get("orders").get(0).get("windowStart").asLong()).isEqualTo(32_400);
        assertThat(inputs.get("depots").get(0).get("hours").get("opens").asLong())
                .isEqualTo(21_600);
    }

    // ---------------------------------------------------------------------------- the answers

    @Test
    void GivenASolvedAnswer_WhenSolve_ThenSolvedWithItsRoutesDropsAndStats() {
        answer(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isInstanceOfSatisfying(DailyAnswer.Solved.class, solved -> {
            assertThat(solved.solution().routes())
                    .containsExactly(
                            new SolvedRoute(
                                    V1,
                                    D1,
                                    Optional.of(new RoutePlan(
                                            time(36_000), time(37_130), TravelLeg.of(Duration.ofSeconds(410), 3_400))),
                                    List.of(new SolvedStop(
                                            O1,
                                            Attempt.of(1),
                                            new StopPlan(
                                                    StopTimes.of(time(36_420), time(36_420), time(36_720)),
                                                    TravelLeg.of(Duration.ofSeconds(420), 3_500))))),
                            new SolvedRoute(V2, D2, Optional.empty(), List.of()));
            assertThat(solved.solution().dropped())
                    .containsExactly(
                            new DroppedOrder(
                                    O2,
                                    Attempt.of(2),
                                    new DropReason.PinNotHonoured(new PinTarget.ToDriver(OFF_DUTY), true)),
                            new DroppedOrder(O3, Attempt.of(1), new DropReason.MissingLocation()));
            assertThat(solved.solution().excluded()).isEmpty();
            assertThat(solved.objective())
                    .isEqualTo(new ObjectiveTerms(
                            Duration.ofSeconds(830),
                            Duration.ofMillis(7_200_500),
                            Duration.ZERO,
                            Duration.ZERO,
                            Duration.ZERO,
                            Duration.ZERO,
                            Duration.ZERO));
            assertThat(solved.stats())
                    .isEqualTo(new SolveStats(
                            "9.15.6755",
                            Optional.of(new SolveStats.Reached(SolveStats.Counted.SOLUTIONS, 17)),
                            Duration.ofMillis(44_250)));
        });
    }

    @Test
    void GivenAnIdleVehicle_WhenSolve_ThenItsRouteHasNoPlan() {
        answer(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().routes().get(1))
                                .isEqualTo(new SolvedRoute(V2, D2, Optional.empty(), List.of())));
    }

    @Test
    void GivenAPinToADriverNotRostered_WhenSolve_ThenItsDropNamesThatDriver() throws Exception {
        answer(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(sent().get("inputs")
                        .get("orders")
                        .get(1)
                        .get("pin")
                        .get("kind")
                        .asString())
                .isEqualTo("TARGET_NOT_SENT");
        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().dropped().get(0).reason())
                                .isEqualTo(new DropReason.PinNotHonoured(new PinTarget.ToDriver(OFF_DUTY), true)));
    }

    @Test
    void GivenACapacityDrop_WhenMapped_ThenItsFactKeepsWeightAndLargestCapacity() {
        answer(okJson(SOLVED.replace("""
                {"kind": "MISSING_LOCATION"}""", """
                {"kind": "CAPACITY", "weightKilograms": 1, "volumeLitres": 2,
                 "largestWeightCapacityKilograms": 800, "largestVolumeCapacityLitres": 6000}""")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().dropped().get(1).reason())
                                .isEqualTo(new DropReason.Capacity(
                                        Weight.kilograms(new BigDecimal("1")),
                                        Volume.litres(new BigDecimal("2")),
                                        Weight.kilograms(new BigDecimal("800")),
                                        Volume.litres(new BigDecimal("6000")))));
    }

    @Test
    void GivenTimedDrops_WhenMapped_ThenEachKeepsItsLimitAndEarliestTime() {
        answer(okJson(SOLVED.replace("""
                {"kind": "MISSING_LOCATION"}""", """
                {"kind": "SHIFT", "latestReturn": 57600, "earliestReturn": 58200}""")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().dropped().get(1).reason())
                                .isEqualTo(new DropReason.Shift(DaySeconds.of(ORDINARY_DAY, 57_600), time(58_200))));
    }

    @Test
    void GivenViolations_WhenSolve_ThenValidatorRejectedWithEveryViolation() {
        answer(okJson("""
                {"kind": "REJECTED",
                 "violations": [
                   {"rule": "BR-05", "vehicleIndex": 0, "kilograms": 2.5},
                   {"rule": "BR-06", "driverIndex": 1, "seconds": 600},
                   {"rule": "BR-07", "orderIndex": 0}
                 ],
                 "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                           "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 45,
                           "reached": {"kind": "ITERATION_LIMIT", "iterations": 1200}}}
                """));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isEqualTo(new DailyAnswer.Failed(
                        SolveFailure.rejected(List.of(
                                new Violation(
                                        RuleCode.of("BR-05"),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.of(V1),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.of(new BigDecimal("2.5")),
                                        Optional.empty()),
                                new Violation(
                                        RuleCode.of("BR-06"),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.of(D2),
                                        Optional.of(Duration.ofSeconds(600)),
                                        Optional.empty(),
                                        Optional.empty()),
                                Violation.onOrder(RuleCode.ORDER_ONCE, O1))),
                        Optional.of(new SolveStats(
                                "9.15.6755",
                                Optional.of(new SolveStats.Reached(SolveStats.Counted.ITERATIONS, 1_200)),
                                Duration.ofSeconds(45)))));
    }

    @Test
    void GivenNoSolutionWithinBudget_WhenSolve_ThenFailedWithThatReason() {
        answer(okJson(failed("NO_SOLUTION_WITHIN_BUDGET")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isEqualTo(new DailyAnswer.Failed(
                        SolveFailure.of(SolveFailureReason.NO_SOLUTION_WITHIN_BUDGET),
                        Optional.of(new SolveStats("9.15.6755", Optional.empty(), Duration.ofSeconds(45)))));
    }

    @Test
    void GivenTheSolverFailed_WhenSolve_ThenFailedWithThatReasonAndNeverAsRejected() {
        answer(okJson(failed("SOLVER_FAILED")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Failed.class,
                        failed -> assertThat(failed.failure())
                                .isEqualTo(SolveFailure.of(SolveFailureReason.SOLVER_FAILED)));
    }

    // ---------------------------------------------------------------------------- answers it can't map

    @Test
    void GivenAnUnknownExclusionCause_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(SOLVED.replace(
                "\"excludedVehicles\": []",
                "\"excludedVehicles\": [{\"vehicleIndex\": 1, \"cause\": \"WENT_FISHING\"}]")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.UNKNOWN_VALUE)
                        .containsEntry("subject", "WENT_FISHING"));
    }

    @Test
    void GivenAnUnknownFailureReason_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(failed("OUT_OF_MEMORY")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnIndexOutsideTheRequest_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(SOLVED.replace("\"vehicleIndex\": 1", "\"vehicleIndex\": 7")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.INDEX_OUT_OF_RANGE)
                        .containsEntry("subject", "vehicleIndex"));
    }

    @Test
    void GivenASolvedAnswerWithoutItsReachedCount_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(SOLVED.replace(", \"reached\": {\"kind\": \"SOLUTION_LIMIT\", \"solutions\": 17}", "")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnUnknownDropKind_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(SOLVED.replace("MISSING_LOCATION", "ABDUCTED_BY_ALIENS")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnIdleRouteWithTimes_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson(SOLVED.replace("\"stops\": [], \"leavesAt\": null", "\"stops\": [], \"leavesAt\": 36000")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAStopTheDomainRefuses_WhenSolve_ThenOptimizerUnavailable() {
        // Served before it is reached: StopTimes refuses it.
        answer(okJson(SOLVED.replace("\"start\": 36420", "\"start\": 36000")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.VALUE_REFUSED)
                        .containsEntry("subject", "INVALID_STOP_TIMES"));
    }

    @Test
    void GivenABodyThatIsNoOutcome_WhenSolve_ThenOptimizerUnavailable() {
        answer(okJson("{\"routes\": \"" + ANSWER_TEXT + "\"}"));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    // ---------------------------------------------------------------------------- refusals and outages

    @Test
    void GivenARefusal_WhenSolve_ThenOptimizerRefusedRequestWithItsCode() {
        answer(problem(422, "UNKNOWN_SOLVER"));

        assertThatThrownBy(() -> adapter().solve(DailyRequests.ordinaryDay()))
                .isInstanceOfSatisfying(
                        OptimizerRefusedRequest.class,
                        refused -> assertThat(refused.code()).isEqualTo("UNKNOWN_SOLVER"));
    }

    @Test
    void GivenAnInvalidRequest_WhenSolve_ThenOptimizerRefusedRequestWithItsCode() {
        answer(problem(400, "INVALID_REQUEST"));

        assertThatThrownBy(() -> adapter().solve(DailyRequests.ordinaryDay()))
                .isInstanceOfSatisfying(
                        OptimizerRefusedRequest.class,
                        refused -> assertThat(refused.code()).isEqualTo("INVALID_REQUEST"));
    }

    @Test
    void GivenARefusalWithNoProblem_WhenSolve_ThenOptimizerUnavailable() {
        answer(aResponse().withStatus(422).withBody(ANSWER_TEXT));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenALaneNotReady_WhenSolve_ThenOptimizerUnavailableAndNoRetry() {
        answer(problem(503, "LANE_NOT_READY"));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        optimizer.verify(1, postRequestedFor(urlEqualTo(SOLVE)));
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("status", 503)
                        .containsEntry("job", DailyRequests.JOB.value()));
    }

    @Test
    void GivenASolveTimeout_WhenSolve_ThenOverran() {
        answer(problem(504, "SOLVE_TIMEOUT"));

        assertThat(adapter().solve(DailyRequests.ordinaryDay()))
                .isEqualTo(failedWithoutStats(SolveFailureReason.OVERRAN));
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 500})
    void GivenAStatusTheContractDoesNotAnswerSolveWith_WhenSolve_ThenOptimizerUnavailable(int status) {
        // A 404 is what an optimizer that doesn't serve the operation yet answers (ADR-195).
        answer(aResponse().withStatus(status).withBody(ANSWER_TEXT));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenTheOptimizerIsDown_WhenSolve_ThenOptimizerUnavailable() throws IOException {
        String nobodyListens = "http://127.0.0.1:" + freePort();

        DailyAnswer answer = adapter(nobodyListens, SHORT_GRACE).solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", "UNREACHABLE"));
    }

    @Test
    void GivenTheConnectionDropsBeforeTheAnswer_WhenSolve_ThenOptimizerUnavailable() {
        answer(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnAnswerPastTheTimeout_WhenSolve_ThenOverranAndNoRetry() {
        // The timeout is the limit plus the grace: 5 seconds and 200 milliseconds here.
        answer(okJson(SOLVED).withFixedDelay(7_000));
        SolveRequest shortest = DailyRequests.on(ORDINARY_DAY, SolveLimit.daily(Duration.ofSeconds(5)));

        DailyAnswer answer = adapter().solve(shortest);

        assertThat(answer).isEqualTo(failedWithoutStats(SolveFailureReason.OVERRAN));
        optimizer.verify(1, postRequestedFor(urlEqualTo(SOLVE)));
    }

    // ---------------------------------------------------------------------------- logs and traces

    @Test
    void GivenAnswersItCantUse_WhenSolve_ThenNoLogLineRepeatsTheirText() {
        SolveRequest request = DailyRequests.ordinaryDay();
        List<ResponseDefinitionBuilder> answers = List.of(
                okJson("{\"routes\": \"" + ANSWER_TEXT + "\"}"),
                okJson(failed(ANSWER_TEXT)),
                aResponse().withStatus(500).withBody(ANSWER_TEXT),
                aResponse().withStatus(422).withBody(ANSWER_TEXT),
                aResponse()
                        .withStatus(422)
                        .withHeader("Content-Type", PROBLEM_JSON)
                        .withBody("{\"type\": \"about:blank\", \"title\": \"" + ANSWER_TEXT + "\", \"status\": 422,"
                                + " \"code\": \"" + ANSWER_TEXT + "\", \"params\": {}, \"traceId\": \"" + TRACE_ID
                                + "\"}"));

        for (ResponseDefinitionBuilder each : answers) {
            answer(each);
            adapter().solve(request);
        }

        assertThat(logs.events()).hasSize(answers.size());
        assertThat(logs.events())
                .allSatisfy(line -> assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains("Herzl")));
    }

    @Test
    void GivenATraceIdInTheMdc_WhenSolve_ThenTheTraceparentCarriesIt() {
        answer(okJson(SOLVED));
        MDC.put(Problems.TRACE_ID, TRACE_ID);

        adapter().solve(DailyRequests.ordinaryDay());

        optimizer.verify(postRequestedFor(urlEqualTo(SOLVE))
                .withHeader(OptimizerRouteOptimizer.TRACEPARENT, matching("00-" + TRACE_ID + "-[0-9a-f]{16}-01")));
    }

    @Test
    void GivenNoTraceIdInTheMdc_WhenSolve_ThenNoTraceparentIsSent() {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        optimizer.verify(postRequestedFor(urlEqualTo(SOLVE)).withHeader(OptimizerRouteOptimizer.TRACEPARENT, absent()));
    }

    // ---------------------------------------------------------------------------- fixtures

    /** A solved answer to {@link DailyRequests#ordinaryDay()}: O1 on V1, V2 idle, O2 and O3 dropped. */
    private static final String SOLVED = """
            {"kind": "SOLVED",
             "routes": [
               {"vehicleIndex": 0, "driverIndex": 0,
                "stops": [{"orderIndex": 0, "arrival": 36420, "start": 36420, "departure": 36720,
                           "legIn": {"seconds": 420, "metres": 3500}}],
                "leavesAt": 36000, "returnsAt": 37130, "legToEnd": {"seconds": 410, "metres": 3400}},
               {"vehicleIndex": 1, "driverIndex": 1, "stops": [], "leavesAt": null, "returnsAt": null, "legToEnd": null}
             ],
             "drops": [
               {"orderIndex": 1, "reason": {"kind": "PIN_NOT_HONOURED", "pin": {"kind": "TARGET_NOT_SENT"}, "targetOut": true}},
               {"orderIndex": 2, "reason": {"kind": "MISSING_LOCATION"}}
             ],
             "excludedVehicles": [],
             "cost": {"travel": 830, "drops": 7200.5, "doorWindow": 0, "fixedVehicles": 0, "lateness": 0,
                      "orphanedStops": 0, "movedStops": 0, "total": 8030.5},
             "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                       "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 44.25, "reached": {"kind": "SOLUTION_LIMIT", "solutions": 17}}}
            """;

    private static String failed(String reason) {
        return """
                {"kind": "FAILED", "failureReason": "%s", "message": "ortools found nothing",
                 "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                           "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 45}}
                """.replace("%s", reason);
    }

    private static ResponseDefinitionBuilder problem(int status, String code) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", PROBLEM_JSON)
                .withBody("{\"type\": \"about:blank\", \"title\": \"Refused\", \"status\": " + status + ", \"code\": \""
                        + code + "\", \"params\": {}, \"traceId\": \"" + TRACE_ID + "\"}");
    }

    private static void answer(ResponseDefinitionBuilder response) {
        optimizer.resetAll();
        optimizer.stubFor(post(urlEqualTo(SOLVE)).willReturn(response));
    }

    private static OptimizerRouteOptimizer adapter() {
        return adapter(optimizer.baseUrl(), SHORT_GRACE);
    }

    private static OptimizerRouteOptimizer adapter(String baseUrl, String grace) {
        return new OptimizerRouteOptimizer(new OptimizerConnection(new MockEnvironment()
                .withProperty(OptimizerConnection.BASE_URL, baseUrl)
                .withProperty(OptimizerConnection.GRACE, grace)));
    }

    private static String sentBody() {
        return optimizer.findAll(postRequestedFor(urlEqualTo(SOLVE))).getFirst().getBodyAsString();
    }

    private static JsonNode sent() {
        return OptimizerJson.mapper().readTree(sentBody());
    }

    private static List<Integer> littleEndianInt32(String base64) {
        ByteBuffer bytes = ByteBuffer.wrap(Base64.getDecoder().decode(base64)).order(ByteOrder.LITTLE_ENDIAN);
        return IntStream.range(0, bytes.capacity() / Integer.BYTES)
                .mapToObj(cell -> bytes.getInt())
                .toList();
    }

    private static SolveTime time(long seconds) {
        return SolveTime.of(ORDINARY_DAY, seconds);
    }

    private static DailyAnswer unavailable() {
        return failedWithoutStats(SolveFailureReason.OPTIMIZER_UNAVAILABLE);
    }

    private static DailyAnswer failedWithoutStats(SolveFailureReason reason) {
        return new DailyAnswer.Failed(SolveFailure.of(reason), Optional.empty());
    }

    /** A port nothing listens on: one the system just handed out and took back. */
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
