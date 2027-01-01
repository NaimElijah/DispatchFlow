package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.application.service.FleetDesk;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DayRosterId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
 * uses, {@code driver-4} and {@code driver-5}. Each test rosters its own date of 2034, or the shared
 * clock's own day, which no other class rosters, and the calls commit.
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

    /** How long a raced call may wait for the other. */
    private static final Duration RACE_WAIT = Duration.ofSeconds(20);

    @Autowired
    private MockMvcTester mvc;

    /** The core's own pool, connected as {@code app}, which sees the state of {@code app}'s sessions. */
    @Autowired
    private JdbcClient app;

    @Autowired
    private Transactions transactions;

    @Autowired
    private DayRosterRepository rosters;

    @Autowired
    private SettableClock clock;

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
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));

        MvcTestResult changed = putShift(day(2), DRIVER, HttpHeaders.IF_NONE_MATCH, "*", DAY_SHIFT);

        assertThat(changed).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(changed).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        MvcTestResult read = getRoster(day(2));
        assertThat(read).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(read(read, "$.entries[0].accountId"))
                .isEqualTo(DRIVER.value().toString());
        assertThat(read(read, "$.entries[0].shift.start")).isEqualTo("08:00");
        assertThat(read(read, "$.entries[0].shift.end")).isEqualTo("16:00");
        assertThat(read(read, "$.entries[0].vehicle.kind")).isEqualTo("NOT_SET");
        assertThat(this.<Boolean>readValue(read, "$.entries[0].available")).isTrue();
        assertThat(read(read, "$.entries[0].status")).isEqualTo("ACTIVE");
    }

    @Test
    void GivenAStaleIfMatch_WhenTheShiftIsChanged_Then412() {
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));
        desk().fillRoster(day(3));

        MvcTestResult result = putShift(day(3), DRIVER, HttpHeaders.IF_MATCH, "\"5\"", DAY_SHIFT);

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(result, "$.params.kind")).isEqualTo("DayRoster");
        assertThat(getRoster(day(3))).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
    }

    @Test
    void GivenAStoredRoster_WhenAChangeSendsIfNoneMatch_Then412() {
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));
        desk().fillRoster(day(4));

        MvcTestResult result = putShift(day(4), DRIVER, HttpHeaders.IF_NONE_MATCH, "*", DAY_SHIFT);

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
    }

    @Test
    void GivenTwoDriversWithDefaults_WhenTheDateIsFilled_Then200WithBothFilledAndTheETag() {
        DepotId depot = desk().addDepotAt(DEPOT_AT);
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", depot));
        desk().registerDriverWithVehicle(OTHER_DRIVER, desk().addVehicleAt("Van 2", "2222222", depot));

        MvcTestResult result = mvc.post()
                .uri("/api/v1/fleet/rosters/{date}/fill", day(5))
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(this.<List<String>>readValue(result, "$.filled"))
                .containsExactly(DRIVER.value().toString(), OTHER_DRIVER.value().toString());
        assertThat(this.<List<?>>readValue(result, "$.skipped")).isEmpty();
        assertThat(read(getRoster(day(5)), "$.entries[1].vehicle.kind")).isEqualTo("ASSIGNED");
    }

    @Test
    void GivenADriverWhoseDefaultVanAnotherDriverHas_WhenTheDateIsFilled_ThenTheyAreSkippedWithTheCodeAndParams() {
        VehicleId van = desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT));
        desk().registerDriverWithVehicle(DRIVER, van);
        desk().registerDriverWithVehicle(OTHER_DRIVER, van);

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
        VehicleId van = desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT));
        desk().registerDriverWithVehicle(DRIVER, van);
        desk().fillRoster(day(7));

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
        assertThat(read(read, "$.entries[0].vehicle.kind")).isEqualTo("ASSIGNED");
        assertThat(read(read, "$.entries[0].vehicle.vehicleId"))
                .isEqualTo(van.value().toString());
    }

    @Test
    void GivenAShiftThatStartsInTheSkippedHour_WhenChanged_Then422NonexistentLocalTime() {
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));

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

    @Test
    void
            GivenAStoredRosterWithAnUnavailableDriverWithNoVehicleAndAnUnavailableVan_WhenRead_ThenTheWholeAnswerHasThem() {
        VehicleId van = desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT));
        desk().registerDriverWithVehicle(DRIVER, van);
        transactions.inTransaction(() -> {
            DayRoster roster = DayRoster.open(
                    DayRosterId.of(UUID.fromString("0190a5e2-0000-7000-c000-000000002109")), DeliveryDate.of(day(9)));
            roster.changeShift(
                    DRIVER,
                    ShiftHours.of(LocalTime.of(9, 30), LocalTime.of(17, 45)),
                    ActiveState.ACTIVE,
                    DaysAhead.today());
            roster.unassignVehicle(DRIVER, DaysAhead.today());
            roster.markDriverUnavailable(DRIVER, DaysAhead.today());
            roster.markVehicleUnavailable(van, ActiveState.ACTIVE, DaysAhead.today());
            rosters.add(roster);
        });

        MvcTestResult result = getRoster(day(9));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"date":"%s",
                 "entries":[{"accountId":"%s","shift":{"start":"09:30","end":"17:45"},
                             "vehicle":{"kind":"NO_VEHICLE"},"available":false,"status":"ACTIVE"}],
                 "unavailableVehicleIds":["%s"]}
                """.formatted(day(9), DRIVER.value(), van.value()));
    }

    @Test
    void GivenAFilledDate_WhenFilledAgain_ThenTheRosterStillReadsAtItsFirstVersion() {
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));
        fillRoster(day(10));

        MvcTestResult again = fillRoster(day(10));

        assertThat(again).hasStatus(HttpStatus.OK);
        assertThat(this.<List<?>>readValue(again, "$.filled")).isEmpty();
        assertThat(again).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(getRoster(day(10))).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "If-Match|W/\"0\"",
                "If-Match|*",
                "If-None-Match|\"0\"",
            })
    void GivenAPreconditionOutsideTheContract_WhenTheShiftIsChanged_Then400(String header, String value) {
        MvcTestResult result = putShift(day(11), DRIVER, header, value, DAY_SHIFT);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
    }

    @Test
    void GivenABodyWithNoVehicleId_WhenAVehicleIsGiven_Then400() {
        MvcTestResult result = mvc.put()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", day(11), DRIVER.value())
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
    }

    /**
     * Two fills of one date at once: the first holds the date's new roster uncommitted while the call
     * waits for it, then commits. The call breaks the date's unique key, is run again, and finds the
     * roster filled (ADR-121 decision 4).
     */
    @Test
    void GivenAnotherCallIsFillingTheDate_WhenFillDayRosterWaitsForIt_Then200WithNobodyFilledAgain() throws Exception {
        desk().registerDriverWithVehicle(DRIVER, desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT)));
        CompletableFuture<Void> filled = new CompletableFuture<>();
        CompletableFuture<Void> commit = new CompletableFuture<>();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> winner = threads.submit(() -> transactions.inTransaction(() -> {
                desk().fillRoster(day(12));
                filled.complete(null);
                commit.orTimeout(RACE_WAIT.toSeconds(), TimeUnit.SECONDS).join();
            }));
            filled.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS);
            Future<MvcTestResult> waiting = threads.submit(() -> fillRoster(day(12)));
            awaitOneSessionWaitingForAnotherTransaction();
            commit.complete(null);
            winner.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS);

            MvcTestResult result = waiting.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS);
            assertThat(result).hasStatus(HttpStatus.OK);
            assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
            assertThat(this.<List<?>>readValue(result, "$.filled")).isEmpty();
        } finally {
            commit.complete(null);
            threads.shutdown();
            assertThat(threads.awaitTermination(RACE_WAIT.toSeconds(), TimeUnit.SECONDS))
                    .isTrue();
        }
    }

    /**
     * The audit trail is read as someone looking for a date's changes reads it: from the date to its
     * roster, and from the roster to the records that name it (NFR-93). A stale change names it too.
     */
    @Test
    void GivenEveryChangeAndAStaleOne_WhenTheAuditTrailIsReadByTheDatesRoster_ThenEachRecordNamesIt() {
        VehicleId van = desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT));
        desk().registerDriverWithVehicle(DRIVER, van);

        assertThat(fillRoster(day(13))).hasStatus(HttpStatus.OK);
        assertThat(putShift(day(13), DRIVER, HttpHeaders.IF_MATCH, "\"0\"", DAY_SHIFT))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(unassignVehicle(day(13), "\"1\"")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(assignVehicle(day(13), "\"2\"", van)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(assignVehicle(day(13), "\"0\"", van)).hasStatus(HttpStatus.PRECONDITION_FAILED);

        assertThat(recordsNamingTheRosterOf(day(13)))
                .containsExactlyInAnyOrder(
                        "fillDayRoster SUCCEEDED",
                        "changeShift SUCCEEDED",
                        "unassignVehicle SUCCEEDED",
                        "assignVehicle SUCCEEDED",
                        "assignVehicle REFUSED STALE_VERSION");
    }

    /**
     * Today is the day in Israel (ADR-088): a minute before midnight there the date's roster still
     * changes, and at midnight, while UTC is still on the same day, no change is taken any more (BR-142).
     */
    @Test
    void GivenTodaysRoster_WhenMidnightPassesInIsrael_ThenEveryChangeAnswers422DateInPastAndTheRosterStillReads() {
        VehicleId van = desk().addVehicleAt("Van 1", "1111111", desk().addDepotAt(DEPOT_AT));
        desk().registerDriverWithVehicle(DRIVER, van);
        LocalDate today = clock.today();
        Instant midnight = today.plusDays(1).atStartOfDay(IsraelDateTime.ZONE).toInstant();
        clock.advanceBy(Duration.between(clock.now(), midnight.minusSeconds(60)));
        assertThat(fillRoster(today)).hasStatus(HttpStatus.OK);

        clock.advanceBy(Duration.ofSeconds(60));

        assertDateInPast(fillRoster(today), today);
        assertDateInPast(putShift(today, DRIVER, HttpHeaders.IF_MATCH, "\"0\"", DAY_SHIFT), today);
        assertDateInPast(unassignVehicle(today, "\"0\""), today);
        assertDateInPast(assignVehicle(today, "\"0\"", van), today);
        MvcTestResult read = getRoster(today);
        assertThat(read).hasStatus(HttpStatus.OK);
        assertThat(read).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(read(read, "$.entries[0].vehicle.kind")).isEqualTo("ASSIGNED");
    }

    /** The answer is a 422 {@code DATE_IN_PAST} naming the date, and its refusal is recorded. */
    private void assertDateInPast(MvcTestResult result, LocalDate date) {
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DATE_IN_PAST");
        assertThat(read(result, "$.params.date")).isEqualTo(date.toString());
        assertThat(owner.sql("SELECT outcome || ' ' || error_code FROM audit.audit_record WHERE trace_id = ?")
                        .param(read(result, "$.traceId"))
                        .query(String.class)
                        .list())
                .containsExactly("REFUSED DATE_IN_PAST");
    }

    /** The operation and outcome of each audit record that names a date's roster, in no order. */
    private List<String> recordsNamingTheRosterOf(LocalDate date) {
        return owner.sql("""
                        SELECT concat_ws(' ', r.operation, r.outcome, r.error_code)
                        FROM audit.audit_record r
                        JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        JOIN fleet.day_roster d ON d.id = n.record_id
                        WHERE n.kind = 'DAY_ROSTER' AND d.date = ?
                        """).param(date).query(String.class).list();
    }

    private MvcTestResult unassignVehicle(LocalDate date, String ifMatch) {
        return mvc.delete()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", date, DRIVER.value())
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    private MvcTestResult assignVehicle(LocalDate date, String ifMatch, VehicleId vehicle) {
        return mvc.put()
                .uri("/api/v1/fleet/rosters/{date}/drivers/{accountId}/vehicle", date, DRIVER.value())
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleId\":\"" + vehicle.value() + "\"}")
                .exchange();
    }

    private void awaitOneSessionWaitingForAnotherTransaction() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (sessionsWaitingForAnotherTransaction() != 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no call waited for the first fill within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** The owner's login can't see what the core's sessions wait for, so this asks as {@code app}. */
    private int sessionsWaitingForAnotherTransaction() {
        return app.sql("""
                        SELECT count(*) FROM pg_catalog.pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND wait_event = 'transactionid'
                          AND datname = current_database()
                        """).query(Integer.class).single();
    }

    private MvcTestResult fillRoster(LocalDate date) {
        return mvc.post()
                .uri("/api/v1/fleet/rosters/{date}/fill", date)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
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
