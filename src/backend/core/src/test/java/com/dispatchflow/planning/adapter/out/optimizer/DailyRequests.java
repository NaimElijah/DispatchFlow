package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.Pin;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.settings.Buffer;
import com.dispatchflow.planning.domain.settings.DepartureAllowance;
import com.dispatchflow.planning.domain.settings.FixedVehicleCost;
import com.dispatchflow.planning.domain.settings.TravelBuckets;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * One daily solve that meets every rule the optimizer adapter's request follows (#198), on an
 * ordinary date or a clock-change one:
 *
 * <ul>
 *   <li>one depot with opening hours, at the matrix's first location;
 *   <li>two vehicles, {@link #V1} driven by {@link #D2} and {@link #V2} by {@link #D1}, so a driver's
 *       position is never its vehicle's, and a roster mapped by the wrong index fails (ADR-105);
 *   <li>{@link #O1}, inside the service area and pinned to {@link #V1}, which the request holds;
 *   <li>{@link #O2}, flagged outside the service area, at its second attempt, and pinned to {@link
 *       #OFF_DUTY}, a driver the request leaves out;
 *   <li>{@link #O3}, with no coordinates, which a dispatcher took off a route;
 *   <li>a matrix over three places, with no road between the depot and the second order's place.
 * </ul>
 */
final class DailyRequests {

    static final DeliveryDate ORDINARY_DAY = DeliveryDate.of(LocalDate.of(2027, 3, 10));

    /** Israel's clocks move forward at 02:00 on this Friday, so it lasts 23 hours (ADR-088). */
    static final DeliveryDate SPRING_FORWARD = DeliveryDate.of(LocalDate.of(2027, 3, 26));

    /** Israel's clocks move back at 02:00 on this Sunday, so it lasts 25 hours (ADR-088). */
    static final DeliveryDate FALL_BACK = DeliveryDate.of(LocalDate.of(2027, 10, 31));

    static final JobId JOB = JobId.of(uuid(1));
    static final PlanId PLAN = PlanId.of(uuid(2));
    static final DepotId DEPOT = DepotId.of(uuid(10));
    static final VehicleId V1 = VehicleId.of(uuid(21));
    static final VehicleId V2 = VehicleId.of(uuid(22));
    static final AccountId D1 = AccountId.of(uuid(31));
    static final AccountId D2 = AccountId.of(uuid(32));

    /** A driver the date's roster leaves out, whom O2 is pinned to. */
    static final AccountId OFF_DUTY = AccountId.of(uuid(39));

    static final OrderId O1 = OrderId.of(uuid(41));
    static final OrderId O2 = OrderId.of(uuid(42));
    static final OrderId O3 = OrderId.of(uuid(43));
    static final Seed SEED = Seed.of(4_242);
    static final SolveLimit LIMIT = SolveLimit.daily(Duration.ofSeconds(45));

    private static final GeoPoint DEPOT_PLACE = GeoPoint.of(31.2518, 34.7913);
    private static final GeoPoint PLACE_A = GeoPoint.of(31.2620, 34.8010);
    private static final GeoPoint PLACE_B = GeoPoint.of(31.2730, 34.8120);

    private DailyRequests() {}

    /**
     * The solve on {@link #ORDINARY_DAY}.
     *
     * @return the request
     */
    static SolveRequest ordinaryDay() {
        return on(ORDINARY_DAY, LIMIT);
    }

    /**
     * The solve on a date, with a limit.
     *
     * @param date the date
     * @param limit the search's limit
     * @return the request
     */
    static SolveRequest on(DeliveryDate date, SolveLimit limit) {
        ProblemFacts facts = new ProblemFacts(
                date,
                List.of(
                        new ProblemFacts.Order(
                                O1,
                                Attempt.of(1),
                                Optional.of(PLACE_A),
                                false,
                                TimeWindow.on(date, LocalTime.of(10, 0), LocalTime.of(12, 0)),
                                Weight.kilograms(new BigDecimal("12.5")),
                                Volume.litres(new BigDecimal("40")),
                                Duration.ofMinutes(5),
                                Priority.of(3),
                                false),
                        new ProblemFacts.Order(
                                O2,
                                Attempt.of(2),
                                Optional.of(PLACE_B),
                                true,
                                TimeWindow.on(date, LocalTime.of(13, 0), LocalTime.of(15, 0)),
                                Weight.kilograms(new BigDecimal("20")),
                                Volume.litres(new BigDecimal("60")),
                                Duration.ofMinutes(10),
                                Priority.of(1),
                                true),
                        new ProblemFacts.Order(
                                O3,
                                Attempt.of(1),
                                Optional.empty(),
                                false,
                                TimeWindow.on(date, LocalTime.of(9, 0), LocalTime.of(17, 0)),
                                Weight.kilograms(new BigDecimal("1")),
                                Volume.litres(new BigDecimal("2")),
                                Duration.ofMinutes(2),
                                Priority.of(5),
                                false)),
                List.of(new ProblemFacts.Depot(
                        DEPOT,
                        Optional.of(DEPOT_PLACE),
                        Optional.of(new ProblemFacts.Hours(LocalTime.of(7, 0), LocalTime.of(20, 0))))),
                List.of(
                        new ProblemFacts.Vehicle(
                                V1,
                                Weight.kilograms(new BigDecimal("800")),
                                Volume.litres(new BigDecimal("6000")),
                                DEPOT,
                                DEPOT),
                        new ProblemFacts.Vehicle(
                                V2,
                                Weight.kilograms(new BigDecimal("500")),
                                Volume.litres(new BigDecimal("4000")),
                                DEPOT,
                                DEPOT)),
                List.of(
                        new ProblemFacts.Driver(
                                D1, TimeWindow.on(date, LocalTime.of(8, 0), LocalTime.of(16, 0)), Optional.of(V2)),
                        new ProblemFacts.Driver(
                                D2, TimeWindow.on(date, LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(V1))),
                new ProblemFacts.TravelModel(
                        TravelBuckets.STARTING,
                        Buffer.STARTING,
                        new FixedVehicleCost.Off(),
                        DepartureAllowance.ofMinutes(15),
                        new SolveConfiguration.Factor(new BigDecimal("10")),
                        false),
                new TravelMatrix(
                        List.of(DEPOT_PLACE, PLACE_A, PLACE_B),
                        List.of(0, 420, TravelMatrix.NO_ROUTE, 410, 0, 300, TravelMatrix.NO_ROUTE, 310, 0),
                        List.of(0, 3_500, TravelMatrix.NO_ROUTE, 3_400, 0, 2_500, TravelMatrix.NO_ROUTE, 2_600, 0)));
        return new SolveRequest(
                JOB,
                PLAN,
                SolverName.OR_TOOLS,
                limit,
                SEED,
                facts,
                List.of(new Pin(O1, new PinTarget.ToVehicle(V1)), new Pin(O2, new PinTarget.ToDriver(OFF_DUTY))),
                List.of(O3),
                List.of());
    }

    /**
     * The solve on {@link #ORDINARY_DAY}, with its facts changed.
     *
     * @param change what to change, given the ordinary day's facts
     * @return the request
     */
    static SolveRequest withFacts(UnaryOperator<ProblemFacts> change) {
        return withFacts(ordinaryDay(), change);
    }

    /**
     * A solve with its facts changed, the rest unchanged.
     *
     * @param request the solve
     * @param change what to change, given the solve's facts
     * @return the request
     */
    static SolveRequest withFacts(SolveRequest request, UnaryOperator<ProblemFacts> change) {
        return new SolveRequest(
                request.job(),
                request.plan(),
                request.solver(),
                request.limit(),
                request.seed(),
                change.apply(request.facts()),
                request.pins(),
                request.removedByDispatcher(),
                request.locks());
    }

    /**
     * The solve on {@link #ORDINARY_DAY}, with other pins.
     *
     * @param pins the pins
     * @return the request
     */
    static SolveRequest withPins(List<Pin> pins) {
        SolveRequest ordinary = ordinaryDay();
        return new SolveRequest(
                ordinary.job(),
                ordinary.plan(),
                ordinary.solver(),
                ordinary.limit(),
                ordinary.seed(),
                ordinary.facts(),
                pins,
                ordinary.removedByDispatcher(),
                ordinary.locks());
    }

    /**
     * The solve on {@link #ORDINARY_DAY}, with other orders a dispatcher took off.
     *
     * @param removed the orders
     * @return the request
     */
    static SolveRequest withRemovedByDispatcher(List<OrderId> removed) {
        SolveRequest ordinary = ordinaryDay();
        return new SolveRequest(
                ordinary.job(),
                ordinary.plan(),
                ordinary.solver(),
                ordinary.limit(),
                ordinary.seed(),
                ordinary.facts(),
                ordinary.pins(),
                removed,
                ordinary.locks());
    }

    /** The facts with other orders, the rest unchanged. */
    static ProblemFacts withOrders(ProblemFacts facts, List<ProblemFacts.Order> orders) {
        return new ProblemFacts(
                facts.date(),
                orders,
                facts.depots(),
                facts.vehicles(),
                facts.drivers(),
                facts.travel(),
                facts.matrix());
    }

    /** The facts with other depots, the rest unchanged. */
    static ProblemFacts withDepots(ProblemFacts facts, List<ProblemFacts.Depot> depots) {
        return new ProblemFacts(
                facts.date(),
                facts.orders(),
                depots,
                facts.vehicles(),
                facts.drivers(),
                facts.travel(),
                facts.matrix());
    }

    /** The facts with other vehicles, the rest unchanged. */
    static ProblemFacts withVehicles(ProblemFacts facts, List<ProblemFacts.Vehicle> vehicles) {
        return new ProblemFacts(
                facts.date(),
                facts.orders(),
                facts.depots(),
                vehicles,
                facts.drivers(),
                facts.travel(),
                facts.matrix());
    }

    /** The facts with other drivers, the rest unchanged. */
    static ProblemFacts withDrivers(ProblemFacts facts, List<ProblemFacts.Driver> drivers) {
        return new ProblemFacts(
                facts.date(),
                facts.orders(),
                facts.depots(),
                facts.vehicles(),
                drivers,
                facts.travel(),
                facts.matrix());
    }

    /** The facts with another travel model, the rest unchanged. */
    static ProblemFacts withTravel(ProblemFacts facts, ProblemFacts.TravelModel travel) {
        return new ProblemFacts(
                facts.date(),
                facts.orders(),
                facts.depots(),
                facts.vehicles(),
                facts.drivers(),
                travel,
                facts.matrix());
    }

    /** The facts with another matrix, the rest unchanged. */
    static ProblemFacts withMatrix(ProblemFacts facts, TravelMatrix matrix) {
        return new ProblemFacts(
                facts.date(),
                facts.orders(),
                facts.depots(),
                facts.vehicles(),
                facts.drivers(),
                facts.travel(),
                matrix);
    }

    private static UUID uuid(int n) {
        return new UUID(0, n);
    }
}
