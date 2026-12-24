package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.fleet.application.service.FleetDesk;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.VehicleId;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.util.List;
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
 * The roster operations of the generated {@code FleetRostersApi}, as the stand-in Dispatcher, against
 * PostgreSQL (#210): the statuses and headers, the roster's entity tag, and what the calls store.
 *
 * <p>The fleet register is one record the register's tests empty before each test, and a fill reads
 * every driver record, which the driver tests share, so each test empties the register and deletes
 * every driver record, as the driver tests do, before registering the two seeded Driver accounts it
 * uses, {@code driver-4} and {@code driver-5}. Each test rosters its own date of 2034, which no
 * other class rosters, and the calls commit.
 */
@IntegrationTest
class FleetRosterControllerIT {

    /** The {@code Accept} both apps send on every call (ADR-160 decision 4). */
    private static final String APPS_ACCEPT =
            MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";
    private static final AccountId DRIVER = TestActors.of("driver-4").account();
    private static final AccountId OTHER_DRIVER = TestActors.of("driver-5").account();
    private static final GeoPoint DEPOT_AT = GeoPoint.of(31.2518, 34.7913);
    private static final String DAY_SHIFT = "{\"start\":\"08:00\",\"end\":\"16:00\"}";
    /** The day Israel's clocks go forward in 2027, when 02:00 to 03:00 doesn't happen (BR-111). */
    private static final LocalDate SPRING_FORWARD = LocalDate.of(2027, 3, 26);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private AddDepot addDepot;

    @Autowired
    private AddVehicle addVehicle;

    @Autowired
    private RegisterDriver registerDriver;

    @Autowired
    private FillDayRoster fillDayRoster;

    @Autowired
    private FleetQueries fleetQueries;

    @BeforeEach
    void startWithNoRegisterAndNoDriver() {
        owner.sql("DELETE FROM fleet.vehicle").update();
        owner.sql("DELETE FROM fleet.depot").update();
        owner.sql("DELETE FROM fleet.fleet_register").update();
        owner.sql("DELETE FROM fleet.driver_weekly_shift").update();
        owner.sql("DELETE FROM fleet.driver").update();
    }

    @Test
    void GivenADateNobodyRostered_WhenTheRosterIsRead_Then200EmptyWithNoETag() {
        MvcTestResult result = getRoster(day(1));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().doesNotContainHeader(HttpHeaders.ETAG);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(result, "$.date")).isEqualTo(day(1).toString());
        assertThat(this.<List<?>>readValue(result, "$.entries")).isEmpty();
        assertThat(this.<List<?>>readValue(result, "$.unavailableVehicleIds")).isEmpty();
    }

    @Test
    void GivenADateNobodyRostered_WhenAShiftIsSetWithIfNoneMatch_Then204AndTheRosterReadsBackWithItsETag() {
        desk().driver(DRIVER, desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT)));

        MvcTestResult changed = putShift(day(2), DRIVER, HttpHeaders.IF_NONE_MATCH, "*", DAY_SHIFT);

        assertThat(changed).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(changed).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        MvcTestResult read = getRoster(day(2));
        assertThat(read).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(read(read, "$.entries[0].accountId"))
                .isEqualTo(DRIVER.value().toString());
        assertThat(read(read, "$.entries[0].shift.start")).isEqualTo("08:00");
        assertThat(read(read, "$.entries[0].shift.end")).isEqualTo("16:00");
        assertThat(read(read, "$.entries[0].vehicleChoice")).isEqualTo("NOT_SET");
        assertThat(this.<Boolean>readValue(read, "$.entries[0].available")).isTrue();
        assertThat(read(read, "$.entries[0].status")).isEqualTo("ACTIVE");
    }

    @Test
    void GivenAStaleIfMatch_WhenTheShiftIsChanged_Then412() {
        desk().driver(DRIVER, desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT)));
        desk().fill(day(3));

        MvcTestResult result = putShift(day(3), DRIVER, HttpHeaders.IF_MATCH, "\"5\"", DAY_SHIFT);

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(result, "$.params.kind")).isEqualTo("DayRoster");
        assertThat(getRoster(day(3))).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
    }

    @Test
    void GivenAStoredRoster_WhenAChangeSendsIfNoneMatch_Then412() {
        desk().driver(DRIVER, desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT)));
        desk().fill(day(4));

        MvcTestResult result = putShift(day(4), DRIVER, HttpHeaders.IF_NONE_MATCH, "*", DAY_SHIFT);

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
    }

    @Test
    void GivenTwoDriversWithDefaults_WhenTheDateIsFilled_Then200WithBothFilledAndTheETag() {
        DepotId depot = desk().depotAt(DEPOT_AT);
        desk().driver(DRIVER, desk().van("Van 1", "1111111", depot));
        desk().driver(OTHER_DRIVER, desk().van("Van 2", "2222222", depot));

        MvcTestResult result = mvc.post()
                .uri("/api/v1/fleet/rosters/{date}/fill", day(5))
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(this.<List<String>>readValue(result, "$.filled"))
                .containsExactly(DRIVER.value().toString(), OTHER_DRIVER.value().toString());
        assertThat(this.<List<?>>readValue(result, "$.skipped")).isEmpty();
        assertThat(read(getRoster(day(5)), "$.entries[1].vehicleChoice")).isEqualTo("ASSIGNED");
    }

    @Test
    void GivenADriverWhoseDefaultVanAnotherDriverHas_WhenTheDateIsFilled_ThenTheyAreSkippedWithTheCodeAndParams() {
        VehicleId van = desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT));
        desk().driver(DRIVER, van);
        desk().driver(OTHER_DRIVER, van);

        MvcTestResult result = mvc.post()
                .uri("/api/v1/fleet/rosters/{date}/fill", day(6))
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(read(result, "$.skipped[0].accountId"))
                .isEqualTo(OTHER_DRIVER.value().toString());
        assertThat(read(result, "$.skipped[0].code")).isEqualTo("VEHICLE_ALREADY_ASSIGNED");
        assertThat(read(result, "$.skipped[0].params.vehicle"))
                .isEqualTo(van.value().toString());
        assertThat(read(result, "$.skipped[0].params.driver"))
                .isEqualTo(DRIVER.value().toString());
    }

    @Test
    void GivenARosteredDriver_WhenTheirVehicleIsTakenThenGiven_ThenEachAnswers204WithTheNextETag() {
        VehicleId van = desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT));
        desk().driver(DRIVER, van);
        desk().fill(day(7));

        MvcTestResult taken = mvc.delete()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", day(7), DRIVER.value())
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
        MvcTestResult given = mvc.put()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", day(7), DRIVER.value())
                .header(HttpHeaders.IF_MATCH, "\"1\"")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleId\":\"" + van.value() + "\"}")
                .exchange();

        assertThat(taken).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(taken).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(given).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(given).headers().hasValue(HttpHeaders.ETAG, "\"2\"");
        MvcTestResult read = getRoster(day(7));
        assertThat(read(read, "$.entries[0].vehicleChoice")).isEqualTo("ASSIGNED");
        assertThat(read(read, "$.entries[0].vehicleId")).isEqualTo(van.value().toString());
    }

    @Test
    void GivenAShiftThatStartsInTheSkippedHour_WhenChanged_Then422NonexistentLocalTime() {
        desk().driver(DRIVER, desk().van("Van 1", "1111111", desk().depotAt(DEPOT_AT)));

        MvcTestResult result = putShift(
                SPRING_FORWARD, DRIVER, HttpHeaders.IF_NONE_MATCH, "*", "{\"start\":\"02:30\",\"end\":\"10:00\"}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("NONEXISTENT_LOCAL_TIME");
        assertThat(this.<List<?>>readValue(getRoster(SPRING_FORWARD), "$.entries"))
                .isEmpty();
    }

    @Test
    void GivenADateNobodyRostered_WhenTheVehicleIsTaken_Then422DriverNotRostered() {
        MvcTestResult result = mvc.delete()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", day(8), DRIVER.value())
                .header(HttpHeaders.IF_NONE_MATCH, "*")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DRIVER_NOT_ROSTERED");
        assertThat(read(result, "$.params.driver")).isEqualTo(DRIVER.value().toString());
    }

    private FleetDesk desk() {
        return new FleetDesk(addDepot, addVehicle, registerDriver, fillDayRoster, fleetQueries);
    }

    /** A date of 2034 that this class alone rosters. */
    private static LocalDate day(int n) {
        return LocalDate.of(2034, 2, 1).plusDays(n);
    }

    private MvcTestResult getRoster(LocalDate date) {
        return mvc.get()
                .uri("/api/v1/fleet/rosters/{date}", date)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    private MvcTestResult putShift(LocalDate date, AccountId driver, String header, String value, String body) {
        return mvc.put()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/shift", date, driver.value())
                .header(header, value)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    /** One string of an answer's JSON body. */
    private static String read(MvcTestResult result, String path) {
        return JsonPath.read(content(result), path);
    }

    /** One value of an answer's JSON body, typed by the caller. */
    private <T> T readValue(MvcTestResult result, String path) {
        return JsonPath.read(content(result), path);
    }

    private static String content(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }
}
