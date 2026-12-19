package com.dispatchflow.planning.adapter.out.optimizer;

import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.D2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.DEPOT;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.FALL_BACK;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.O3;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.OFF_DUTY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.ORDINARY_DAY;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.SPRING_FORWARD;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V1;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.V2;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withDepots;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withDrivers;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withMatrix;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withOrders;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withTravel;
import static com.dispatchflow.planning.adapter.out.optimizer.DailyRequests.withVehicles;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.SOLVED;
import static com.dispatchflow.planning.adapter.out.optimizer.OptimizerAnswers.failed;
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
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.plan.Pin;
import com.dispatchflow.planning.domain.settings.FixedVehicleCost;
import com.dispatchflow.planning.domain.settings.TravelBucket;
import com.dispatchflow.planning.domain.settings.TravelBuckets;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import com.dispatchflow.shared.adapter.out.optimizer.OptimizerJson;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.slf4j.MDC;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Planning's optimizer adapter against a stub optimizer on loopback (#198): what it sends for a daily
 * solve, and what it makes of each status, transport failure and oversized answer the contract and
 * ADR-051 name. {@link OptimizerAnswerMappingTest} covers what it makes of each answer's contents. No
 * Spring context and no database. The stub answers in the contract's own shapes.
 *
 * <p>Not covered: a connection that takes longer than {@link OptimizerRouteOptimizer#CONNECT_TIMEOUT}
 * to open. Loopback either accepts or refuses a connection at once, so no test here can make one hang
 * deterministically; the branch that reads an {@code HttpConnectTimeoutException} as unreachable,
 * before the {@code HttpTimeoutException} it extends, is checked by review alone.
 */
class OptimizerRouteOptimizerTest {

    private static final String SOLVE = "/v1/solve";
    private static final String PROBLEM_JSON = "application/problem+json";

    /** A grace in milliseconds, so the timeout test waits the 5-second limit and no more (ADR-051). */
    private static final String SHORT_GRACE = "200ms";

    private static final String CONTENT_LENGTH = "content-length:";

    /** How many pieces a slow body comes in. */
    private static final int BODY_PIECES = 5;

    /** The shortest limit a daily solve takes. */
    private static final SolveLimit SHORTEST = SolveLimit.daily(Duration.ofSeconds(5));

    /** Longer than {@link #SHORTEST} plus {@link #SHORT_GRACE}, so an answer this late overran. */
    private static final int PAST_THE_TIMEOUT_MILLIS = 7_000;

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    /** Text an answer carries that no log line may repeat (NFR-19). */
    private static final String ANSWER_TEXT = "Rehov Herzl 7, entrance code 4411";

    /** A Java type's binary name, which is all a value-free exception's message holds. */
    private static final String TYPE_NAME = "[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*";

    private static final DepotId DEPOT_NOT_SENT = DepotId.of(new UUID(0, 19));
    private static final VehicleId VEHICLE_NOT_SENT = VehicleId.of(new UUID(0, 29));
    private static final OrderId ORDER_NOT_SENT = OrderId.of(new UUID(0, 49));
    private static final GeoPoint PLACE_NOT_IN_THE_MATRIX = GeoPoint.of(31.2840, 34.8230);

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

    @AfterEach
    void clearTheInterrupt() {
        // A test that interrupts its thread clears it itself; this keeps a failed one from leaking it.
        Thread.interrupted();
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
                       "volumeCapacityLitres": 6000, "driverIndex": 1},
                      {"startDepotIndex": 0, "endDepotIndex": 0, "weightCapacityKilograms": 500,
                       "volumeCapacityLitres": 4000, "driverIndex": 0}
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
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.on(SPRING_FORWARD, DailyRequests.LIMIT));

        JsonNode inputs = sent().get("inputs");
        assertThat(inputs.get("dayLengthSeconds").asLong()).isEqualTo(82_800);
        // 10:00 comes 9 hours after midnight once 02:00 has jumped to 03:00 (ADR-088).
        assertThat(inputs.get("orders").get(0).get("windowStart").asLong()).isEqualTo(32_400);
        assertThat(inputs.get("depots").get(0).get("hours").get("opens").asLong())
                .isEqualTo(21_600);
    }

    @Test
    void GivenAFallBackDay_WhenSent_ThenTimesAreElapsedSecondsOfA25HourDay() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.on(FALL_BACK, DailyRequests.LIMIT));

        JsonNode inputs = sent().get("inputs");
        assertThat(inputs.get("dayLengthSeconds").asLong()).isEqualTo(90_000);
        // 10:00 comes 11 hours after midnight once 02:00 has gone back to 01:00 (ADR-088).
        assertThat(inputs.get("orders").get(0).get("windowStart").asLong()).isEqualTo(39_600);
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
    void GivenAPinToARosteredDriver_WhenSent_ThenItIsToThatDriverByTheDriversPosition() throws Exception {
        // D1 is the first driver, and drives the second vehicle: its position is 0 whichever list is read.
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.withPins(List.of(new Pin(O1, new PinTarget.ToDriver(D1)))));

        JSONAssert.assertEquals(
                "{\"kind\": \"TO_DRIVER\", \"driverIndex\": 0}",
                sent().get("inputs").get("orders").get(0).get("pin").toString(),
                JSONCompareMode.STRICT);
    }

    @Test
    void GivenAPinToAVehicleNotInTheRequest_WhenSent_ThenItsTargetIsNotSent() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.withPins(List.of(new Pin(O1, new PinTarget.ToVehicle(VEHICLE_NOT_SENT)))));

        JSONAssert.assertEquals(
                "{\"kind\": \"TARGET_NOT_SENT\"}",
                sent().get("inputs").get("orders").get(0).get("pin").toString(),
                JSONCompareMode.STRICT);
    }

    @Test
    void GivenAFixedVehicleCost_WhenSent_ThenItIsItsSeconds() throws Exception {
        answer(okJson(SOLVED));
        SolveRequest withCost = DailyRequests.withFacts(facts -> withTravel(
                facts,
                new ProblemFacts.TravelModel(
                        facts.travel().buckets(),
                        facts.travel().buffer(),
                        new FixedVehicleCost.On(Duration.ofMinutes(30)),
                        facts.travel().departureAllowance(),
                        facts.travel().doorWindowRate(),
                        facts.travel().breaksReserved())));

        adapter().solve(withCost);

        assertThat(sent().get("inputs").get("fixedVehicleCostSeconds").asLong()).isEqualTo(1_800);
    }

    @ParameterizedTest
    @MethodSource("hoursAroundTheSkippedOne")
    void GivenADepotHourAroundTheOneTheClockSkips_WhenSent_ThenASkippedOneIsTheFirstMomentAfterIt(
            LocalTime opens, long seconds) throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(openOn(SPRING_FORWARD, new ProblemFacts.Hours(opens, LocalTime.of(20, 0))));

        JsonNode sent = sent().get("inputs").get("depots").get(0).get("hours");
        assertThat(sent.get("opens").asLong()).isEqualTo(seconds);
        assertThat(sent.get("closes").asLong()).isEqualTo(68_400);
    }

    /** On 26 March 2027 the clock jumps from 02:00 to 03:00, 7,200 seconds after midnight. */
    private static Stream<Arguments> hoursAroundTheSkippedOne() {
        return Stream.of(
                Arguments.of(LocalTime.of(1, 59), 7_140),
                Arguments.of(LocalTime.of(2, 0), 7_200),
                Arguments.of(LocalTime.of(2, 30), 7_200),
                Arguments.of(LocalTime.of(3, 0), 7_200),
                Arguments.of(LocalTime.of(3, 1), 7_260));
    }

    @Test
    void GivenDepotHoursWhollyInTheHourTheClockSkips_WhenSent_ThenTheyAreOneMoment() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(openOn(SPRING_FORWARD, new ProblemFacts.Hours(LocalTime.of(2, 10), LocalTime.of(2, 50))));

        // Sent, and not left out: a depot without hours has none to keep to.
        JsonNode hours = sent().get("inputs").get("depots").get(0).get("hours");
        assertThat(hours.get("opens").asLong()).isEqualTo(7_200);
        assertThat(hours.get("closes").asLong()).isEqualTo(7_200);
    }

    @Test
    void GivenADepotHourInTheHourTheClockRepeats_WhenSent_ThenItIsItsFirstOccurrence() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(openOn(FALL_BACK, new ProblemFacts.Hours(LocalTime.of(1, 30), LocalTime.of(20, 0))));

        // 31 October 2027 has two 01:30s: an hour and a half after midnight, and an hour later.
        JsonNode hours = sent().get("inputs").get("depots").get(0).get("hours");
        assertThat(hours.get("opens").asLong()).isEqualTo(5_400);
    }

    @Test
    void GivenAPeakThatStartsInTheHourTheClockSkips_WhenSent_ThenItStartsAtTheFirstMomentAfterIt() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(onTheSkippedHoursDay(LocalTime.of(2, 30), LocalTime.of(5, 0)));

        JsonNode buckets = sent().get("inputs").get("travel").get("buckets");
        assertThat(buckets.size()).isEqualTo(2);
        assertThat(buckets.get(0).get("start").asLong()).isEqualTo(7_200);
        assertThat(buckets.get(0).get("end").asLong()).isEqualTo(14_400);
    }

    @Test
    void GivenAPeakWhollyInTheHourTheClockSkips_WhenSent_ThenThatDayHasNoSuchPeak() throws Exception {
        answer(okJson(SOLVED));

        adapter().solve(onTheSkippedHoursDay(LocalTime.of(2, 10), LocalTime.of(2, 50)));

        JsonNode buckets = sent().get("inputs").get("travel").get("buckets");
        assertThat(buckets.size()).isEqualTo(1);
        assertThat(buckets.get(0).get("start").asLong())
                .as("the evening peak, 15:30 on a day an hour short")
                .isEqualTo(52_200);
    }

    @Test
    void GivenADepotWithoutHours_WhenSent_ThenItHasNoHours() throws Exception {
        answer(okJson(SOLVED));
        SolveRequest withoutHours = DailyRequests.withFacts(facts -> withDepots(
                facts,
                List.of(new ProblemFacts.Depot(DEPOT, facts.depots().getFirst().location(), Optional.empty()))));

        adapter().solve(withoutHours);

        JsonNode depot = sent().get("inputs").get("depots").get(0);
        assertThat(depot.has("hours")).as("the depot %s has hours", depot).isFalse();
        assertThat(depot.get("locationIndex").asInt()).isZero();
    }

    /**
     * One row for each defect of a request's assembly that the request mapper refuses to send (its
     * {@code map}'s Javadoc), each built so that it alone is wrong.
     */
    static Stream<Arguments> requestsItCantSendWhole() {
        return Stream.of(
                Arguments.of(
                        "a vehicle with no driver rostered to it",
                        DailyRequests.withFacts(facts -> withDrivers(
                                facts,
                                List.of(
                                        facts.drivers().get(0),
                                        new ProblemFacts.Driver(
                                                D2, facts.drivers().get(1).shift(), Optional.empty()))))),
                Arguments.of(
                        "two drivers rostered to one vehicle",
                        DailyRequests.withFacts(facts -> withDrivers(
                                facts,
                                List.of(
                                        facts.drivers().get(0),
                                        new ProblemFacts.Driver(
                                                D2, facts.drivers().get(1).shift(), Optional.of(V2)))))),
                Arguments.of(
                        "a vehicle that starts at a depot the request lacks",
                        DailyRequests.withFacts(facts -> withVehicles(
                                facts,
                                List.of(
                                        vehicleBetween(facts.vehicles().get(0), DEPOT_NOT_SENT, DEPOT),
                                        facts.vehicles().get(1))))),
                Arguments.of(
                        "a vehicle that ends at a depot the request lacks",
                        DailyRequests.withFacts(facts -> withVehicles(
                                facts,
                                List.of(
                                        vehicleBetween(facts.vehicles().get(0), DEPOT, DEPOT_NOT_SENT),
                                        facts.vehicles().get(1))))),
                Arguments.of(
                        "an order at a location the matrix lacks",
                        DailyRequests.withFacts(facts -> withOrders(
                                facts,
                                List.of(
                                        orderAt(facts.orders().get(0), PLACE_NOT_IN_THE_MATRIX),
                                        facts.orders().get(1),
                                        facts.orders().get(2))))),
                Arguments.of(
                        "a depot at a location the matrix lacks",
                        DailyRequests.withFacts(facts -> withDepots(
                                facts,
                                List.of(new ProblemFacts.Depot(
                                        DEPOT,
                                        Optional.of(PLACE_NOT_IN_THE_MATRIX),
                                        facts.depots().getFirst().hours()))))),
                Arguments.of(
                        "a matrix with fewer seconds than its locations squared",
                        DailyRequests.withFacts(facts -> withMatrix(
                                facts,
                                new TravelMatrix(
                                        facts.matrix().locations(),
                                        facts.matrix().seconds().subList(0, 8),
                                        facts.matrix().metres())))),
                Arguments.of(
                        "a matrix with fewer metres than its locations squared",
                        DailyRequests.withFacts(facts -> withMatrix(
                                facts,
                                new TravelMatrix(
                                        facts.matrix().locations(),
                                        facts.matrix().seconds(),
                                        facts.matrix().metres().subList(0, 8))))),
                Arguments.of(
                        "a dispatcher's drop of an order the request lacks",
                        DailyRequests.withRemovedByDispatcher(List.of(O3, ORDER_NOT_SENT))),
                Arguments.of(
                        "an order with two pins",
                        DailyRequests.withPins(List.of(
                                new Pin(O1, new PinTarget.ToVehicle(V1)), new Pin(O1, new PinTarget.ToDriver(D1))))),
                Arguments.of(
                        "a location listed twice",
                        DailyRequests.withFacts(facts -> withMatrix(facts, withALocationTwice(facts.matrix())))),
                Arguments.of(
                        "a depot listed twice",
                        DailyRequests.withFacts(facts -> withDepots(
                                facts,
                                List.of(
                                        facts.depots().getFirst(),
                                        facts.depots().getFirst())))),
                Arguments.of(
                        "a vehicle listed twice",
                        DailyRequests.withFacts(facts -> withVehicles(
                                facts,
                                List.of(
                                        facts.vehicles().get(0),
                                        facts.vehicles().get(1),
                                        facts.vehicles().get(0))))),
                Arguments.of(
                        "a driver listed twice",
                        DailyRequests.withFacts(facts -> withDrivers(
                                facts,
                                List.of(
                                        facts.drivers().get(0),
                                        facts.drivers().get(1),
                                        new ProblemFacts.Driver(
                                                D1, facts.drivers().get(0).shift(), Optional.empty()))))),
                Arguments.of(
                        "an order listed twice",
                        DailyRequests.withFacts(facts -> withOrders(
                                facts,
                                List.of(
                                        facts.orders().get(0),
                                        facts.orders().get(1),
                                        facts.orders().get(2),
                                        facts.orders().get(0))))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsItCantSendWhole")
    void GivenARequestItCantSendWhole_WhenSolve_ThenIllegalStateExceptionAndNothingIsSent(
            String defect, SolveRequest request) {
        answer(okJson(SOLVED));

        assertThatThrownBy(() -> adapter().solve(request))
                .as("solving a request with %s", defect)
                .isInstanceOf(IllegalStateException.class);
        optimizer.verify(0, postRequestedFor(urlEqualTo(SOLVE)));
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
        // A 404 is what an optimizer that doesn't serve the operation yet answers (ADR-197).
        answer(aResponse().withStatus(status).withBody(ANSWER_TEXT));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    /** A status below 400 other than 200, which carries no answer to a solve whatever its body. */
    static Stream<Arguments> statusesThatAreNoAnswer() {
        return Stream.of(
                Arguments.of(204, aResponse().withStatus(204)),
                Arguments.of(202, okJson(SOLVED).withStatus(202)),
                Arguments.of(302, aResponse().withStatus(302).withHeader("Location", SOLVE)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("statusesThatAreNoAnswer")
    void GivenAStatusThatIsNoAnswerToASolve_WhenSolve_ThenOptimizerUnavailableAsNotServed(
            int status, ResponseDefinitionBuilder response) {
        answer(response);

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        optimizer.verify(1, postRequestedFor(urlEqualTo(SOLVE)));
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.WARN);
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry("reason", OptimizerRouteOptimizer.NOT_SERVED)
                    .containsEntry("status", status);
        });
    }

    @ParameterizedTest(name = "a body of \"{0}\"")
    @ValueSource(strings = {"", "null"})
    void GivenA200WithNoOutcome_WhenSolve_ThenOptimizerUnavailableAsMalformed(String body) {
        answer(okJson(body));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.ERROR);
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry("reason", UnknownAnswer.MALFORMED)
                    .containsEntry("subject", "body");
        });
    }

    @Test
    void GivenASolvedAnswerLongerThanTheLimit_WhenSolve_ThenOptimizerUnavailableAsTooLarge() {
        // A field the core ignores, so only the answer's length keeps it from being read as solved.
        answer(okJson("{\"padding\": \"" + "x".repeat(Math.toIntExact(AnswerSizeLimit.LARGEST_ANSWER_BYTES)) + "\", "
                + SOLVED.substring(1)));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", UnknownAnswer.TOO_LARGE)
                        .containsEntry("subject", "body"));
    }

    @Test
    void GivenARefusalLongerThanTheLimit_WhenSolve_ThenOptimizerUnavailableAndNotRefused() {
        // Its code comes first, so only the answer's length keeps it from being read as a refusal.
        answer(aResponse()
                .withStatus(422)
                .withHeader("Content-Type", PROBLEM_JSON)
                .withBody("{\"code\": \"UNKNOWN_SOLVER\", \"type\": \"about:blank\", \"status\": 422, \"params\": {},"
                        + " \"traceId\": \"" + TRACE_ID + "\", \"title\": \""
                        + "x".repeat(Math.toIntExact(AnswerSizeLimit.LARGEST_ANSWER_BYTES)) + "\"}"));

        DailyAnswer answer = adapter().solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
    }

    /** The call waits 45.2 seconds for a whole answer, so only reading on past the limit takes that long. */
    @Test
    void GivenAnAnswerWithoutEnd_WhenSolve_ThenItIsRefusedAtTheLimitAndNotReadUntilTheTimeout() {
        DailyAnswer answer = assertTimeout(
                Duration.ofSeconds(20),
                () -> solveAgainstABareServer(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{", true));

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line ->
                        assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", UnknownAnswer.TOO_LARGE));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "200 OK\r\nContent-Length: 2\r\nContent-Type: " + ANSWER_TEXT,
                "503 Service Unavailable\r\nContent-Length: 2\r\nContent-Type: " + ANSWER_TEXT,
                "200 OK\r\nContent-Type: application/json\r\nContent-Length: " + ANSWER_TEXT
            })
    void GivenAHeaderThatCantBeRead_WhenSolve_ThenOptimizerUnavailableAndNoLineRepeatsIt(String head) throws Exception {
        DailyAnswer answer = solveAgainstABareServer("HTTP/1.1 " + head + "\r\n\r\n{}", false);

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.events())
                .singleElement()
                .satisfies(
                        line -> assertThat(CapturedLogs.textsOf(line)).noneMatch(text -> text.contains(ANSWER_TEXT)));
    }

    @Test
    void GivenTheOptimizerIsDown_WhenSolve_ThenOptimizerUnavailable() throws IOException {
        String nobodyListens = "http://127.0.0.1:" + freePort();

        DailyAnswer answer = adapter(nobodyListens, SHORT_GRACE).solve(DailyRequests.ordinaryDay());

        assertThat(answer).isEqualTo(unavailable());
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line))
                        .containsEntry("reason", OptimizerRouteOptimizer.UNREACHABLE));
    }

    @Test
    void GivenTheConnectionDropsBeforeTheAnswer_WhenSolve_ThenOptimizerUnavailable() {
        answer(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());
    }

    @Test
    void GivenTheConnectionDropsPartwayThroughTheAnswer_WhenSolve_ThenOptimizerUnavailableAsConnectionLost() {
        // A 200 status and headers, then a broken body and a closed connection.
        answer(okJson(SOLVED).withFault(Fault.MALFORMED_RESPONSE_CHUNK));

        assertThat(adapter().solve(DailyRequests.ordinaryDay())).isEqualTo(unavailable());

        assertOnlyWarning(OptimizerRouteOptimizer.CONNECTION_LOST);
    }

    @Test
    void GivenAnAnswerThatStartsInTimeAndEndsPastTheTimeout_WhenSolve_ThenOverran() {
        // Its status comes with the first piece, in time, and its last piece past the timeout.
        answer(okJson(SOLVED).withChunkedDribbleDelay(BODY_PIECES, PAST_THE_TIMEOUT_MILLIS));

        DailyAnswer answer = adapter().solve(DailyRequests.on(ORDINARY_DAY, SHORTEST));

        assertThat(answer).isEqualTo(failedWithoutStats(SolveFailureReason.OVERRAN));
        assertOnlyWarning(OptimizerRouteOptimizer.PAST_THE_TIMEOUT);
    }

    @Test
    void GivenAnAnswerPastTheTimeout_WhenSolve_ThenOverranAndNoRetry() {
        // The timeout is the limit plus the grace: 5 seconds and 200 milliseconds here.
        answer(okJson(SOLVED).withFixedDelay(PAST_THE_TIMEOUT_MILLIS));
        SolveRequest shortest = DailyRequests.on(ORDINARY_DAY, SHORTEST);

        DailyAnswer answer = adapter().solve(shortest);

        assertThat(answer).isEqualTo(failedWithoutStats(SolveFailureReason.OVERRAN));
        optimizer.verify(1, postRequestedFor(urlEqualTo(SOLVE)));
    }

    @Test
    void GivenAnAnswerAfterTheLimitButWithinTheGrace_WhenSolve_ThenSolved() {
        // 5.6 seconds is past the 5-second limit, and within it plus the 2-second grace (ADR-051).
        answer(okJson(SOLVED).withFixedDelay(5_600));
        SolveRequest shortest = DailyRequests.on(ORDINARY_DAY, SHORTEST);

        DailyAnswer answer = adapter(optimizer.baseUrl(), "2s").solve(shortest);

        assertThat(answer).isInstanceOf(DailyAnswer.Solved.class);
    }

    @Test
    void GivenAnInterruptedThread_WhenSolve_ThenResourceAccessExceptionAndTheThreadStaysInterrupted() {
        // The answer is late, so the call is still waiting when it meets the interrupt.
        answer(okJson(SOLVED).withFixedDelay(PAST_THE_TIMEOUT_MILLIS));
        OptimizerRouteOptimizer adapter = adapter();
        SolveRequest request = DailyRequests.ordinaryDay();

        Thread.currentThread().interrupt();
        Throwable thrown = catchThrowable(() -> adapter.solve(request));
        boolean stillInterrupted = Thread.interrupted();

        assertThat(thrown).isInstanceOf(ResourceAccessException.class);
        assertThat(stillInterrupted).as("the thread is still interrupted").isTrue();
        assertThat(logs.events())
                .as("the lines logged for the core's own shutdown")
                .isEmpty();
    }

    @ParameterizedTest
    @MethodSource("answersReadInPieces")
    void GivenAnInterruptWhileAnAnswerIsRead_WhenSolve_ThenTheExceptionLeavesAndTheThreadStaysInterrupted(
            ResponseDefinitionBuilder slowAnswer) throws Exception {
        answer(slowAnswer.withChunkedDribbleDelay(BODY_PIECES, PAST_THE_TIMEOUT_MILLIS));
        OptimizerRouteOptimizer adapter = adapter();
        SolveRequest request = DailyRequests.ordinaryDay();
        Thread worker = Thread.currentThread();
        AtomicBoolean readTheBody = new AtomicBoolean();

        Thread shutdown = Thread.ofVirtual().start(() -> readTheBody.set(interruptOnceItReadsTheBody(worker)));
        Throwable thrown = catchThrowable(() -> adapter.solve(request));
        boolean stillInterrupted = Thread.interrupted();
        shutdown.join();

        assertThat(readTheBody)
                .as("the interrupt came while the call waited for more of the body")
                .isTrue();
        assertThat(thrown).isInstanceOf(RestClientException.class);
        assertThat(stillInterrupted).as("the thread is still interrupted").isTrue();
        assertThat(logs.events())
                .as("the lines logged for the core's own shutdown")
                .isEmpty();
    }

    @Test
    void GivenASolve_WhenSent_ThenItAsksForNoCompressedAnswer() {
        answer(okJson(SOLVED));

        adapter().solve(DailyRequests.ordinaryDay());

        optimizer.verify(postRequestedFor(urlEqualTo(SOLVE)).withHeader("Accept-Encoding", absent()));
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

    /**
     * A failure for each path that has an exception to log: no connection, one broken before an answer
     * or partway through it, no answer in time, an answer that isn't the contract's, one it can't map,
     * and a refusal with no code. A {@code null} answer means nobody listens.
     */
    static Stream<Arguments> failuresWithAnException() {
        return Stream.of(
                Arguments.of(OptimizerRouteOptimizer.UNREACHABLE, null, Level.WARN, ResourceAccessException.class),
                Arguments.of(
                        OptimizerRouteOptimizer.CONNECTION_LOST,
                        aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER),
                        Level.WARN,
                        ResourceAccessException.class),
                Arguments.of(
                        "a connection lost partway",
                        okJson(SOLVED).withFault(Fault.MALFORMED_RESPONSE_CHUNK),
                        Level.WARN,
                        RestClientException.class),
                Arguments.of(
                        OptimizerRouteOptimizer.PAST_THE_TIMEOUT,
                        okJson(SOLVED).withFixedDelay(PAST_THE_TIMEOUT_MILLIS),
                        Level.WARN,
                        ResourceAccessException.class),
                Arguments.of(
                        "an answer that isn't the contract's",
                        okJson("{\"routes\": \"" + ANSWER_TEXT + "\"}"),
                        Level.ERROR,
                        RestClientException.class),
                Arguments.of(
                        "an answer it can't map", okJson(failed("OUT_OF_MEMORY")), Level.ERROR, UnknownAnswer.class),
                Arguments.of(
                        "a refusal with no code",
                        aResponse().withStatus(422).withBody(ANSWER_TEXT),
                        Level.ERROR,
                        RestClientResponseException.class));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failuresWithAnException")
    void GivenAFailureWithAnException_WhenSolve_ThenItsLineCarriesTheExceptionsTypesAndNoMessage(
            String failure, @Nullable ResponseDefinitionBuilder response, Level level, Class<?> thrown)
            throws Exception {
        String baseUrl = optimizer.baseUrl();
        if (response == null) {
            baseUrl = "http://127.0.0.1:" + freePort();
        } else {
            answer(response);
        }

        adapter(baseUrl, SHORT_GRACE).solve(DailyRequests.on(ORDINARY_DAY, SHORTEST));

        assertThat(logs.events())
                .as("the lines logged for %s", failure)
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.getLevel()).isEqualTo(level);
                    assertValueFree(line, thrown);
                });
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

    /**
     * The line's exception is a {@link ValueFreeException} chain whose head names a type of {@code
     * thrown}, and each of whose messages is a type's name and nothing the exception's own message
     * said (NFR-19).
     */
    private static void assertValueFree(ILoggingEvent line, Class<?> thrown) throws ClassNotFoundException {
        IThrowableProxy cause = line.getThrowableProxy();
        assertThat(cause).as("the line's exception").isNotNull();
        for (IThrowableProxy level = cause; level != null; level = level.getCause()) {
            assertThat(level.getClassName()).isEqualTo(ValueFreeException.class.getName());
            assertThat(level.getMessage())
                    .as("the message of the exception standing in for one")
                    .matches(TYPE_NAME);
        }
        assertThat(thrown.isAssignableFrom(Class.forName(cause.getMessage())))
                .as("%s is a %s", cause.getMessage(), thrown.getName())
                .isTrue();
    }

    private static ProblemFacts.Vehicle vehicleBetween(ProblemFacts.Vehicle vehicle, DepotId start, DepotId end) {
        return new ProblemFacts.Vehicle(
                vehicle.vehicle(), vehicle.weightCapacity(), vehicle.volumeCapacity(), start, end);
    }

    private static ProblemFacts.Order orderAt(ProblemFacts.Order order, GeoPoint location) {
        return new ProblemFacts.Order(
                order.order(),
                order.attempt(),
                Optional.of(location),
                order.outsideServiceArea(),
                order.window(),
                order.weight(),
                order.volume(),
                order.serviceTime(),
                order.priority(),
                order.leaveAtDoor());
    }

    /** The matrix with its second location listed again at the end, its size still its locations squared. */
    private static TravelMatrix withALocationTwice(TravelMatrix matrix) {
        List<GeoPoint> locations = Stream.concat(
                        matrix.locations().stream(),
                        Stream.of(matrix.locations().get(1)))
                .toList();
        List<Integer> cells = IntStream.range(0, locations.size() * locations.size())
                .mapToObj(cell -> 0)
                .toList();
        return new TravelMatrix(locations, cells, cells);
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

    private static DailyAnswer unavailable() {
        return failedWithoutStats(SolveFailureReason.OPTIMIZER_UNAVAILABLE);
    }

    /** A solve of the date, with the depot open for the given hours. */
    private static SolveRequest openOn(DeliveryDate date, ProblemFacts.Hours hours) {
        return DailyRequests.withFacts(
                DailyRequests.on(date, DailyRequests.LIMIT),
                facts -> withDepots(
                        facts,
                        List.of(new ProblemFacts.Depot(
                                DEPOT, facts.depots().getFirst().location(), Optional.of(hours)))));
    }

    /** The day the clock jumps from 02:00 to 03:00, with a morning peak of the given hours. */
    private static SolveRequest onTheSkippedHoursDay(LocalTime peakStarts, LocalTime peakEnds) {
        TravelBuckets starting = TravelBuckets.STARTING;
        TravelBucket morning =
                new TravelBucket(peakStarts, peakEnds, starting.morningPeak().factor());
        return DailyRequests.withFacts(
                DailyRequests.on(SPRING_FORWARD, DailyRequests.LIMIT),
                facts -> withTravel(
                        facts,
                        new ProblemFacts.TravelModel(
                                new TravelBuckets(morning, starting.eveningPeak(), starting.offPeak()),
                                facts.travel().buffer(),
                                facts.travel().fixedVehicleCost(),
                                facts.travel().departureAllowance(),
                                facts.travel().doorWindowRate(),
                                facts.travel().breaksReserved())));
    }

    /** An outcome and a refusal, whose body Spring reads before the adapter sees its status. */
    private static Stream<ResponseDefinitionBuilder> answersReadInPieces() {
        return Stream.of(okJson(SOLVED), problem(422, "UNKNOWN_SOLVER"));
    }

    /** One WARN line and no ERROR, which would say the two sides of the contract have drifted. */
    private void assertOnlyWarning(String reason) {
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getLevel()).isEqualTo(Level.WARN);
            assertThat(CapturedLogs.keyValues(line)).containsEntry("reason", reason);
        });
    }

    /**
     * Interrupts a thread once it waits for more of an answer's body. It polls the thread's stack, for
     * a bounded time, for a class nested in {@link AnswerSizeLimit}, which wraps the body's stream: the
     * outer class is on the stack while the call still waits for the answer's status too.
     *
     * @return whether it interrupted the thread, or gave up waiting
     */
    private static boolean interruptOnceItReadsTheBody(Thread worker) {
        long deadline =
                System.nanoTime() + Duration.ofMillis(PAST_THE_TIMEOUT_MILLIS).toNanos();
        while (System.nanoTime() < deadline) {
            boolean readsTheBody = Stream.of(worker.getStackTrace())
                    .anyMatch(frame -> frame.getClassName().startsWith(AnswerSizeLimit.class.getName() + "$"));
            if (readsTheBody && worker.getState() == Thread.State.WAITING) {
                worker.interrupt();
                return true;
            }
            Thread.onSpinWait();
        }
        return false;
    }

    private static DailyAnswer failedWithoutStats(SolveFailureReason reason) {
        return new DailyAnswer.Failed(SolveFailure.of(reason), Optional.empty());
    }

    /**
     * Solves against a bare server on loopback, for an answer WireMock won't give: it takes the whole
     * request, sends the text, and then, if the answer has no end, spaces until the connection closes.
     */
    private static DailyAnswer solveAgainstABareServer(String answer, boolean withoutEnd) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread serving = Thread.ofVirtual().start(() -> serveOnce(server, answer, withoutEnd));
            DailyAnswer given = adapter("http://127.0.0.1:" + server.getLocalPort(), SHORT_GRACE)
                    .solve(DailyRequests.ordinaryDay());
            serving.join();
            return given;
        }
    }

    private static void serveOnce(ServerSocket server, String answer, boolean withoutEnd) {
        try (Socket client = server.accept()) {
            BufferedReader request =
                    new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
            int length = 0;
            for (String line = request.readLine(); !line.isEmpty(); line = request.readLine()) {
                if (line.toLowerCase(Locale.ROOT).startsWith(CONTENT_LENGTH)) {
                    length = Integer.parseInt(
                            line.substring(CONTENT_LENGTH.length()).strip());
                }
            }
            request.skip(length);
            OutputStream out = client.getOutputStream();
            out.write(answer.getBytes(StandardCharsets.US_ASCII));
            byte[] spaces = " ".repeat(8_192).getBytes(StandardCharsets.US_ASCII);
            while (withoutEnd) {
                out.write(spaces);
            }
        } catch (IOException closed) {
            // The adapter closed the connection, which is how an answer without end stops.
        }
    }

    /**
     * A port nothing listens on: one the system just handed out and took back. Another process could
     * bind it before the test connects; on loopback, in the instant between, that race is accepted.
     */
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
