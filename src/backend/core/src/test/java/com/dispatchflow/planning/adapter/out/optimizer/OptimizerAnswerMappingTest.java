package com.dispatchflow.planning.adapter.out.optimizer;

import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.FALL_BACK;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O3;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.OFF_DUTY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.ORDINARY_DAY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V2;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.O3_DROP;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.SOLVED;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.failedAnswer;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.rejectedAnswer;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.RuleCode;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.drop.ExclusionCause;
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
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

/**
 * What Planning's optimizer adapter makes of each answer the optimizer can give a daily solve:
 * what the core keeps of a solved, rejected or failed answer mapped to its values, and
 * every answer it can't map whole ending as <em>optimizer unavailable</em>, with the reason it logs.
 * Each test goes through {@link OptimizerRouteOptimizer#solve} against a stub optimizer on loopback,
 * as {@link OptimizerRouteOptimizerTest} does for the request and the transport.
 */
class OptimizerAnswerMappingTest {

    private static final String SOLVE = "/v1/solve";

    /** A grace in milliseconds; no answer here is delayed (ADR-051). */
    private static final String SHORT_GRACE = "200ms";

    /** The longest solver version the adapter keeps. */
    private static final int LONGEST_SOLVER_VERSION = 200;

    /** How long a number too large to hold may take to refuse: far more than reading its digits needs. */
    private static final Duration FAST = Duration.ofSeconds(2);

    @RegisterExtension
    static final WireMockExtension optimizer = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1"))
            .build();

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(OptimizerRouteOptimizer.class);

    // ---------------------------------------------------------------------------- solved

    @Test
    void GivenASolvedAnswer_WhenSolve_ThenSolvedWithItsRoutesDropsAndStats() {
        answerSolve(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isInstanceOfSatisfying(DailyAnswer.Solved.class, solved -> {
            assertThat(solved.solution().routes())
                    .containsExactly(
                            new SolvedRoute(
                                    V1,
                                    D2,
                                    Optional.of(new RoutePlan(
                                            solveTime(36_000),
                                            solveTime(37_130),
                                            TravelLeg.of(Duration.ofSeconds(410), 3_400))),
                                    List.of(new SolvedStop(
                                            O1,
                                            Attempt.of(1),
                                            new StopPlan(
                                                    StopTimes.of(
                                                            solveTime(36_420), solveTime(36_420), solveTime(36_720)),
                                                    TravelLeg.of(Duration.ofSeconds(420), 3_500))))),
                            new SolvedRoute(V2, D1, Optional.empty(), List.of()));
            assertThat(solved.solution().dropped())
                    .containsExactly(
                            new DroppedOrder(
                                    O2,
                                    Attempt.of(2),
                                    new DropReason.PinNotHonoured(new PinTarget.ToDriver(OFF_DUTY), true)),
                            new DroppedOrder(O3, Attempt.of(1), new DropReason.MissingLocation()));
            assertThat(solved.solution().excludedVehicles()).isEmpty();
            assertThat(solved.objective())
                    .isEqualTo(new ObjectiveTerms(
                            Duration.ofSeconds(830),
                            Duration.ofMillis(7_200_500),
                            Duration.ofMillis(15_250),
                            Duration.ofSeconds(1_800),
                            Duration.ofSeconds(3),
                            Duration.ofSeconds(4),
                            Duration.ofSeconds(5)));
            assertThat(solved.stats())
                    .isEqualTo(new SolveStats(
                            "9.15.6755",
                            Optional.of(new SolveStats.Reached(SolveStats.Counted.SOLUTIONS, 17)),
                            Duration.ofMillis(44_250)));
        });
    }

    @Test
    void GivenAnIdleVehicle_WhenSolve_ThenItsRouteHasNoPlan() {
        answerSolve(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().routes().get(1))
                                .isEqualTo(new SolvedRoute(V2, D1, Optional.empty(), List.of())));
    }

    @Test
    void GivenDriversWhosePositionsDifferFromTheirVehicles_WhenSolve_ThenEachRouteTakesTheDriverAtItsDriverIndex() {
        // V1, at vehicle index 0, is driven by D2, at driver index 1; V2 the other way round (ADR-105).
        answerSolve(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().routes())
                                .extracting(SolvedRoute::vehicle, SolvedRoute::driver)
                                .containsExactly(tuple(V1, D2), tuple(V2, D1)));
    }

    @Test
    void GivenACapacityDrop_WhenMapped_ThenItsFactKeepsWeightAndLargestCapacity() {
        answerSolve(okJson(SOLVED.replace("""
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
        answerSolve(okJson(SOLVED.replace("""
                {"kind": "MISSING_LOCATION"}""", """
                {"kind": "SHIFT", "latestReturn": 57600, "earliestReturn": 58200}""")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().dropped().get(1).reason())
                                .isEqualTo(
                                        new DropReason.Shift(DaySeconds.of(ORDINARY_DAY, 57_600), solveTime(58_200))));
    }

    /**
     * Rows for every drop kind of the contract, a pin's drop with both kinds of target, each with
     * distinct values in its facts, so a fact read from another's field fails; a pin's target at
     * index 1, so one read from index 0 fails. O3 is the order a dispatcher took off, so its {@code
     * REMOVED_BY_DISPATCHER} row is the drop that request's {@code
     * orderIndexesRemovedByDispatcher} asks for.
     */
    static Stream<Arguments> dropKinds() {
        return Stream.of(
                Arguments.of("MISSING_LOCATION", "{\"kind\": \"MISSING_LOCATION\"}", new DropReason.MissingLocation()),
                Arguments.of(
                        "NO_VEHICLE_AVAILABLE",
                        "{\"kind\": \"NO_VEHICLE_AVAILABLE\"}",
                        new DropReason.NoVehicleAvailable()),
                Arguments.of(
                        "UNREACHABLE_LOCATION",
                        "{\"kind\": \"UNREACHABLE_LOCATION\"}",
                        new DropReason.UnreachableLocation()),
                Arguments.of(
                        "REMOVED_BY_DISPATCHER",
                        "{\"kind\": \"REMOVED_BY_DISPATCHER\"}",
                        new DropReason.RemovedByDispatcher()),
                Arguments.of(
                        "PIN_NOT_HONOURED to a vehicle",
                        """
                        {"kind": "PIN_NOT_HONOURED", "pin": {"kind": "TO_VEHICLE", "vehicleIndex": 1}, "targetOut": false}""",
                        new DropReason.PinNotHonoured(new PinTarget.ToVehicle(V2), false)),
                Arguments.of(
                        "PIN_NOT_HONOURED to a driver",
                        """
                        {"kind": "PIN_NOT_HONOURED", "pin": {"kind": "TO_DRIVER", "driverIndex": 1}, "targetOut": true}""",
                        new DropReason.PinNotHonoured(new PinTarget.ToDriver(D2), true)),
                Arguments.of(
                        "CAPACITY",
                        """
                        {"kind": "CAPACITY", "weightKilograms": 3.5, "volumeLitres": 4.25,
                         "largestWeightCapacityKilograms": 2.5, "largestVolumeCapacityLitres": 3.75}""",
                        new DropReason.Capacity(
                                Weight.kilograms(new BigDecimal("3.5")),
                                Volume.litres(new BigDecimal("4.25")),
                                Weight.kilograms(new BigDecimal("2.5")),
                                Volume.litres(new BigDecimal("3.75")))),
                Arguments.of(
                        "TIME_WINDOW",
                        "{\"kind\": \"TIME_WINDOW\", \"windowEnd\": 61200, \"earliestArrival\": 61800}",
                        new DropReason.TimeWindow(DaySeconds.of(ORDINARY_DAY, 61_200), solveTime(61_800))),
                Arguments.of(
                        "SHIFT",
                        "{\"kind\": \"SHIFT\", \"latestReturn\": 57600, \"earliestReturn\": 58200}",
                        new DropReason.Shift(DaySeconds.of(ORDINARY_DAY, 57_600), solveTime(58_200))),
                Arguments.of(
                        "DEPOT_HOURS",
                        "{\"kind\": \"DEPOT_HOURS\", \"depotCloses\": 72000, \"earliestReturn\": 72600}",
                        new DropReason.DepotHours(DaySeconds.of(ORDINARY_DAY, 72_000), solveTime(72_600))),
                Arguments.of("VEHICLE_LIMIT", "{\"kind\": \"VEHICLE_LIMIT\"}", new DropReason.VehicleLimit()),
                Arguments.of("DISPLACED", "{\"kind\": \"DISPLACED\"}", new DropReason.Displaced()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dropKinds")
    void GivenADropOfEachKind_WhenSolve_ThenItsDropReasonWithItsFacts(String kind, String reason, DropReason expected) {
        answerSolve(okJson(SOLVED.replace(O3_DROP, "{\"orderIndex\": 2, \"reason\": " + reason + "}")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .as("the answer to a %s drop", kind)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().dropped().get(1))
                                .isEqualTo(new DroppedOrder(O3, Attempt.of(1), expected)));
    }

    @ParameterizedTest
    @EnumSource(ExclusionCause.class)
    void GivenAVehicleExcludedForAKnownCause_WhenSolve_ThenThatVehicleIsExcludedForThatCause(ExclusionCause cause) {
        answerSolve(okJson(SOLVED.replace(
                "\"excludedVehicles\": []",
                "\"excludedVehicles\": [{\"vehicleIndex\": 1, \"cause\": \"" + cause.name() + "\"}]")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.solution().excludedVehicles())
                                .containsExactly(new ExcludedVehicle(V2, cause)));
    }

    @Test
    void GivenSevenDistinctCostTerms_WhenSolve_ThenEachObjectiveTermIsItsOwn() {
        answerSolve(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isInstanceOfSatisfying(DailyAnswer.Solved.class, solved -> {
            ObjectiveTerms terms = solved.objective();
            assertThat(terms.travel()).as("travel").isEqualTo(Duration.ofSeconds(830));
            assertThat(terms.drops()).as("drops").isEqualTo(Duration.ofMillis(7_200_500));
            assertThat(terms.doorWindow()).as("doorWindow").isEqualTo(Duration.ofMillis(15_250));
            assertThat(terms.fixedVehicles()).as("fixedVehicles").isEqualTo(Duration.ofSeconds(1_800));
            assertThat(terms.lateness()).as("lateness").isEqualTo(Duration.ofSeconds(3));
            assertThat(terms.orphanedStops()).as("orphanedStops").isEqualTo(Duration.ofSeconds(4));
            assertThat(terms.movedStops()).as("movedStops").isEqualTo(Duration.ofSeconds(5));
        });
    }

    @Test
    void GivenASolverVersionOfTheLongestLengthKept_WhenSolve_ThenSolvedWithThatVersion() {
        String longest = "v".repeat(LONGEST_SOLVER_VERSION);
        answerSolve(okJson(SOLVED.replace("9.15.6755", longest)));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Solved.class,
                        solved -> assertThat(solved.stats().solverVersion()).isEqualTo(longest));
    }

    @Test
    void GivenAFallBackDay_WhenSolve_ThenAStopsArrivalCountsFromThatDaysMidnight() {
        // 36,420 seconds after midnight on a 25-hour day is 09:07 on the wall clock, not 10:07: the
        // clocks went back an hour at 02:00 (ADR-088).
        answerSolve(okJson(SOLVED));

        DailyAnswer answer = adapter().solve(DailyRequests.on(FALL_BACK, DailyRequests.LIMIT));

        assertThat(answer).isInstanceOfSatisfying(DailyAnswer.Solved.class, solved -> {
            SolveTime arrival = solved.solution()
                    .routes()
                    .get(0)
                    .stops()
                    .get(0)
                    .stopPlan()
                    .times()
                    .arrival();
            assertThat(arrival).isEqualTo(SolveTime.of(FALL_BACK, 36_420));
            assertThat(DaySeconds.of(arrival.date(), arrival.seconds()).toInstant())
                    .isEqualTo(LocalDateTime.of(2027, 10, 31, 9, 7)
                            .atZone(ZoneId.of("Asia/Jerusalem"))
                            .toInstant());
        });
    }

    // ---------------------------------------------------------------------------- rejected and failed

    @Test
    void GivenViolations_WhenSolve_ThenValidatorRejectedWithEveryViolation() {
        answerSolve(okJson("""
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
    void GivenAViolationByKilogramsAndLitres_WhenSolve_ThenItKeepsBoth() {
        answerSolve(okJson(
                rejectedAnswer("{\"rule\": \"BR-05\", \"vehicleIndex\": 1, \"kilograms\": 2.5, \"litres\": 7.75}")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isInstanceOfSatisfying(
                        DailyAnswer.Failed.class,
                        failed -> assertThat(failed.failure().violations())
                                .containsExactly(new Violation(
                                        RuleCode.of("BR-05"),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.of(V2),
                                        Optional.empty(),
                                        Optional.empty(),
                                        Optional.of(new BigDecimal("2.5")),
                                        Optional.of(new BigDecimal("7.75")))));
    }

    @Test
    void GivenNoSolutionWithinBudget_WhenSolve_ThenFailedWithThatReason() {
        answerSolve(okJson(failedAnswer("NO_SOLUTION_WITHIN_BUDGET")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer)
                .isEqualTo(new DailyAnswer.Failed(
                        SolveFailure.of(SolveFailureReason.NO_SOLUTION_WITHIN_BUDGET),
                        Optional.of(new SolveStats("9.15.6755", Optional.empty(), Duration.ofSeconds(45)))));
    }

    @Test
    void GivenTheSolverFailed_WhenSolve_ThenFailedWithThatReasonAndNeverAsRejected() {
        answerSolve(okJson(failedAnswer("SOLVER_FAILED")));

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
        answerSolve(okJson(SOLVED.replace(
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
        answerSolve(okJson(failedAnswer("OUT_OF_MEMORY")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnUnknownFailureReasonThatReadsAsACode_WhenSolve_ThenItsLineNamesIt() {
        answerSolve(okJson(failedAnswer("NEW_REASON")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.UNKNOWN_VALUE)
                        .containsEntry("subject", "NEW_REASON"));
    }

    @Test
    void GivenAnUnknownFailureReasonThatReadsAsNoCode_WhenSolve_ThenNoPartOfItsLineRepeatsIt() {
        // One word, as a surname would be: only a code in capitals reads as the contract's (NFR-19).
        answerSolve(okJson(failedAnswer("Cohen")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", UnknownAnswer.UNKNOWN_VALUE);
            assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains("Cohen"));
        });
    }

    @Test
    void GivenAnUnknownFailureReasonLongerThanAnyCode_WhenSolve_ThenItsLineLeavesItOut() {
        // It has a code's characters, but a line must not carry whatever length an answer sends.
        answerSolve(okJson(failedAnswer("A_" + "B".repeat(5_000))));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.UNKNOWN_VALUE)
                        .doesNotContainKey("subject"));
    }

    @ParameterizedTest
    @ValueSource(ints = {7, -1})
    void GivenAnIndexOutsideTheRequest_WhenSolve_ThenOptimizerUnavailable(int vehicleIndex) {
        answerSolve(okJson(SOLVED.replace("\"vehicleIndex\": 1", "\"vehicleIndex\": " + vehicleIndex)));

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
        answerSolve(okJson(SOLVED.replace(", \"reached\": {\"kind\": \"SOLUTION_LIMIT\", \"solutions\": 17}", "")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenARejectedAnswerWithoutItsReachedCount_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(rejectedAnswer("{\"rule\": \"BR-07\", \"orderIndex\": 0}")
                .replaceAll(",\\s*\"reached\": \\{[^}]*}", "")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.MALFORMED, "reached");
    }

    @Test
    void GivenARejectedAnswerWithNoViolations_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(rejectedAnswer("")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.MALFORMED, "violations");
    }

    @Test
    void GivenASolvedAnswerThatNeitherRoutesNorDropsAnOrder_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(SOLVED.replaceAll(",\\s*" + Pattern.quote(O3_DROP), "")));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.MALFORMED, "drops");
    }

    @Test
    void GivenAnUnknownDropKind_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(SOLVED.replace("MISSING_LOCATION", "ABDUCTED_BY_ALIENS")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAnIdleRouteWithTimes_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(SOLVED.replace("\"stops\": [], \"leavesAt\": null", "\"stops\": [], \"leavesAt\": 36000")));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenAStopTheDomainRefuses_WhenSolve_ThenOptimizerUnavailable() {
        // Served before it is reached: StopTimes refuses it.
        answerSolve(okJson(SOLVED.replace("\"start\": 36420", "\"start\": 36000")));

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
        answerSolve(okJson("{\"routes\": \"Rehov Herzl 7, entrance code 4411\"}"));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    /** A null element in each list of the answer, which JSON allows and the contract doesn't. */
    static Stream<Arguments> nullElements() {
        return Stream.of(
                Arguments.of("routes", SOLVED.replace("\"routes\": [", "\"routes\": [null, ")),
                Arguments.of("drops", SOLVED.replace("\"drops\": [", "\"drops\": [null, ")),
                Arguments.of("stops", SOLVED.replace("\"stops\": [{", "\"stops\": [null, {")),
                Arguments.of(
                        "excludedVehicles", SOLVED.replace("\"excludedVehicles\": []", "\"excludedVehicles\": [null]")),
                Arguments.of("violations", rejectedAnswer("null, {\"rule\": \"BR-07\", \"orderIndex\": 0}")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullElements")
    void GivenANullElementInAList_WhenSolve_ThenOptimizerUnavailable(String list, String body) {
        answerSolve(okJson(body));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.MALFORMED, list);
    }

    /** An integer field sent as a fraction or a string, which the core never rounds or parses. */
    static Stream<Arguments> coercedIntegers() {
        return Stream.of(
                Arguments.of("legIn.seconds", SOLVED.replace("\"seconds\": 420,", "\"seconds\": 420.7,")),
                Arguments.of("arrival", SOLVED.replace("\"arrival\": 36420", "\"arrival\": 36420.9")),
                Arguments.of("orderIndex", SOLVED.replace("{\"orderIndex\": 0,", "{\"orderIndex\": \"0\",")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("coercedIntegers")
    void GivenAnIntegerSentAsAnotherType_WhenSolve_ThenOptimizerUnavailable(String field, String body) {
        answerSolve(okJson(body));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).as("the answer with %s coerced", field).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.MALFORMED, "body");
    }

    /**
     * Numbers of a few bytes, too large or too precise to hold, which would take long to expand.
     */
    static Stream<Arguments> numbersTooLarge() {
        return Stream.of(
                Arguments.of(
                        "searchSeconds", SOLVED.replace("\"searchSeconds\": 44.25", "\"searchSeconds\": 1e100000000")),
                Arguments.of("travel", SOLVED.replace("\"travel\": 830,", "\"travel\": 1e30000000,")),
                Arguments.of(
                        "searchSeconds",
                        SOLVED.replace("\"searchSeconds\": 44.25", "\"searchSeconds\": 1e-2000000000")),
                Arguments.of(
                        "kilograms",
                        rejectedAnswer("{\"rule\": \"BR-05\", \"vehicleIndex\": 0, \"kilograms\": 1e30000000}")));
    }

    @ParameterizedTest(name = "{0}: {index}")
    @MethodSource("numbersTooLarge")
    void GivenANumberTooLargeToHold_WhenSolve_ThenOptimizerUnavailableWithoutExpandingIt(String field, String body) {
        answerSolve(okJson(body));

        DailyAnswer answer = assertTimeoutPreemptively(FAST, () -> adapter().solve(DailyRequests.ordinaryDay()));

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.VALUE_REFUSED, field);
    }

    @Test
    void GivenASolverVersionPastTheLongestLengthKept_WhenSolve_ThenOptimizerUnavailable() {
        answerSolve(okJson(SOLVED.replace("9.15.6755", "v".repeat(LONGEST_SOLVER_VERSION + 1))));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertUnreadable(UnknownAnswer.VALUE_REFUSED, "version");
    }

    // ---------------------------------------------------------------------------- fixtures

    private void assertUnreadable(String reason, String subject) {
        assertThat(logs.at(Level.ERROR))
                .as("the line logged for an answer that can't be read")
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", reason)
                        .containsEntry("subject", subject));
        assertThat(logs.events()).as("every line logged").allMatch(OptimizerAnswerMappingTest::isError);
    }

    private static boolean isError(ILoggingEvent line) {
        return line.getLevel() == Level.ERROR;
    }

    private static void answerSolve(ResponseDefinitionBuilder response) {
        optimizer.resetAll();
        optimizer.stubFor(post(urlEqualTo(SOLVE)).willReturn(response));
    }

    private static OptimizerRouteOptimizer adapter() {
        return new OptimizerRouteOptimizer(new OptimizerConnection(new MockEnvironment()
                .withProperty(OptimizerConnection.BASE_URL, optimizer.baseUrl())
                .withProperty(OptimizerConnection.GRACE, SHORT_GRACE)));
    }

    private static SolveTime solveTime(long seconds) {
        return SolveTime.of(ORDINARY_DAY, seconds);
    }

    private static DailyAnswer unavailable() {
        return new DailyAnswer.Failed(SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), Optional.empty());
    }
}
