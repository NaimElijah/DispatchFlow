package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The depot operations of the generated {@code FleetDepotsApi}, as the stand-in Dispatcher, against
 * PostgreSQL: the contract's validation, the statuses and headers, and what the calls store.
 *
 * <p>There is one fleet register for the whole database, so each test starts by deleting it, as
 * {@code FleetRegisterPersistenceIT} does, and the calls commit.
 */
@IntegrationTest
class FleetDepotControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6465_706fL;

    /** The {@code Accept} the apps' shared client sends by default (ADR-160 decision 4). */
    private static final String APPS_ACCEPT =
            MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE;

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
    void GivenNoRegister_WhenAddDepotSendsIfNoneMatch_Then201WithAnETag() {
        MvcTestResult result = mvc.post()
                .uri("/api/v1/fleet/depots")
                .header(HttpHeaders.IF_NONE_MATCH, "*")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"North Depot\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        String depotId = read(result, "$.depotId");
        assertThat(result).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/fleet/depots/" + depotId);
        assertThat(storedNames()).containsExactly("North Depot");
        assertThat(recordedOutcomesNaming(UUID.fromString(depotId))).containsExactly("SUCCEEDED");
    }

    @Test
    void GivenAStaleIfMatch_WhenChangeDepot_Then412() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 1));
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(depot, DepotName.of("North"), Optional.empty(), Optional.empty());
            registers.add(register);
        });

        MvcTestResult result = mvc.put()
                .uri("/api/v1/fleet/depots/{depotId}", depot.value())
                .header(HttpHeaders.IF_MATCH, "\"5\"")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Renamed\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(result, "$.params.kind")).isEqualTo("FleetRegister");
        // The depot keeps its name: the version check stopped the stale change (BR-76).
        assertThat(storedNames()).containsExactly("North");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED STALE_VERSION");
    }

    @Test
    void GivenABlankName_WhenAddDepot_ThenBlankDepotName() {
        MvcTestResult result = mvc.post()
                .uri("/api/v1/fleet/depots")
                .header(HttpHeaders.IF_NONE_MATCH, "*")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"   \"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("BLANK_DEPOT_NAME");
        // The blank name is refused before the register is created.
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenNeitherPreconditionHeader_WhenAddDepot_Then400MissingIfMatch() {
        MvcTestResult result = postDepot(null, null, "{\"name\":\"North\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
        assertThat(storedNames()).isEmpty();
        // The interceptor's refusal is recorded, as ContractErrorHandler records a changing call's (NFR-23).
        assertThat(recordedOutcomes(traceIdOf(result)))
                .hasSize(1)
                .allSatisfy(outcome -> assertThat(outcome).startsWith("REFUSED"));
    }

    @Test
    void GivenBothPreconditionHeaders_WhenAddDepot_Then400InvalidIfNoneMatch() {
        MvcTestResult result = postDepot("\"0\"", "*", "{\"name\":\"North\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("INVALID_VALUE");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_NONE_MATCH);
        assertThat(storedNames()).isEmpty();
        assertThat(recordedOutcomes(traceIdOf(result)))
                .hasSize(1)
                .allSatisfy(outcome -> assertThat(outcome).startsWith("REFUSED"));
    }

    @Test
    void GivenAnIfNoneMatchOtherThanStar_WhenAddDepot_Then400WrongFormat() {
        MvcTestResult result = postDepot(null, "\"3\"", "{\"name\":\"North\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_FORMAT");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_NONE_MATCH);
    }

    @Test
    void GivenHalfACoordinatePair_WhenAddDepot_Then400AndNothingStored() {
        MvcTestResult result = postDepot(null, "*", "{\"name\":\"North\",\"location\":{\"latitude\":31.3}}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenNoRegister_WhenChangeDepot_Then404FleetRegister() {
        MvcTestResult result = putDepot(new UUID(KEY_PREFIX, 9), "\"0\"", "{\"name\":\"Renamed\"}");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(read(result, "$.params.kind")).isEqualTo("FleetRegister");
    }

    @Test
    void GivenAnUnknownDepot_WhenChangeDepot_Then422UnknownDepot() {
        saveRegisterWithDepot(new UUID(KEY_PREFIX, 2), "North");

        MvcTestResult result = putDepot(new UUID(KEY_PREFIX, 99), "\"0\"", "{\"name\":\"Renamed\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("UNKNOWN_DEPOT");
    }

    @Test
    void GivenTheCurrentVersion_WhenChangeDepot_Then204WithTheNextETagAndItIsStored() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 3));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result = putDepot(
                depot.value(),
                "\"0\"",
                "{\"name\":\"North Renamed\",\"location\":{\"latitude\":31.1,\"longitude\":34.2}}");

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(storedNames()).containsExactly("North Renamed");
    }

    @Test
    void GivenNoRegister_WhenADepotIsAddedWithALocationAndHours_ThenBothAreStored() {
        MvcTestResult result = postDepot(
                null,
                "*",
                "{\"name\":\"North\",\"location\":{\"latitude\":31.25,\"longitude\":34.79},"
                        + "\"hours\":{\"opens\":\"06:00\",\"closes\":\"20:00\"}}");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var stored = owner.sql("SELECT latitude, longitude, opens, closes FROM fleet.depot")
                .query((row, n) -> row.getBigDecimal("latitude") + "," + row.getBigDecimal("longitude") + ","
                        + row.getString("opens") + "," + row.getString("closes"))
                .single();
        assertThat(stored).isEqualTo("31.25,34.79,06:00:00,20:00:00");
    }

    @Test
    void GivenAPlacedDepot_WhenChangeDepotSendsOnlyALatitude_Then400AndTheLocationIsKept() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 20));
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(depot, DepotName.of("North"), Optional.of(GeoPoint.of(31.25, 34.79)), Optional.empty());
            registers.add(register);
        });

        MvcTestResult result =
                putDepot(depot.value(), "\"0\"", "{\"name\":\"North\",\"location\":{\"latitude\":31.3}}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        // The half coordinate is refused, so the stored location is left as it was (FR-130).
        var stored = owner.sql("SELECT latitude, longitude FROM fleet.depot WHERE id = ?")
                .params(depot.value())
                .query((row, n) -> row.getBigDecimal("latitude") + "," + row.getBigDecimal("longitude"))
                .single();
        assertThat(stored).isEqualTo("31.25,34.79");
    }

    @Test
    void GivenTheReturnedETag_WhenASecondDepotIsAdded_Then201WithETag1() {
        MvcTestResult first = postDepot(null, "*", "{\"name\":\"North\"}");
        assertThat(first).hasStatus(HttpStatus.CREATED);
        assertThat(first).headers().hasValue(HttpHeaders.ETAG, "\"0\"");

        MvcTestResult second = postDepot("\"0\"", null, "{\"name\":\"South\"}");

        assertThat(second).hasStatus(HttpStatus.CREATED);
        assertThat(second).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(storedNames()).containsExactly("North", "South");
    }

    @Test
    void GivenAStoredRegister_WhenAddDepotSendsIfNoneMatch_Then412() {
        saveRegisterWithDepot(new UUID(KEY_PREFIX, 21), "North");

        MvcTestResult result = postDepot(null, "*", "{\"name\":\"South\"}");

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(storedNames()).containsExactly("North");
    }

    @Test
    void GivenTheCurrentVersion_WhenChangeDepotHours_Then204WithTheNextETagAndTheyAreReadBack() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 22));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result =
                putHours(depot.value(), "\"0\"", "{\"hours\":{\"opens\":\"06:00\",\"closes\":\"20:00\"}}");

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        MvcTestResult register = getRegister();
        String opens = readValue(register, "$.depots[0].hours.opens");
        String closes = readValue(register, "$.depots[0].hours.closes");
        assertThat(opens).isEqualTo("06:00");
        assertThat(closes).isEqualTo("20:00");
    }

    @Test
    void GivenADepotChangedWithALocation_WhenTheRegisterIsRead_ThenTheLocationIsBack() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 23));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult change = putDepot(
                depot.value(),
                "\"0\"",
                "{\"name\":\"North Renamed\",\"location\":{\"latitude\":31.1,\"longitude\":34.2}}");
        assertThat(change).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult register = getRegister();
        String name = readValue(register, "$.depots[0].name");
        double latitude = readValue(register, "$.depots[0].location.latitude");
        double longitude = readValue(register, "$.depots[0].location.longitude");
        assertThat(name).isEqualTo("North Renamed");
        assertThat(latitude).isEqualTo(31.1);
        assertThat(longitude).isEqualTo(34.2);
    }

    @Test
    void GivenNoIfMatch_WhenChangeDepot_Then400MissingParameter() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 24));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result = mvc.put()
                .uri("/api/v1/fleet/depots/{depotId}", depot.value())
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Renamed\"}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenAWildcardIfMatch_WhenChangeDepot_Then400WrongFormat() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 25));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result = putDepot(depot.value(), "*", "{\"name\":\"Renamed\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_FORMAT");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenAWeakIfMatch_WhenChangeDepot_Then400WrongFormat() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 26));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result = putDepot(depot.value(), "W/\"0\"", "{\"name\":\"Renamed\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_FORMAT");
    }

    @Test
    void GivenHoursThatCloseBeforeTheyOpen_WhenChangeDepotHours_Then422AndItsRefusalIsRecorded() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 27));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result =
                putHours(depot.value(), "\"0\"", "{\"hours\":{\"opens\":\"20:00\",\"closes\":\"06:00\"}}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_DEPOT_HOURS");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED INVALID_DEPOT_HOURS");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedNames")
    void GivenARefusedName_WhenAddDepot_Then422NamesTheName(String code, String refused, Map<String, Object> params) {
        MvcTestResult result = postDepot(null, "*", "{\"name\":\"" + refused + "\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo(code);
        Map<String, Object> answered = readValue(result, "$.params");
        assertThat(answered).isEqualTo(params);
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED " + code);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedNames")
    void GivenARefusedName_WhenChangeDepot_Then422NamesTheName(
            String code, String refused, Map<String, Object> params) {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 28));
        saveRegisterWithDepot(depot.value(), "North");

        MvcTestResult result = putDepot(depot.value(), "\"0\"", "{\"name\":\"" + refused + "\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo(code);
        Map<String, Object> answered = readValue(result, "$.params");
        assertThat(answered).isEqualTo(params);
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED " + code);
    }

    static Stream<Arguments> refusedNames() {
        return Stream.of(
                Arguments.of("BLANK_DEPOT_NAME", "   ", Map.of("field", "name")),
                Arguments.of(
                        "TEXT_HAS_FORBIDDEN_CHARACTERS", "North\u202Edepot", Map.of("field", "name", "kind", "NAME")),
                Arguments.of(
                        "TEXT_TOO_LONG", "N".repeat(101), Map.of("field", "name", "kind", "NAME", "maxLength", 100)));
    }

    private MvcTestResult postDepot(
            @org.jspecify.annotations.Nullable String ifMatch,
            @org.jspecify.annotations.Nullable String ifNoneMatch,
            String body) {
        var request = mvc.post()
                .uri("/api/v1/fleet/depots")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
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

    private MvcTestResult putDepot(UUID depot, String ifMatch, String body) {
        return mvc.put()
                .uri("/api/v1/fleet/depots/{depotId}", depot)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private void saveRegisterWithDepot(UUID depot, String name) {
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(DepotId.of(depot), DepotName.of(name), Optional.empty(), Optional.empty());
            registers.add(register);
        });
    }

    private MvcTestResult putHours(UUID depot, String ifMatch, String body) {
        return mvc.put()
                .uri("/api/v1/fleet/depots/{depotId}/hours", depot)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult getRegister() {
        return mvc.get()
                .uri("/api/v1/fleet/register")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    private static String traceIdOf(MvcTestResult result) {
        return read(result, "$.traceId");
    }

    /** The outcome and error code of each audit record of the call, keyed by its trace ID. */
    private java.util.List<String> recordedOutcomes(String traceId) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(traceId)
                .query(String.class)
                .list();
    }

    /** The outcome and error code of each audit record that names the depot. */
    private java.util.List<String> recordedOutcomesNaming(UUID depot) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'DEPOT' AND n.record_id = ?
                        """).param(depot).query(String.class).list();
    }

    /** The names of the stored depots, in the order they were added. */
    private java.util.List<String> storedNames() {
        return owner.sql("SELECT name FROM fleet.depot ORDER BY position")
                .query(String.class)
                .list();
    }

    /** One string of an answer's JSON body. */
    private static String read(MvcTestResult result, String path) {
        return readValue(result, path);
    }

    /** One value of an answer's JSON body, typed by the caller. */
    private static <T> T readValue(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }
}
