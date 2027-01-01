package com.dispatchflow.planning.application.service;

import static com.dispatchflow.planning.application.service.DayToSolve.DATE;
import static com.dispatchflow.planning.application.service.DayToSolve.DEPOT;
import static com.dispatchflow.planning.application.service.DayToSolve.DEPOT_AT;
import static com.dispatchflow.planning.application.service.DayToSolve.FIRST_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.FOURTH_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.O4;
import static com.dispatchflow.planning.application.service.DayToSolve.SECOND_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.THIRD_PLACE;
import static com.dispatchflow.planning.application.service.DayToSolve.TODAY;
import static com.dispatchflow.planning.application.service.DayToSolve.order;
import static com.dispatchflow.planning.application.service.DayToSolve.orderAt;
import static com.dispatchflow.planning.application.service.DayToSolve.rostered;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.aPlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.evaluationOf;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.stopId;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.planning.application.port.out.FixedSolveConfiguration;
import com.dispatchflow.planning.application.port.out.InMemoryStoredMatrices;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.RecordedTravelTimes;
import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.plan.InMemoryPlanRepository;
import com.dispatchflow.planning.application.port.out.settings.InMemoryPlanningSettingsRepository;
import com.dispatchflow.planning.application.port.out.solvejob.InMemorySolveJobRepository;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.application.spi.ExecutionFacts;
import com.dispatchflow.planning.application.spi.LiveStateFact;
import com.dispatchflow.planning.application.spi.StartedRoutesFact;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.Pin;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.settings.PlanningSettings;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link SolveRequestAssembler#assembleDailySolveRequest}: the request a claimed daily job sends,
 * built from the date's orders, Fleet's register and roster, the plan, the settings and the
 * configured values, over a matrix it reuses or asks the road network for (FR-15, FR-19, FR-91,
 * FR-146, ADR-052, ADR-105).
 */
class SolveRequestAssemblerTest {

    private static final Instant REQUESTED = Instant.parse("2027-06-15T04:00:00Z");
    private static final JobId JOB = JobId.of(uuid(5_001));
    private static final Seed SEED = Seed.of(4_242);
    private static final SolveLimit LIMIT = SolveLimit.daily(Duration.ofSeconds(30));

    private final InMemoryPlanRepository plans = new InMemoryPlanRepository();
    private final InMemorySolveJobRepository jobs = new InMemorySolveJobRepository();
    private final InMemoryStoredMatrices storedMatrices = new InMemoryStoredMatrices();
    private StoredMatrices matrices = storedMatrices;
    private final RecordedTravelTimes travelTimes = new RecordedTravelTimes();
    private final PlanningSettings settings = PlanningSettings.startingValues();
    private SolveConfiguration.Values configured = FixedSolveConfiguration.DEFAULTS;
    private RegisterFacts register = DayToSolve.register();
    private RosterFacts roster = DayToSolve.roster();

    private SolveRequestAssembler assembler(FixedOrdersForDate orders) {
        return new SolveRequestAssembler(
                travelTimes,
                new SolveRequestAssemblerChange(
                        plans,
                        jobs,
                        new InMemoryPlanningSettingsRepository(settings),
                        new FixedSolveConfiguration(configured),
                        matrices,
                        new FixedFleetFacts(register, roster),
                        orders,
                        point -> {
                            throw new AssertionError("a daily solve asks no service-area check");
                        },
                        new NoExecutionFacts()));
    }

    private SolveRequestAssembler assembler(List<OrderFact> orders) {
        return assembler(new FixedOrdersForDate(orders));
    }

    /** A draft plan of the date with its solve requested: the job and its plan, as the claim finds them. */
    private Plan aSolvingPlan() {
        return queueJobOf(aPlan().draft());
    }

    private Plan queueJobOf(Plan plan) {
        SolveJob job = plan.requestSolve(
                JOB,
                SolverName.OR_TOOLS,
                LIMIT,
                SEED,
                LaneCapacity.readUnderLock(Lane.DAILY, List.of(), List.of()),
                TODAY,
                REQUESTED);
        plans.addSaved(plan);
        jobs.add(job);
        return plan;
    }

    // ---- the matrix (ADR-052)

    @Test
    void GivenNoStoredMatrix_WhenTheDailyRequestIsAssembled_ThenTravelTimesBuildsOne() {
        Plan plan = aSolvingPlan();

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        List<GeoPoint> locations = List.of(DEPOT_AT, FIRST_PLACE, SECOND_PLACE, THIRD_PLACE);
        assertThat(travelTimes.asked()).containsExactly(locations);
        assertThat(request.facts().matrix()).isEqualTo(RecordedTravelTimes.matrixOver(locations));
        assertThat(request.job()).isEqualTo(JOB);
        assertThat(request.plan()).isEqualTo(plan.id());
        assertThat(request.solver()).isEqualTo(SolverName.OR_TOOLS);
        assertThat(request.limit()).isEqualTo(LIMIT);
        assertThat(request.seed()).isEqualTo(SEED);
        assertThat(storedMatrices.stored()).isEmpty();
    }

    @Test
    void GivenAMatchingStoredMatrix_WhenTheDailyRequestIsAssembled_ThenTravelTimesIsNotAsked() {
        Plan plan = aSolvingPlan();
        TravelMatrix stored = RecordedTravelTimes.matrixOver(List.of(DEPOT_AT, FIRST_PLACE, SECOND_PLACE, THIRD_PLACE));
        storedMatrices.addSaved(plan.id(), stored);

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(travelTimes.asked()).isEmpty();
        assertThat(request.facts().matrix()).isEqualTo(stored);
    }

    @Test
    void GivenAStoredMatrixOverOtherLocations_WhenTheDailyRequestIsAssembled_ThenTravelTimesBuildsANewOne() {
        Plan plan = aSolvingPlan();
        storedMatrices.addSaved(plan.id(), RecordedTravelTimes.matrixOver(List.of(DEPOT_AT, FIRST_PLACE)));

        assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(travelTimes.asked()).hasSize(1);
    }

    @Test
    void
            GivenOrdersInAnyOrder_WhenTheDailyRequestIsAssembled_ThenTheLocationsFollowTheDepotsAndThenTheOrdersByTheirIds() {
        aSolvingPlan();
        List<OrderFact> shuffled = List.of(
                order(O3, THIRD_PLACE), order(O1, FIRST_PLACE), order(O2, FIRST_PLACE), order(O4, SECOND_PLACE));

        SolveRequest request = assembler(shuffled).assembleDailySolveRequest(DATE, JOB);

        // O1 and O2 share the first place, O3 is at the third and O4 at the second.
        assertThat(request.facts().matrix().locations())
                .containsExactly(DEPOT_AT, FIRST_PLACE, THIRD_PLACE, SECOND_PLACE);
        assertThat(request.facts().orders())
                .extracting(ProblemFacts.Order::order)
                .containsExactly(O1, O2, O3, O4);
    }

    @Test
    void GivenAnOrderWithoutALocation_WhenTheDailyRequestIsAssembled_ThenItIsSentWithoutOneAndTheMatrixLeavesItOut() {
        aSolvingPlan();

        SolveRequest request = assembler(List.of(order(O1, FIRST_PLACE), orderAt(O2, Optional.empty())))
                .assembleDailySolveRequest(DATE, JOB);

        assertThat(request.facts().matrix().locations()).containsExactly(DEPOT_AT, FIRST_PLACE);
        assertThat(request.facts().orders())
                .extracting(ProblemFacts.Order::location)
                .containsExactly(Optional.of(FIRST_PLACE), Optional.empty());
    }

    @Test
    void GivenAnOrderAddedWhileTheMatrixWasBuilt_WhenTheDailyRequestIsAssembled_ThenTheNeedIsReadAgain() {
        aSolvingPlan();
        List<OrderFact> before = List.of(order(O1, FIRST_PLACE));
        List<OrderFact> after = List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE));

        SolveRequest request = assembler(new FixedOrdersForDate(before, after)).assembleDailySolveRequest(DATE, JOB);

        assertThat(travelTimes.asked())
                .containsExactly(List.of(DEPOT_AT, FIRST_PLACE), List.of(DEPOT_AT, FIRST_PLACE, SECOND_PLACE));
        assertThat(request.facts().orders())
                .extracting(ProblemFacts.Order::order)
                .containsExactly(O1, O2);
        assertThat(request.facts().matrix().locations()).containsExactly(DEPOT_AT, FIRST_PLACE, SECOND_PLACE);
    }

    @Test
    void GivenAnOrderCancelledWhileTheMatrixWasBuilt_WhenTheDailyRequestIsAssembled_ThenTheMatrixServesAsItIs() {
        aSolvingPlan();
        List<OrderFact> before = List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE));
        List<OrderFact> after = List.of(order(O1, FIRST_PLACE));

        SolveRequest request = assembler(new FixedOrdersForDate(before, after)).assembleDailySolveRequest(DATE, JOB);

        assertThat(travelTimes.asked()).hasSize(1);
        assertThat(request.facts().orders())
                .extracting(ProblemFacts.Order::order)
                .containsExactly(O1);
        assertThat(request.facts().matrix().locations()).containsExactly(DEPOT_AT, FIRST_PLACE, SECOND_PLACE);
    }

    @Test
    void GivenTheFactsKeepChanging_WhenTheDailyRequestIsAssembled_ThenStaleVersionAfterThreeReads() {
        aSolvingPlan();
        FixedOrdersForDate growing = new FixedOrdersForDate(
                List.of(order(O1, FIRST_PLACE)),
                List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE)),
                List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE), order(O3, THIRD_PLACE)),
                List.of(
                        order(O1, FIRST_PLACE),
                        order(O2, SECOND_PLACE),
                        order(O3, THIRD_PLACE),
                        order(O4, FOURTH_PLACE)),
                List.of(
                        order(O1, FIRST_PLACE),
                        order(O2, SECOND_PLACE),
                        order(O3, THIRD_PLACE),
                        order(O4, FOURTH_PLACE)),
                List.of(
                        order(O1, FIRST_PLACE),
                        order(O2, SECOND_PLACE),
                        order(O3, THIRD_PLACE),
                        order(O4, FOURTH_PLACE),
                        order(OrderId.of(uuid(399)), GeoPoint.of(31.3, 34.84))));
        SolveRequestAssembler assembler = assembler(growing);

        assertThatThrownBy(() -> assembler.assembleDailySolveRequest(DATE, JOB)).isInstanceOf(StaleVersion.class);

        // Three reads, as SolveRequestAssembler.MATRIX_NEED_READS says.
        assertThat(travelTimes.asked()).hasSize(3);
    }

    @Test
    void GivenTheRoadNetworkIsDown_WhenTheDailyRequestIsAssembled_ThenRoadNetworkUnavailable() {
        aSolvingPlan();
        travelTimes.goDown();

        assertThatThrownBy(() -> assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB))
                .isInstanceOf(RoadNetworkUnavailable.class);
    }

    @Test
    void GivenADateWithNoOrders_WhenTheDailyRequestIsAssembled_ThenNoOrdersToSolveAndTheRoadNetworkIsNotAsked() {
        aSolvingPlan();

        assertThatThrownBy(() -> assembler(List.of()).assembleDailySolveRequest(DATE, JOB))
                .isInstanceOf(NoOrdersToSolve.class);

        assertThat(travelTimes.asked()).isEmpty();
    }

    @Test
    void GivenNoJobWithTheId_WhenTheDailyRequestIsAssembled_ThenNotFound() {
        assertThatThrownBy(() -> assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB))
                .isInstanceOfSatisfying(
                        NotFound.class, missing -> assertThat(missing.id()).isEqualTo(JOB.value()));
    }

    // ---- the fleet (ADR-105)

    @Test
    void GivenAnUnavailableDriver_WhenTheDailyRequestIsAssembled_ThenTheirVehicleIsLeftOut() {
        aSolvingPlan();

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(request.facts().vehicles())
                .extracting(ProblemFacts.Vehicle::vehicle)
                .containsExactly(V1, V2);
        assertThat(request.facts().drivers())
                .extracting(ProblemFacts.Driver::driver)
                .containsExactly(D1, D2);
        assertThat(request.facts().drivers())
                .extracting(ProblemFacts.Driver::vehicle)
                .containsExactly(Optional.of(V1), Optional.of(V2));
    }

    @Test
    void
            GivenAnInactiveVehicleAndAnUnavailableOne_WhenTheDailyRequestIsAssembled_ThenBothAreLeftOutAndTheirDriversDriveNothing() {
        aSolvingPlan();
        VehicleFact inactive = new VehicleFact(
                V2,
                DayToSolve.vehicle(V2).name(),
                DayToSolve.vehicle(V2).weightCapacity(),
                DayToSolve.vehicle(V2).volumeCapacity(),
                DEPOT,
                DEPOT,
                false);
        register = DayToSolve.registerWith(DayToSolve.vehicle(V1), inactive, DayToSolve.vehicle(V3));
        roster = DayToSolve.rosterWith(
                List.of(V3), rostered(D1, V1, true), rostered(D2, V2, true), rostered(DayToSolve.D3, V3, true));

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(request.facts().vehicles())
                .extracting(ProblemFacts.Vehicle::vehicle)
                .containsExactly(V1);
        assertThat(request.facts().drivers())
                .extracting(ProblemFacts.Driver::vehicle)
                .containsExactly(Optional.of(V1), Optional.<VehicleId>empty(), Optional.<VehicleId>empty());
        assertThat(request.facts().depots())
                .extracting(ProblemFacts.Depot::depot)
                .containsExactly(DEPOT);
    }

    // ---- the travel model (FR-321, BR-120, FR-81, ADR-121)

    @Test
    void GivenTheConfiguredValues_WhenTheDailyRequestIsAssembled_ThenTheTravelModelCarriesThemWithTheSettings() {
        aSolvingPlan();
        configured = new SolveConfiguration.Values(
                new SolveConfiguration.Factor(BigDecimal.valueOf(3)),
                new SolveConfiguration.Factor(BigDecimal.valueOf(4)),
                Duration.ofMinutes(2),
                true);

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        ProblemFacts.TravelModel travel = request.facts().travel();
        assertThat(travel.doorWindowRate()).isEqualTo(new SolveConfiguration.Factor(BigDecimal.valueOf(3)));
        assertThat(travel.breaksReserved()).isTrue();
        assertThat(travel.buckets()).isEqualTo(settings.travelBuckets());
        assertThat(travel.buffer()).isEqualTo(settings.buffer());
        assertThat(travel.fixedVehicleCost()).isEqualTo(settings.fixedVehicleCost());
        assertThat(travel.departureAllowance()).isEqualTo(settings.departureAllowance());
        assertThat(request.facts().date()).isEqualTo(DATE);
    }

    @Test
    void
            GivenTheStoredMatrixGoneBetweenTheTwoReads_WhenTheDailyRequestIsAssembled_ThenTheNeedIsReadAgainAndAMatrixBuilt() {
        Plan plan = aSolvingPlan();
        storedMatrices.addSaved(
                plan.id(), RecordedTravelTimes.matrixOver(List.of(DEPOT_AT, FIRST_PLACE, SECOND_PLACE, THIRD_PLACE)));
        matrices = new GoneAfterItsFirstMatch(storedMatrices);

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(travelTimes.asked()).containsExactly(List.of(DEPOT_AT, FIRST_PLACE, SECOND_PLACE, THIRD_PLACE));
        assertThat(request.facts().matrix().locations())
                .containsExactly(DEPOT_AT, FIRST_PLACE, SECOND_PLACE, THIRD_PLACE);
    }

    @Test
    void GivenTheDatesLastOrderCancelledWhileTheMatrixWasBuilt_WhenTheDailyRequestIsAssembled_ThenNoOrdersToSolve() {
        aSolvingPlan();
        FixedOrdersForDate emptied = new FixedOrdersForDate(List.of(order(O1, FIRST_PLACE)), List.of());

        assertThatThrownBy(() -> assembler(emptied).assembleDailySolveRequest(DATE, JOB))
                .isInstanceOf(NoOrdersToSolve.class);
        assertThat(travelTimes.asked()).hasSize(1);
    }

    // ---- the plan's pins and drops (FR-91, FR-146, BR-95)

    @Test
    void
            GivenADispatchersDropOfAnEarlierAttempt_WhenTheDailyRequestIsAssembled_ThenItIsNotSentForTheOrdersNextAttempt() {
        Plan ready = aPlan().ready();
        StopId o2 = stopId(ready, O2);
        ready.takeOffRoute(o2, evaluationOf(ready).removing(o2).build(), TODAY);
        queueJobOf(ready);
        OrderFact first = order(O2, SECOND_PLACE);
        OrderFact second = new OrderFact(
                O2,
                first.attempt().next(),
                first.location(),
                first.isOutsideServiceArea(),
                first.window(),
                first.weight(),
                first.volume(),
                first.serviceTime(),
                first.priority(),
                first.leaveAtDoor(),
                first.placedAt(),
                first.lastChangedAt());

        SolveRequest request = assembler(List.of(order(O1, FIRST_PLACE), second, order(O3, THIRD_PLACE)))
                .assembleDailySolveRequest(DATE, JOB);

        assertThat(request.removedByDispatcher()).isEmpty();
        assertThat(request.facts().orders())
                .extracting(ProblemFacts.Order::order)
                .contains(O2);
    }

    @Test
    void GivenADispatchersDropAndAPin_WhenTheDailyRequestIsAssembled_ThenTheyAreSentWithTheOrdersTheyConcern() {
        Plan ready = aPlan().ready();
        StopId o2 = stopId(ready, O2);
        ready.takeOffRoute(o2, evaluationOf(ready).removing(o2).build(), TODAY);
        ready.pin(O3, new PinTarget.ToVehicle(V1), evaluationOf(ready).build(), TODAY);
        queueJobOf(ready);

        SolveRequest request = assembler(DayToSolve.orders()).assembleDailySolveRequest(DATE, JOB);

        assertThat(request.removedByDispatcher()).containsExactly(O2);
        assertThat(request.pins()).containsExactly(new Pin(O3, new PinTarget.ToVehicle(V1)));
        assertThat(request.locks()).isEmpty();
    }

    @Test
    void GivenAPinOfAnOrderNoLongerOnTheDate_WhenTheDailyRequestIsAssembled_ThenThePinIsLeftOut() {
        Plan ready = aPlan().ready();
        ready.pin(O3, new PinTarget.ToVehicle(V1), evaluationOf(ready).build(), TODAY);
        queueJobOf(ready);

        SolveRequest request = assembler(List.of(order(O1, FIRST_PLACE), order(O2, SECOND_PLACE)))
                .assembleDailySolveRequest(DATE, JOB);

        assertThat(request.pins()).isEmpty();
    }

    /**
     * The stored matrices, as a cleanup that dropped the plan's matrix just after the first read
     * found it would leave them: only the first lookup finds it.
     */
    private static final class GoneAfterItsFirstMatch implements StoredMatrices {

        private final StoredMatrices kept;
        private boolean found;

        GoneAfterItsFirstMatch(StoredMatrices kept) {
            this.kept = kept;
        }

        @Override
        public void store(PlanId plan, JobId job, TravelMatrix matrix) {
            kept.store(plan, job, matrix);
        }

        @Override
        public Optional<TravelMatrix> of(PlanId plan) {
            return found ? Optional.empty() : kept.of(plan);
        }

        @Override
        public Optional<TravelMatrix> findMatching(PlanId plan, List<GeoPoint> locations) {
            if (found) {
                return Optional.empty();
            }
            Optional<TravelMatrix> match = kept.findMatching(plan, locations);
            found = match.isPresent();
            return match;
        }

        @Override
        public int eraseLocationsDatedBefore(DeliveryDate cutoff) {
            return kept.eraseLocationsDatedBefore(cutoff);
        }
    }

    /** Live Operations' facts, which only a re-optimization asks for. */
    private static final class NoExecutionFacts implements ExecutionFacts {

        @Override
        public StartedRoutesFact getStartedAmong(List<RouteId> routes, List<StopId> stops) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }

        @Override
        public List<StopId> listStopsReportedSince(List<StopId> stops, Instant since) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }

        @Override
        public LiveStateFact getLiveState(List<RouteId> routes, List<StopId> stops, Instant now) {
            throw new AssertionError("a daily solve asks Live Operations nothing");
        }
    }
}
