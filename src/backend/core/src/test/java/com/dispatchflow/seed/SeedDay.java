package com.dispatchflow.seed;

import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.DepotFact.OpeningHours;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.orders.application.api.OrderFact;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.TextKind;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * One seeded delivery day, read from a JSON file once when a stand-in bean is created (#113): a
 * depot, its vehicles, the rostered drivers and the day's orders, in the shape {@link
 * com.dispatchflow.fleet.application.api.FleetFacts} and {@link
 * com.dispatchflow.orders.application.api.OrdersForDate} answer. It lets Planning run the
 * background solve of ARD §5.2 (FR-15 to FR-19) end to end before Fleet (#210) and Customers &amp;
 * Orders (#211) store the real reads, which delete this ticket's files.
 *
 * <p>The register is date-independent, so it is built here and copied into every answer. The file
 * names no date: each shift and window is a pair of Israel wall-clock times placed on whatever date
 * is asked ({@link #rosterOn} and {@link #ordersOn}), because a fixed date would fall into the past
 * and {@code Plan.open} refuses one (BR-118). The orders' {@code placedAt} and {@code lastChangedAt}
 * are fixed instants from the file, never the clock, so a solve reads the same day every run.
 *
 * <p>A bad entry fails the context's start with a message that names the entry (fail fast): no
 * seeded day is better than one that a solve would misread. The entries are built through the
 * kernel's factories, so the same rules that guard real data guard the seed, and no order ID,
 * vehicle ID or driver account repeats, nor does one vehicle take two drivers. The committed file
 * rosters the five seeded Driver accounts of {@code seeded-accounts.properties}
 * ({@code …e001} to {@code …e005}), so a day solved under {@code just core-run} sends its routes to
 * accounts that exist.
 *
 * @param register the register every answer copies: the depot and vehicles, all active
 * @param drivers the rostered drivers, with their shift as wall-clock times
 * @param orders the day's orders, with their window as wall-clock times
 * @param placedAt when every order joined the date (BR-71), a fixed instant from the file
 * @param lastChangedAt when every order last changed (FR-397, BR-82), a fixed instant from the file
 */
record SeedDay(
        RegisterFacts register,
        List<SeededDriver> drivers,
        List<SeededOrder> orders,
        Instant placedAt,
        Instant lastChangedAt) {

    /** The seed file on the test classpath, which {@code just core-run} reads too. */
    static final String RESOURCE = "/seed/day.json";

    /** Copies the lists so the record is immutable. */
    SeedDay {
        drivers = List.copyOf(drivers);
        orders = List.copyOf(orders);
    }

    /**
     * Reads {@value #RESOURCE} from the test classpath.
     *
     * @param mapper the JSON mapper Spring Boot provides (Jackson 3)
     * @return the seeded day
     * @throws IllegalStateException when the file is missing, unreadable, not JSON, or holds a bad
     *     entry, naming what is wrong
     */
    static SeedDay fromClasspath(ObjectMapper mapper) {
        byte[] bytes;
        try (InputStream in = SeedDay.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("The seed file " + RESOURCE + " is missing from the test classpath");
            }
            bytes = in.readAllBytes();
        } catch (IOException unread) {
            throw new IllegalStateException("The seed file " + RESOURCE + " can't be read", unread);
        }
        return read(mapper, bytes, RESOURCE);
    }

    /**
     * Reads a seed day from given bytes, so a test can feed a broken one without committing a file.
     *
     * @param mapper the JSON mapper
     * @param json the file's bytes
     * @param source what to name in a refusal, such as the file's path
     * @return the seeded day
     * @throws IllegalStateException when the bytes aren't JSON or hold a bad entry, naming what is
     *     wrong
     */
    static SeedDay read(ObjectMapper mapper, byte[] json, String source) {
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JacksonException broken) {
            // The parser's message can quote any part of the file, so it is dropped: only where it
            // broke goes into the message. A field's own refusal quotes just that field, which is safe.
            // A StreamConstraintsException (deep nesting, or a number of over 1,000 digits) carries no
            // location, so then even that is left out.
            var at = broken.getLocation();
            String where = at == null ? "" : ", at line " + at.getLineNr() + ", column " + at.getColumnNr();
            throw new IllegalStateException("The seed file " + source + " isn't JSON" + where);
        }
        if (!root.isObject()) {
            throw refused(source, "the file", "isn't a JSON object");
        }

        JsonNode depotNode = required(root, "depot", "the file", source);
        DepotId depotId = DepotId.of(uuid(depotNode, "id", "the depot", source));
        DepotFact depot = new DepotFact(
                depotId,
                Optional.of(geoPoint(depotNode, "the depot", source)),
                Optional.of(openingHours(depotNode, "the depot", source)));

        List<VehicleFact> vehicles = new ArrayList<>();
        Set<DepotId> depots = Set.of(depotId);
        Set<UUID> vehicleIds = new HashSet<>();
        for (JsonNode node : array(root, "vehicles", "the file", source)) {
            VehicleFact built = vehicle(node, depots, source);
            if (!vehicleIds.add(built.vehicle().value())) {
                throw refused(source, "vehicle " + built.vehicle().value(), "is listed twice");
            }
            vehicles.add(built);
        }

        List<SeededDriver> drivers = new ArrayList<>();
        Set<UUID> driverAccounts = new HashSet<>();
        Set<UUID> drivenVehicles = new HashSet<>();
        for (JsonNode node : array(root, "drivers", "the file", source)) {
            SeededDriver built = driver(node, vehicleIds, source);
            if (!driverAccounts.add(built.driver().value())) {
                throw refused(source, "driver " + built.driver().value(), "is listed twice");
            }
            if (!drivenVehicles.add(built.vehicle().value())) {
                throw refused(source, "driver " + built.driver().value(), "drives a vehicle another driver drives");
            }
            drivers.add(built);
        }

        List<SeededOrder> orders = new ArrayList<>();
        Set<UUID> orderIds = new HashSet<>();
        for (JsonNode node : array(root, "orders", "the file", source)) {
            SeededOrder built = order(node, source);
            if (!orderIds.add(built.order().value())) {
                throw refused(source, "order " + built.order().value(), "is listed twice");
            }
            orders.add(built);
        }

        return new SeedDay(
                new RegisterFacts(List.of(depot), vehicles),
                drivers,
                orders,
                instant(root, "placedAt", "the file", source),
                instant(root, "lastChangedAt", "the file", source));
    }

    /**
     * The roster of a date: every seeded driver, active and available, with their shift placed on
     * that date (FR-54). No vehicle is marked unavailable.
     *
     * @param date the date to place the shifts on
     * @return the date's roster
     */
    RosterFacts rosterOn(DeliveryDate date) {
        List<RosteredDriver> rostered = drivers.stream()
                .map(driver -> new RosteredDriver(
                        driver.driver(),
                        TimeWindow.on(date, driver.shiftStart(), driver.shiftEnd()),
                        Optional.of(driver.vehicle()),
                        true,
                        DriverStatusFact.ACTIVE))
                .toList();
        return new RosterFacts(date, rostered, List.of());
    }

    /**
     * The uncancelled orders of a date: every seeded order, with its window placed on that date,
     * inside the service area and not left at the door (FR-15).
     *
     * @param date the date to place the windows on
     * @return the date's orders
     */
    List<OrderFact> ordersOn(DeliveryDate date) {
        return orders.stream()
                .map(order -> new OrderFact(
                        order.order(),
                        Attempt.FIRST,
                        Optional.of(order.location()),
                        false,
                        TimeWindow.on(date, order.windowStart(), order.windowEnd()),
                        order.weight(),
                        order.volume(),
                        order.serviceTime(),
                        order.priority(),
                        false,
                        placedAt,
                        lastChangedAt))
                .toList();
    }

    private static VehicleFact vehicle(JsonNode node, Set<DepotId> depots, String source) {
        VehicleId id = VehicleId.of(uuid(node, "id", "a vehicle", source));
        String entry = "vehicle " + id.value();
        DepotId startDepot = DepotId.of(uuid(node, "startDepot", entry, source));
        DepotId endDepot = DepotId.of(uuid(node, "endDepot", entry, source));
        if (!depots.contains(startDepot) || !depots.contains(endDepot)) {
            throw refused(source, entry, "starts or ends at a depot the seed has no depot for");
        }
        return new VehicleFact(
                id,
                plainName(node, "name", entry, source),
                weight(node, "weightKg", entry, source),
                volume(node, "volumeL", entry, source),
                startDepot,
                endDepot,
                true);
    }

    private static SeededDriver driver(JsonNode node, Set<UUID> vehicleIds, String source) {
        AccountId account = AccountId.of(uuid(node, "account", "a driver", source));
        String entry = "driver " + account.value();
        UUID vehicle = uuid(node, "vehicle", entry, source);
        if (!vehicleIds.contains(vehicle)) {
            throw refused(source, entry, "drives a vehicle the seed has no vehicle for");
        }
        LocalTime start = localTime(node, "shiftStart", entry, source);
        LocalTime end = localTime(node, "shiftEnd", entry, source);
        if (!start.isBefore(end)) {
            throw refused(source, entry, "has a shift that ends before it starts");
        }
        return new SeededDriver(account, start, end, VehicleId.of(vehicle));
    }

    private static SeededOrder order(JsonNode node, String source) {
        OrderId id = OrderId.of(uuid(node, "id", "an order", source));
        String entry = "order " + id.value();
        LocalTime start = localTime(node, "windowStart", entry, source);
        LocalTime end = localTime(node, "windowEnd", entry, source);
        if (!start.isBefore(end)) {
            throw refused(source, entry, "has a window that ends before it starts");
        }
        int serviceMinutes = intValue(node, "serviceMinutes", entry, source);
        if (serviceMinutes <= 0) {
            throw refused(source, entry, "has a service time that is not positive");
        }
        return new SeededOrder(
                id,
                geoPoint(node, entry, source),
                start,
                end,
                weight(node, "weightKg", entry, source),
                volume(node, "volumeL", entry, source),
                Duration.ofMinutes(serviceMinutes),
                priority(node, entry, source));
    }

    private static GeoPoint geoPoint(JsonNode node, String entry, String source) {
        double latitude = number(node, "latitude", entry, source).doubleValue();
        double longitude = number(node, "longitude", entry, source).doubleValue();
        try {
            return GeoPoint.of(latitude, longitude);
        } catch (RuleViolation outOfRange) {
            throw refused(source, entry, "has a location that isn't WGS 84 degrees", outOfRange);
        }
    }

    private static OpeningHours openingHours(JsonNode node, String entry, String source) {
        LocalTime opens = localTime(node, "opens", entry, source);
        LocalTime closes = localTime(node, "closes", entry, source);
        if (!opens.isBefore(closes)) {
            throw refused(source, entry, "closes before it opens");
        }
        return new OpeningHours(opens, closes);
    }

    private static Weight weight(JsonNode node, String field, String entry, String source) {
        try {
            return Weight.kilograms(number(node, field, entry, source).decimalValue());
        } catch (RuleViolation badWeight) {
            throw refused(source, entry, "has a " + field + " that is not a positive weight in range", badWeight);
        }
    }

    private static Volume volume(JsonNode node, String field, String entry, String source) {
        try {
            return Volume.litres(number(node, field, entry, source).decimalValue());
        } catch (RuleViolation badVolume) {
            throw refused(source, entry, "has a " + field + " that is not a positive volume in range", badVolume);
        }
    }

    private static Priority priority(JsonNode node, String entry, String source) {
        try {
            return Priority.of(intValue(node, "priority", entry, source));
        } catch (RuleViolation badPriority) {
            throw refused(source, entry, "has a priority outside 1 to 5", badPriority);
        }
    }

    private static PlainText plainName(JsonNode node, String field, String entry, String source) {
        String raw = requiredText(node, field, entry, source);
        PlainText name;
        try {
            name = PlainText.of(TextKind.NAME, raw);
        } catch (RuleViolation badName) {
            throw refused(source, entry, "has a " + field + " that is not plain text in range", badName);
        }
        if (name.isEmpty()) {
            throw refused(source, entry, "has a blank " + field);
        }
        return name;
    }

    private static UUID uuid(JsonNode node, String field, String entry, String source) {
        String raw = requiredText(node, field, entry, source);
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException notAUuid) {
            throw refused(source, entry, "has a " + field + " \"" + raw + "\" that is no UUID");
        }
    }

    private static LocalTime localTime(JsonNode node, String field, String entry, String source) {
        String raw = requiredText(node, field, entry, source);
        try {
            return LocalTime.parse(raw);
        } catch (DateTimeParseException notATime) {
            throw refused(source, entry, "has a " + field + " \"" + raw + "\" that is no time of day");
        }
    }

    private static Instant instant(JsonNode parent, String field, String entry, String source) {
        String raw = requiredText(parent, field, entry, source);
        try {
            return Instant.parse(raw);
        } catch (DateTimeParseException notAnInstant) {
            throw refused(source, entry, "has a " + field + " \"" + raw + "\" that is no instant");
        }
    }

    private static String requiredText(JsonNode node, String field, String entry, String source) {
        String value = node.path(field).stringValue(null);
        if (value == null) {
            throw refused(source, entry, "is missing a text " + field);
        }
        return value;
    }

    private static JsonNode number(JsonNode node, String field, String entry, String source) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) {
            throw refused(source, entry, "is missing a number " + field);
        }
        return value;
    }

    private static int intValue(JsonNode node, String field, String entry, String source) {
        // The core's JSON refuses a decimal where a whole number is meant (accept-float-as-int=false)
        // and a number too big for the column; reading the tree by hand skips those, so check here: a
        // float such as 8.0 or 1e1 is not a whole number, and a value past int range is out of range.
        JsonNode value = number(node, field, entry, source);
        if (!value.isIntegralNumber()) {
            throw refused(source, entry, "has a " + field + " that is not a whole number");
        }
        if (!value.canConvertToInt()) {
            throw refused(source, entry, "has a " + field + " that is out of range");
        }
        return value.intValue();
    }

    private static JsonNode required(JsonNode root, String field, String entry, String source) {
        JsonNode value = root.path(field);
        if (!value.isObject()) {
            throw refused(source, entry, "is missing an object " + field);
        }
        return value;
    }

    private static Iterable<JsonNode> array(JsonNode root, String field, String entry, String source) {
        JsonNode value = root.path(field);
        if (!value.isArray()) {
            throw refused(source, entry, "is missing an array " + field);
        }
        return value.values();
    }

    private static IllegalStateException refused(String source, String entry, String reason) {
        return new IllegalStateException("The seed file " + source + ": " + entry + " " + reason);
    }

    private static IllegalStateException refused(String source, String entry, String reason, Throwable cause) {
        return new IllegalStateException("The seed file " + source + ": " + entry + " " + reason, cause);
    }

    /**
     * One rostered driver as the file holds them: an account, a shift as two wall-clock times, and
     * the vehicle they drive. The shift becomes a {@link TimeWindow} on the asked date.
     *
     * @param driver the driver's account
     * @param shiftStart when the shift starts, an Israel wall-clock time
     * @param shiftEnd when the shift ends, after {@code shiftStart}
     * @param vehicle the vehicle they drive that date
     */
    record SeededDriver(AccountId driver, LocalTime shiftStart, LocalTime shiftEnd, VehicleId vehicle) {}

    /**
     * One order as the file holds them: its location and demand, and its window as two wall-clock
     * times, which become a {@link TimeWindow} on the asked date.
     *
     * @param order the order
     * @param location its customer's coordinates
     * @param windowStart when the window opens, an Israel wall-clock time
     * @param windowEnd when the window closes, after {@code windowStart}
     * @param weight its weight demand
     * @param volume its volume demand
     * @param serviceTime how long it takes to serve
     * @param priority its priority
     */
    record SeededOrder(
            OrderId order,
            GeoPoint location,
            LocalTime windowStart,
            LocalTime windowEnd,
            Weight weight,
            Volume volume,
            Duration serviceTime,
            Priority priority) {}
}
