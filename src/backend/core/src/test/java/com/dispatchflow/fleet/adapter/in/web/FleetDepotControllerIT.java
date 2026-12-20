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
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The depot operations of the generated {@code FleetDepotsApi}, as the stand-in Dispatcher, against
 * PostgreSQL (#195): the contract's validation, the statuses and headers, and what the calls store.
 *
 * <p>There is one fleet register for the whole database, so each test starts by deleting it, as
 * {@code FleetRegisterPersistenceIT} does, and the calls commit.
 */
@IntegrationTest
class FleetDepotControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6465_706fL;

    /** The {@code Accept} both apps send on every call (ADR-160 decision 4). */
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
        // The depot keeps its name: the lost update the version guards against (BR-76).
        assertThat(storedNames()).containsExactly("North");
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
    }

    @Test
    void GivenBothPreconditionHeaders_WhenAddDepot_Then400InvalidIfNoneMatch() {
        MvcTestResult result = postDepot("\"0\"", "*", "{\"name\":\"North\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("INVALID_VALUE");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_NONE_MATCH);
        assertThat(storedNames()).isEmpty();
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
        aRegisterWith(new UUID(KEY_PREFIX, 2), "North");

        MvcTestResult result = putDepot(new UUID(KEY_PREFIX, 99), "\"0\"", "{\"name\":\"Renamed\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("UNKNOWN_DEPOT");
    }

    @Test
    void GivenTheCurrentVersion_WhenChangeDepot_Then204WithTheNextETagAndItIsStored() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 3));
        aRegisterWith(depot.value(), "North");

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

    private void aRegisterWith(UUID depot, String name) {
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(DepotId.of(depot), DepotName.of(name), Optional.empty(), Optional.empty());
            registers.add(register);
        });
    }

    /** The names of the stored depots, in the order they were added. */
    private java.util.List<String> storedNames() {
        return owner.sql("SELECT name FROM fleet.depot ORDER BY position")
                .query(String.class)
                .list();
    }

    /** One string of an answer's JSON body. */
    private static String read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }
}
