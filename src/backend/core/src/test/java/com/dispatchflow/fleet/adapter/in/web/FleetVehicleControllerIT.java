package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * The vehicle operations of the generated {@code FleetVehiclesApi}, as the stand-in Dispatcher,
 * against PostgreSQL: the contract's validation, the statuses, headers and {@code params},
 * and what the calls store.
 *
 * <p>There is one fleet register for the whole database, so each test starts by deleting it, as
 * {@code FleetDepotControllerIT} does, and the calls commit.
 */
@IntegrationTest
class FleetVehicleControllerIT {

    private static final UUID NORTH = new UUID(0x0190a5e2_7665_6869L, 1);
    private static final UUID SOUTH = new UUID(0x0190a5e2_7665_6869L, 2);
    private static final UUID UNKNOWN = new UUID(0x0190a5e2_7665_6869L, 99);

    private static final JsonMapper JSON = JsonMapper.shared();

    /** The {@code Accept} the apps' shared client sends by default (ADR-160 decision 4). */
    private static final MediaType[] APPS_ACCEPT = {MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON};

    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private Transactions transactions;

    @Autowired
    private FleetRegisterRepository registers;

    @BeforeEach
    void startWithNoRegister() {
        owner.sql("DELETE FROM fleet.vehicle").update();
        owner.sql("DELETE FROM fleet.depot").update();
        owner.sql("DELETE FROM fleet.fleet_register").update();
    }

    @Test
    void GivenADepot_WhenAddVehicleIsCalled_Then201WithTheNewETag() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of()));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        String vehicleId = read(result, "$.vehicleId");
        assertThat(result).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/fleet/vehicles/" + vehicleId);
        assertThat(recordedOutcomesNaming(UUID.fromString(vehicleId))).containsExactly("SUCCEEDED");
        Map<String, Object> stored = read(getRegister(), "$.vehicles[0]");
        assertThat(stored)
                .containsOnly(
                        Map.entry("vehicleId", vehicleId),
                        Map.entry("name", "Vehicle A"),
                        Map.entry("plate", "1234567"),
                        Map.entry("capacityKg", 800.5),
                        Map.entry("capacityLitres", 6000.25),
                        Map.entry("startDepotId", NORTH.toString()),
                        Map.entry("endDepotId", SOUTH.toString()),
                        Map.entry("active", true));
    }

    @Test
    void GivenADepot_WhenVehiclesAreAddedOneByOne_ThenFiveAreReadBackAndASixteenthIsRefused() {
        saveRegisterWithTwoDepots();

        addVehicles(1, 5);

        List<String> names = read(getRegister(), "$.vehicles[*].name");
        assertThat(names).containsExactly("Vehicle 1", "Vehicle 2", "Vehicle 3", "Vehicle 4", "Vehicle 5");

        addVehicles(6, 15);
        MvcTestResult sixteenth = postVehicle("\"15\"", null, bodyWith(Map.of("name", "Vehicle 16", "plate", "P16")));

        assertRefused(sixteenth, "FLEET_FULL", Map.of("limit", 15));
        assertThat(storedNames()).hasSize(15);
    }

    @Test
    void GivenAWeightWithThreeDecimals_WhenAddVehicleIsCalled_ThenQuantityOutOfRange() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of("capacityKg", 800.125)));

        assertRefused(result, "QUANTITY_OUT_OF_RANGE", Map.of("measure", "WEIGHT"));
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenAVolumeWithThreeDecimals_WhenAddVehicleIsCalled_ThenQuantityOutOfRange() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of("capacityLitres", 6000.125)));

        assertRefused(result, "QUANTITY_OUT_OF_RANGE", Map.of("measure", "VOLUME"));
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"capacityKg", "capacityLitres"})
    void GivenAZeroCapacity_WhenAddVehicleIsCalled_Then400TooSmall(String capacity) {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of(capacity, 0)));

        assertInvalid(result, "TOO_SMALL", capacity);
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"capacityKg", "capacityLitres"})
    void GivenAZeroCapacity_WhenChangeVehicleIsCalled_Then400TooSmall(String capacity) {
        String vehicle = addVehicleToNewRegister();

        MvcTestResult result = putVehicle(vehicle, "\"1\"", bodyWith(Map.of("name", "Renamed", capacity, 0)));

        assertInvalid(result, "TOO_SMALL", capacity);
        assertThat(storedNames()).containsExactly("Vehicle A");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"name", "plate", "capacityKg", "capacityLitres", "startDepotId", "endDepotId"})
    void GivenAMissingDetail_WhenAddVehicleIsCalled_Then400Required(String detail) {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWithout(detail));

        assertInvalid(result, "REQUIRED", detail);
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"name", "plate", "capacityKg", "capacityLitres", "startDepotId", "endDepotId"})
    void GivenAMissingDetail_WhenChangeVehicleIsCalled_Then400Required(String detail) {
        String vehicle = addVehicleToNewRegister();

        MvcTestResult result = putVehicle(vehicle, "\"1\"", bodyWithout(detail));

        assertInvalid(result, "REQUIRED", detail);
        assertThat(storedNames()).containsExactly("Vehicle A");
    }

    @Test
    void GivenAnUnknownDepot_WhenAddVehicleIsCalled_Then422UnknownDepot() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of("endDepotId", UNKNOWN)));

        assertRefused(result, "UNKNOWN_DEPOT", Map.of("depot", UNKNOWN.toString()));
    }

    @Test
    void GivenNoRegister_WhenAddVehicleSendsIfNoneMatch_Then422UnknownDepotAndNothingIsStored() {
        MvcTestResult result = postVehicle(null, "*", bodyWith(Map.of()));

        assertRefused(result, "UNKNOWN_DEPOT", Map.of("depot", NORTH.toString()));
        assertThat(owner.sql("SELECT count(*) FROM fleet.fleet_register")
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenAnActiveVehicle_WhenAnotherIsAddedWithItsPlateUnhyphenated_Then422DuplicatePlate() {
        saveRegisterWithTwoDepots();
        String first = read(postVehicle("\"0\"", null, bodyWith(Map.of())), "$.vehicleId");

        MvcTestResult result = postVehicle("\"1\"", null, bodyWith(Map.of("name", "Vehicle B", "plate", "1234567")));

        assertRefused(result, "DUPLICATE_PLATE", Map.of("usedBy", first));
        assertThat(storedNames()).containsExactly("Vehicle A");
    }

    @Test
    void GivenAStaleIfMatch_WhenAddVehicleIsCalled_Then412() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"5\"", null, bodyWith(Map.of()));

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(this.<String>read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenNeitherPreconditionHeader_WhenAddVehicleIsCalled_Then400MissingIfMatch() {
        MvcTestResult result = postVehicle(null, null, bodyWith(Map.of()));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(this.<String>read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenBothPreconditionHeaders_WhenAddVehicleIsCalled_Then400InvalidIfNoneMatch() {
        MvcTestResult result = postVehicle("\"0\"", "*", bodyWith(Map.of()));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo("INVALID_VALUE");
        assertThat(this.<String>read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_NONE_MATCH);
    }

    @Test
    void GivenAWeakIfMatch_WhenAddVehicleIsCalled_Then400WrongFormat() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("W/\"0\"", null, bodyWith(Map.of()));

        assertWrongFormat(result, HttpHeaders.IF_MATCH);
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenAnIfNoneMatchOtherThanStar_WhenAddVehicleIsCalled_Then400WrongFormat() {
        MvcTestResult result = postVehicle(null, "\"3\"", bodyWith(Map.of()));

        assertWrongFormat(result, HttpHeaders.IF_NONE_MATCH);
    }

    @Test
    void GivenTheCurrentVersion_WhenChangeVehicleIsCalled_Then204WithTheNextETagAndEveryDetailIsReadBack() {
        String vehicle = addVehicleToNewRegister();

        MvcTestResult result = putVehicle(
                vehicle,
                "\"1\"",
                bodyWith(Map.of(
                        "name",
                        "Renamed",
                        "plate",
                        "ab-1",
                        "capacityKg",
                        450.75,
                        "capacityLitres",
                        3000.5,
                        "startDepotId",
                        SOUTH,
                        "endDepotId",
                        NORTH)));

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"2\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(recordedOutcomesNaming(UUID.fromString(vehicle))).containsExactly("SUCCEEDED", "SUCCEEDED");
        Map<String, Object> stored = read(getRegister(), "$.vehicles[0]");
        assertThat(stored)
                .containsOnly(
                        Map.entry("vehicleId", vehicle),
                        Map.entry("name", "Renamed"),
                        Map.entry("plate", "AB1"),
                        Map.entry("capacityKg", 450.75),
                        Map.entry("capacityLitres", 3000.5),
                        Map.entry("startDepotId", SOUTH.toString()),
                        Map.entry("endDepotId", NORTH.toString()),
                        Map.entry("active", true));
    }

    @Test
    void GivenAStaleIfMatch_WhenChangeVehicleIsCalled_Then412AndTheVehicleIsKept() {
        String vehicle = addVehicleToNewRegister();

        MvcTestResult result = putVehicle(vehicle, "\"0\"", bodyWith(Map.of("name", "Renamed")));

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(this.<String>read(result, "$.code")).isEqualTo("STALE_VERSION");
        // The vehicle keeps its name: the lost update the version guards against (BR-76).
        assertThat(storedNames()).containsExactly("Vehicle A");
        assertThat(recordedOutcomes(result)).containsExactly("REFUSED STALE_VERSION");
    }

    @Test
    void GivenNoRegister_WhenChangeVehicleIsCalled_Then404FleetRegister() {
        MvcTestResult result = putVehicle(UNKNOWN.toString(), "\"0\"", bodyWith(Map.of()));

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(this.<String>read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(this.<String>read(result, "$.params.kind")).isEqualTo("FleetRegister");
    }

    @Test
    void GivenAnUnknownVehicle_WhenChangeVehicleIsCalled_Then422UnknownVehicle() {
        saveRegisterWithTwoDepots();

        MvcTestResult result = putVehicle(UNKNOWN.toString(), "\"0\"", bodyWith(Map.of()));

        assertRefused(result, "UNKNOWN_VEHICLE", Map.of("vehicle", UNKNOWN.toString()));
    }

    @ParameterizedTest(name = "{0} at {1}")
    @MethodSource("refusedTexts")
    void GivenARefusedText_WhenAddVehicleIsCalled_Then422NamesItsField(
            String code, String field, String refused, Map<String, Object> params) {
        saveRegisterWithTwoDepots();

        MvcTestResult result = postVehicle("\"0\"", null, bodyWith(Map.of(field, refused)));

        assertRefused(result, code, params);
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0} at {1}")
    @MethodSource("refusedTexts")
    void GivenARefusedText_WhenChangeVehicleIsCalled_Then422NamesItsField(
            String code, String field, String refused, Map<String, Object> params) {
        String vehicle = addVehicleToNewRegister();

        MvcTestResult result = putVehicle(vehicle, "\"1\"", bodyWith(Map.of(field, refused)));

        assertRefused(result, code, params);
        assertThat(storedNames()).containsExactly("Vehicle A");
    }

    static Stream<Arguments> refusedTexts() {
        return Stream.of(
                Arguments.of("BLANK_VEHICLE_NAME", "name", "   ", Map.of("field", "name")),
                Arguments.of(
                        "TEXT_HAS_FORBIDDEN_CHARACTERS",
                        "name",
                        "Vehicle\u202EA",
                        Map.of("field", "name", "kind", "NAME")),
                Arguments.of(
                        "TEXT_TOO_LONG",
                        "name",
                        "V".repeat(101),
                        Map.of("field", "name", "kind", "NAME", "maxLength", 100)),
                Arguments.of("INVALID_PLATE", "plate", " - ", Map.of("field", "plate")),
                Arguments.of("INVALID_PLATE", "plate", "12345678901", Map.of("field", "plate")));
    }

    /** A register at version 0 with the depots {@link #NORTH} and {@link #SOUTH}, and no vehicle. */
    private void saveRegisterWithTwoDepots() {
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(DepotId.of(NORTH), DepotName.of("North"), Optional.empty(), Optional.empty());
            register.addDepot(DepotId.of(SOUTH), DepotName.of("South"), Optional.empty(), Optional.empty());
            registers.add(register);
        });
    }

    /**
     * Adds {@link #bodyWith}'s vehicle to a new register, which is then at version 1, and gives its
     * ID.
     */
    private String addVehicleToNewRegister() {
        saveRegisterWithTwoDepots();
        return read(postVehicle("\"0\"", null, bodyWith(Map.of())), "$.vehicleId");
    }

    /** Adds the vehicles numbered {@code from} to {@code to}, each at the version the last one left. */
    private void addVehicles(int from, int to) {
        IntStream.rangeClosed(from, to).forEach(n -> {
            MvcTestResult added = postVehicle(
                    "\"" + (n - 1) + "\"", null, bodyWith(Map.of("name", "Vehicle " + n, "plate", "P" + n)));
            assertThat(added).hasStatus(HttpStatus.CREATED);
            assertThat(added).headers().hasValue(HttpHeaders.ETAG, "\"" + n + "\"");
        });
    }

    /** A whole request body, with some of its properties replaced. */
    private static String bodyWith(Map<String, Object> replaced) {
        Map<String, Object> body = wholeBody();
        body.putAll(replaced);
        return JSON.writeValueAsString(body);
    }

    /** A request body with one of its properties left out. */
    private static String bodyWithout(String property) {
        Map<String, Object> body = wholeBody();
        body.remove(property);
        return JSON.writeValueAsString(body);
    }

    private static Map<String, Object> wholeBody() {
        return new HashMap<>(Map.of(
                "name",
                "Vehicle A",
                "plate",
                "12-345-67",
                "capacityKg",
                800.5,
                "capacityLitres",
                6000.25,
                "startDepotId",
                NORTH,
                "endDepotId",
                SOUTH));
    }

    private MvcTestResult postVehicle(@Nullable String ifMatch, @Nullable String ifNoneMatch, String body) {
        var request = mvc.post()
                .uri("/api/v1/fleet/vehicles")
                .accept(APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (ifMatch != null) {
            request = request.header(HttpHeaders.IF_MATCH, ifMatch);
        }
        if (ifNoneMatch != null) {
            request = request.header(HttpHeaders.IF_NONE_MATCH, ifNoneMatch);
        }
        return request.exchange();
    }

    private MvcTestResult putVehicle(String vehicle, String ifMatch, String body) {
        return mvc.put()
                .uri("/api/v1/fleet/vehicles/{vehicleId}", vehicle)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult getRegister() {
        return mvc.get().uri("/api/v1/fleet/register").accept(APPS_ACCEPT).exchange();
    }

    /** The answer is a 422 with exactly this code and {@code params}, and its refusal is recorded. */
    private void assertRefused(MvcTestResult result, String code, Map<String, Object> params) {
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(this.<String>read(result, "$.code")).isEqualTo(code);
        assertThat(this.<Map<String, Object>>read(result, "$.params")).isEqualTo(params);
        assertThat(recordedOutcomes(result)).containsExactly("REFUSED " + code);
    }

    /** The answer is a 400 whose one error is at this property of the body. */
    private void assertInvalid(MvcTestResult result, String code, String property) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<List<Object>>read(result, "$.errors")).hasSize(1);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo(code);
        assertThat(this.<String>read(result, "$.errors[0].pointer")).isEqualTo("/" + property);
    }

    /** The answer is a 400 that names the header as wrongly written. */
    private void assertWrongFormat(MvcTestResult result, String header) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo("WRONG_FORMAT");
        assertThat(this.<String>read(result, "$.errors[0].parameter.name")).isEqualTo(header);
    }

    /** The outcome and error code of each audit record of a refused call, found by its trace ID. */
    private List<String> recordedOutcomes(MvcTestResult result) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(this.<String>read(result, "$.traceId"))
                .query(String.class)
                .list();
    }

    /** The outcome and error code of each audit record that names the vehicle. */
    private List<String> recordedOutcomesNaming(UUID vehicle) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'VEHICLE' AND n.record_id = ?
                        """).param(vehicle).query(String.class).list();
    }

    /** The names of the stored vehicles, in the order they were added. */
    private List<String> storedNames() {
        return owner.sql("SELECT name FROM fleet.vehicle ORDER BY position")
                .query(String.class)
                .list();
    }

    /** One value of an answer's JSON body, typed by the caller. */
    private <T> T read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }
}
