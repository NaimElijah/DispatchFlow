package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.plan.Pin;
import com.dispatchflow.planning.domain.settings.FixedVehicleCost;
import com.dispatchflow.planning.domain.settings.TravelBucket;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.adapter.out.optimizer.model.DailyInputs;
import com.dispatchflow.shared.adapter.out.optimizer.model.DailyRequest;
import com.dispatchflow.shared.adapter.out.optimizer.model.DepotHours;
import com.dispatchflow.shared.adapter.out.optimizer.model.DepotSpec;
import com.dispatchflow.shared.adapter.out.optimizer.model.DriverSpec;
import com.dispatchflow.shared.adapter.out.optimizer.model.OrderSpec;
import com.dispatchflow.shared.adapter.out.optimizer.model.PinTargetNotSent;
import com.dispatchflow.shared.adapter.out.optimizer.model.PinToDriver;
import com.dispatchflow.shared.adapter.out.optimizer.model.PinToVehicle;
import com.dispatchflow.shared.adapter.out.optimizer.model.TimeLimit;
import com.dispatchflow.shared.adapter.out.optimizer.model.TravelTimeModel;
import com.dispatchflow.shared.adapter.out.optimizer.model.VehicleSpec;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.zone.ZoneOffsetTransition;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Turns a daily {@link SolveRequest} into the optimization API's {@code DailyRequest}:
 *
 * <ul>
 *   <li>its lists in the facts' own order, so that a depot, location, vehicle, driver or order is
 *       referred to by its position, each vehicle with the position of the driver rostered to it
 *       (ADR-105);
 *   <li>every time as whole seconds since the date's local midnight, through the kernel's {@link
 *       DaySeconds}, so a clock-change day counts right (ADR-088); a depot's hour or a peak's that
 *       falls in the hour the clock skips is the first moment after it, and a peak wholly in that
 *       hour isn't sent (BR-139, ADR-201);
 *   <li>the matrix as base64 of little-endian {@code int32}, row-major over its distinct locations
 *       (ADR-052);
 *   <li>the buffer as a fraction, its percent divided by 100, and the departure allowance in
 *       seconds;
 *   <li>a pin whose vehicle or driver the request leaves out as {@code TARGET_NOT_SENT};
 *   <li>each order's outside-service-area flag (ADR-139 decision 6), and no locks, which the optimizer
 *       has no rule for yet (ADR-112, ADR-121).
 * </ul>
 *
 * <p>It keeps, in {@link Positions}, what each position stands for. A request it can't send whole,
 * such as a vehicle no driver is rostered to or a location the matrix lacks, is a defect of the
 * request's assembly: it throws {@link IllegalStateException} before any call, naming no value.
 */
final class DailyRequestMapper {

    /** How far a percent's decimal point moves to make the contract's fraction: 10% is 0.1. */
    private static final int PERCENT_TO_FRACTION = 2;

    private static final long SECONDS_PER_MINUTE = 60;

    private DailyRequestMapper() {}

    /**
     * A request ready to send, and what its positions stand for.
     *
     * @param body the contract's request
     * @param positions what each position stands for
     */
    record Mapped(DailyRequest body, Positions positions) {}

    /**
     * Maps the request.
     *
     * @param request the daily solve
     * @return the contract's request and its positions
     * @throws IllegalStateException when the request can't be sent whole: a vehicle with no
     *     rostered driver or one that names a depot the request lacks, two drivers rostered to one
     *     vehicle, an order with two pins, a part listed twice, a location the matrix lacks, a
     *     matrix whose size isn't its locations squared, or a dispatcher's drop of an order the
     *     request lacks
     */
    static Mapped map(SolveRequest request) {
        ProblemFacts facts = request.facts();
        DeliveryDate date = facts.date();
        Map<GeoPoint, Integer> locations = positionsOf(facts.matrix().locations(), Function.identity());
        Map<DepotId, Integer> depots = positionsOf(facts.depots(), ProblemFacts.Depot::depot);
        Map<VehicleId, Integer> vehicles = positionsOf(facts.vehicles(), ProblemFacts.Vehicle::vehicle);
        Map<AccountId, Integer> drivers = positionsOf(facts.drivers(), ProblemFacts.Driver::driver);
        Map<OrderId, Integer> orders = positionsOf(facts.orders(), ProblemFacts.Order::order);
        Map<VehicleId, Integer> rosteredDrivers = driverIndexByVehicle(facts.drivers());
        Map<OrderId, PinTarget> pins = pinsByOrder(request.pins());

        ProblemFacts.TravelModel travel = facts.travel();
        DailyInputs inputs = new DailyInputs()
                .matrix(toContractMatrix(facts.matrix()))
                .orders(facts.orders().stream()
                        .map(order -> toOrderSpec(order, date, locations, vehicles, drivers, pins))
                        .toList())
                .depots(facts.depots().stream()
                        .map(depot -> toDepotSpec(depot, date, locations))
                        .toList())
                .vehicles(facts.vehicles().stream()
                        .map(vehicle -> toVehicleSpec(vehicle, depots, rosteredDrivers))
                        .toList())
                .drivers(facts.drivers().stream()
                        .map(driver -> new DriverSpec()
                                .shiftStart(toSecondsSinceMidnight(
                                        date, driver.shift().start()))
                                .shiftEnd(toSecondsSinceMidnight(
                                        date, driver.shift().end())))
                        .toList())
                .orderIndexesRemovedByDispatcher(toOrderIndexes(request.removedByDispatcher(), orders))
                .travel(toTravelTimeModel(travel, date))
                .dayLengthSeconds(DailyInputs.DayLengthSecondsEnum.fromValue(date.lengthInSeconds()))
                .fixedVehicleCostSeconds(
                        switch (travel.fixedVehicleCost()) {
                            case FixedVehicleCost.Off off -> 0L;
                            case FixedVehicleCost.On on -> on.cost().toSeconds();
                        })
                .doorWindowRate(travel.doorWindowRate().value())
                .breaksReserved(travel.breaksReserved())
                .departureAllowanceSeconds(travel.departureAllowance().minutes() * SECONDS_PER_MINUTE);

        DailyRequest body = new DailyRequest()
                .solver(request.solver().value())
                // Seed keeps itself within int32 (ADR-112), so this never overflows.
                .seed(Math.toIntExact(request.seed().value()))
                .budget(new TimeLimit()
                        .kind(TimeLimit.KindEnum.TIME_LIMIT)
                        .seconds(request.limit().duration().toSeconds()))
                .inputs(inputs);
        Positions positions = new Positions(
                facts.orders().stream()
                        .map(order -> new Positions.OrderAt(order.order(), order.attempt()))
                        .toList(),
                facts.vehicles().stream().map(ProblemFacts.Vehicle::vehicle).toList(),
                facts.drivers().stream().map(ProblemFacts.Driver::driver).toList(),
                pins);
        return new Mapped(body, positions);
    }

    private static OrderSpec toOrderSpec(
            ProblemFacts.Order order,
            DeliveryDate date,
            Map<GeoPoint, Integer> locations,
            Map<VehicleId, Integer> vehicles,
            Map<AccountId, Integer> drivers,
            Map<OrderId, PinTarget> pins) {
        OrderSpec spec = new OrderSpec()
                .locationIndex(order.location()
                        .map(location -> requireLocationIndex(locations, location))
                        .orElse(null))
                .weightKilograms(order.weight().kilograms())
                .volumeLitres(order.volume().litres())
                .serviceSeconds(order.serviceTime().toSeconds())
                .windowStart(toSecondsSinceMidnight(date, order.window().start()))
                .windowEnd(toSecondsSinceMidnight(date, order.window().end()))
                .priority(order.priority().level())
                .leaveAtDoor(order.leaveAtDoor())
                .outsideServiceArea(order.isOutsideServiceArea());
        PinTarget target = pins.get(order.order());
        if (target != null) {
            spec.pin(toContractPin(target, vehicles, drivers));
        }
        return spec;
    }

    /** A pin to a vehicle or a driver the request holds, by its position; any other as not sent. */
    private static com.dispatchflow.shared.adapter.out.optimizer.model.Pin toContractPin(
            PinTarget target, Map<VehicleId, Integer> vehicles, Map<AccountId, Integer> drivers) {
        return switch (target) {
            case PinTarget.ToVehicle toVehicle
            when vehicles.containsKey(toVehicle.vehicle()) ->
                new PinToVehicle()
                        .kind(PinToVehicle.KindEnum.TO_VEHICLE)
                        .vehicleIndex(vehicles.get(toVehicle.vehicle()));
            case PinTarget.ToDriver toDriver
            when drivers.containsKey(toDriver.driver()) ->
                new PinToDriver().kind(PinToDriver.KindEnum.TO_DRIVER).driverIndex(drivers.get(toDriver.driver()));
            default -> new PinTargetNotSent().kind(PinTargetNotSent.KindEnum.TARGET_NOT_SENT);
        };
    }

    private static DepotSpec toDepotSpec(
            ProblemFacts.Depot depot, DeliveryDate date, Map<GeoPoint, Integer> locations) {
        return new DepotSpec()
                .locationIndex(depot.location()
                        .map(location -> requireLocationIndex(locations, location))
                        .orElse(null))
                .hours(depot.hours()
                        .map(hours -> new DepotHours()
                                .opens(toSecondsSinceMidnight(date, hours.opens()))
                                .closes(toSecondsSinceMidnight(date, hours.closes())))
                        .orElse(null));
    }

    private static VehicleSpec toVehicleSpec(
            ProblemFacts.Vehicle vehicle, Map<DepotId, Integer> depots, Map<VehicleId, Integer> rosteredDrivers) {
        Integer driver = rosteredDrivers.get(vehicle.vehicle());
        if (driver == null) {
            throw new IllegalStateException("A daily solve's vehicle has no driver rostered to it (ADR-105)");
        }
        return new VehicleSpec()
                .startDepotIndex(requireDepotIndex(depots, vehicle.startDepot()))
                .endDepotIndex(requireDepotIndex(depots, vehicle.endDepot()))
                .weightCapacityKilograms(vehicle.weightCapacity().kilograms())
                .volumeCapacityLitres(vehicle.volumeCapacity().litres())
                .driverIndex(driver);
    }

    private static TravelTimeModel toTravelTimeModel(ProblemFacts.TravelModel travel, DeliveryDate date) {
        return new TravelTimeModel()
                .buckets(Stream.of(
                                travel.buckets().morningPeak(), travel.buckets().eveningPeak())
                        .map(peak -> toContractBucket(peak, date))
                        // A peak wholly in the hour the clock skips has no moment that day (ADR-201).
                        .filter(peak -> peak.getStart() < peak.getEnd())
                        .toList())
                .offPeakFactor(travel.buckets().offPeak().value())
                .bufferFraction(travel.buffer().percent().movePointLeft(PERCENT_TO_FRACTION));
    }

    private static com.dispatchflow.shared.adapter.out.optimizer.model.TravelBucket toContractBucket(
            TravelBucket bucket, DeliveryDate date) {
        return new com.dispatchflow.shared.adapter.out.optimizer.model.TravelBucket()
                .start(toSecondsSinceMidnight(date, bucket.start()))
                .end(toSecondsSinceMidnight(date, bucket.end()))
                .factor(bucket.factor().value());
    }

    /** The matrix's base durations and distances, each as base64 of little-endian int32 (ADR-052). */
    private static com.dispatchflow.shared.adapter.out.optimizer.model.TravelMatrix toContractMatrix(
            TravelMatrix matrix) {
        int count = matrix.locations().size();
        long cells = (long) count * count;
        if (matrix.seconds().size() != cells || matrix.metres().size() != cells) {
            throw new IllegalStateException("The travel matrix doesn't hold its locations squared (ADR-052)");
        }
        return new com.dispatchflow.shared.adapter.out.optimizer.model.TravelMatrix()
                .locationCount(count)
                .durations(toLittleEndianBase64(matrix.seconds()))
                .distances(toLittleEndianBase64(matrix.metres()));
    }

    private static String toLittleEndianBase64(List<Integer> values) {
        ByteBuffer bytes = ByteBuffer.allocate(values.size() * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        values.forEach(bytes::putInt);
        return Base64.getEncoder().encodeToString(bytes.array());
    }

    private static Set<Integer> toOrderIndexes(List<OrderId> removed, Map<OrderId, Integer> orders) {
        Set<Integer> indexes = new LinkedHashSet<>();
        for (OrderId order : removed) {
            Integer index = orders.get(order);
            if (index == null) {
                throw new IllegalStateException("A dispatcher's drop names an order the daily solve lacks");
            }
            indexes.add(index);
        }
        return indexes;
    }

    /** Each vehicle's rostered driver, by the driver's position. */
    private static Map<VehicleId, Integer> driverIndexByVehicle(List<ProblemFacts.Driver> drivers) {
        Map<VehicleId, Integer> rostered = new HashMap<>();
        for (int index = 0; index < drivers.size(); index++) {
            int driver = index;
            drivers.get(index).vehicle().ifPresent(vehicle -> {
                if (rostered.putIfAbsent(vehicle, driver) != null) {
                    throw new IllegalStateException("Two of a daily solve's drivers are rostered to one vehicle");
                }
            });
        }
        return rostered;
    }

    private static Map<OrderId, PinTarget> pinsByOrder(List<Pin> pins) {
        Map<OrderId, PinTarget> byOrder = new HashMap<>();
        for (Pin pin : pins) {
            if (byOrder.putIfAbsent(pin.order(), pin.target()) != null) {
                throw new IllegalStateException("An order of a daily solve has two pins");
            }
        }
        return byOrder;
    }

    private static <T, K> Map<K, Integer> positionsOf(List<T> items, Function<T, K> key) {
        Map<K, Integer> positions = new HashMap<>();
        for (int index = 0; index < items.size(); index++) {
            if (positions.putIfAbsent(key.apply(items.get(index)), index) != null) {
                throw new IllegalStateException("A daily solve lists one of its parts twice");
            }
        }
        return positions;
    }

    private static int requireLocationIndex(Map<GeoPoint, Integer> locations, GeoPoint location) {
        Integer index = locations.get(location);
        if (index == null) {
            throw new IllegalStateException("A location of a daily solve is missing from its matrix (ADR-052)");
        }
        return index;
    }

    private static int requireDepotIndex(Map<DepotId, Integer> depots, DepotId depot) {
        Integer index = depots.get(depot);
        if (index == null) {
            throw new IllegalStateException("A daily solve's vehicle names a depot the request lacks");
        }
        return index;
    }

    /** An instant on the date as whole seconds since its local midnight (ADR-088). */
    private static long toSecondsSinceMidnight(DeliveryDate date, IsraelDateTime time) {
        Instant instant = time.toInstant();
        return DaySeconds.at(date, instant).seconds();
    }

    /**
     * A depot's hour or a peak's on the date, as whole seconds since its local midnight (ADR-088). It
     * holds on every date, so nobody chose it for this one: in the hour the clock skips, which {@link
     * IsraelDateTime} refuses, it is the first moment after that hour (BR-139, ADR-201).
     */
    private static long toSecondsSinceMidnight(DeliveryDate date, LocalTime hour) {
        LocalDateTime local = date.value().atTime(hour);
        ZoneOffsetTransition clockChange = IsraelDateTime.ZONE.getRules().getTransition(local);
        boolean isSkipped = clockChange != null && clockChange.isGap();
        return toSecondsSinceMidnight(date, IsraelDateTime.of(isSkipped ? clockChange.getDateTimeAfter() : local));
    }
}
