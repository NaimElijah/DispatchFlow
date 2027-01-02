package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.PlanUses;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.VehicleId;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;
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
 * The driver operations of the generated {@code FleetDriversApi}, as the stand-in Dispatcher,
 * against PostgreSQL: the contract's validation, the statuses, headers and {@code params},
 * and what the calls store. The drivers it stores are seeded Driver accounts.
 *
 * <p>The lists answer every driver and the calls commit, so each test starts by deleting the driver
 * records.
 */
@IntegrationTest
class FleetDriverControllerIT {

    private static final AccountId FIRST = TestActors.driver().account();
    private static final AccountId SECOND = TestActors.of("driver-2").account();
    private static final AccountId DISPATCHER = TestActors.dispatcher().account();
    private static final UUID UNKNOWN = new UUID(0x0190a5e2_6477_6562L, 99);
    private static final UUID VEHICLE = new UUID(0x0190a5e2_6477_6562L, 1);
    private static final UUID OTHER_VEHICLE = new UUID(0x0190a5e2_6477_6562L, 2);

    /** How long a test waits for another thread's step before it fails. */
    private static final Duration RACE_WAIT = Duration.ofSeconds(20);

    private static final JsonMapper JSON = JsonMapper.shared();

    /** The {@code Accept} the apps' shared client sends by default (ADR-160 decision 4). */
    private static final MediaType[] APPS_ACCEPT = {MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON};

    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    /** The core's own pool, connected as {@code app}, which sees the state of {@code app}'s sessions. */
    @Autowired
    private JdbcClient app;

    @Autowired
    private Transactions transactions;

    @Autowired
    private DriverRepository drivers;

    @BeforeEach
    void startWithNoDrivers() {
        owner.sql("DELETE FROM fleet.driver_weekly_shift").update();
        owner.sql("DELETE FROM fleet.driver").update();
    }

    @Test
    void GivenADriverAccount_WhenRegisterDriver_Then201WithItsPathAndETagAndTheDriverIsListed() {
        long registrationsBefore = successesNamingFirst("registerDriver");

        MvcTestResult result = register(FIRST, Map.of());

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(successesNamingFirst("registerDriver")).isEqualTo(registrationsBefore + 1);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(result).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/fleet/drivers/" + FIRST.value());
        assertThat(this.<String>read(result, "$.accountId"))
                .isEqualTo(FIRST.value().toString());
        assertThat(listDrivers())
                .containsExactly(Map.of(
                        "accountId",
                        FIRST.value().toString(),
                        "name",
                        "Dana Levi",
                        "phone",
                        "+972523456789",
                        "defaultShift",
                        Map.of("start", "08:00", "end", "16:30"),
                        "defaultVehicleId",
                        VEHICLE.toString(),
                        "active",
                        true,
                        "etag",
                        "\"0\""));
    }

    @Test
    void GivenDriverAccounts_WhenOneIsRegistered_ThenItLeavesTheUnlinkedListAndTheOthersKeepAddressOrder() {
        MvcTestResult before = get("/api/v1/fleet/unlinked-driver-accounts");

        assertThat(before).hasStatusOk();
        assertThat(before).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(before).headers().doesNotContainHeader(HttpHeaders.ETAG);
        List<Map<String, Object>> free = read(before, "$.accounts");
        assertThat(free)
                .contains(
                        Map.of("accountId", FIRST.value().toString(), "address", "driver-1@dispatchflow.test"),
                        Map.of("accountId", SECOND.value().toString(), "address", "driver-2@dispatchflow.test"));

        assertThat(free).extracting(account -> (String) account.get("address")).isSorted();

        assertThat(register(FIRST, Map.of())).hasStatus(HttpStatus.CREATED);

        List<Map<String, Object>> left = read(get("/api/v1/fleet/unlinked-driver-accounts"), "$.accounts");
        assertThat(left)
                .containsExactlyElementsOf(free.stream()
                        .filter(account -> !FIRST.value().toString().equals(account.get("accountId")))
                        .toList());
    }

    @Test
    void GivenARegisteredDriver_WhenRegisterDriverIsCalledAgain_ThenDriverAlreadyRegistered() {
        register(FIRST, Map.of());

        MvcTestResult again = register(FIRST, Map.of("name", "Someone Else"));

        assertRefused(
                again,
                "DRIVER_ALREADY_REGISTERED",
                Map.of("driver", FIRST.value().toString()));
        assertThat(storedNames()).containsExactly("Dana Levi");
    }

    /**
     * Two registrations of one account at once: the first holds its row uncommitted while the call
     * waits for it, then commits. The call breaks the row's key, is run again, and finds the record.
     */
    @Test
    void GivenAnotherCallIsRegisteringTheAccount_WhenRegisterDriverWaitsForIt_ThenDriverAlreadyRegistered()
            throws Exception {
        CompletableFuture<Void> added = new CompletableFuture<>();
        CompletableFuture<Void> commit = new CompletableFuture<>();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> winner = threads.submit(() -> transactions.inTransaction(() -> {
                drivers.add(Driver.register(
                        FIRST,
                        DriverBuilder.DANA_CONTACT,
                        ShiftHours.of(LocalTime.of(8, 0), LocalTime.of(16, 0)),
                        VehicleId.of(VEHICLE),
                        ActiveState.ACTIVE,
                        Optional.empty()));
                added.complete(null);
                commit.orTimeout(RACE_WAIT.toSeconds(), TimeUnit.SECONDS).join();
            }));
            added.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS);
            Future<MvcTestResult> waiting = threads.submit(() -> register(FIRST, Map.of("name", "Someone Else")));
            awaitOneSessionWaitingForAnotherTransaction();
            commit.complete(null);
            winner.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS);

            assertRefused(
                    waiting.get(RACE_WAIT.toSeconds(), TimeUnit.SECONDS),
                    "DRIVER_ALREADY_REGISTERED",
                    Map.of("driver", FIRST.value().toString()));
            assertThat(storedNames()).containsExactly("Dana Levi");
        } finally {
            commit.complete(null);
            threads.shutdown();
            assertThat(threads.awaitTermination(RACE_WAIT.toSeconds(), TimeUnit.SECONDS))
                    .isTrue();
        }
    }

    @Test
    void GivenAnAccountWithoutTheDriverRole_WhenRegisterDriver_ThenNotAnActiveDriver() {
        MvcTestResult result = register(DISPATCHER, Map.of());

        assertRefused(
                result,
                "NOT_AN_ACTIVE_DRIVER",
                Map.of("driver", DISPATCHER.value().toString()));
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenAnUnknownAccount_WhenRegisterDriver_Then404NamesTheAccount() {
        MvcTestResult result = register(AccountId.of(UNKNOWN), Map.of());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(this.<String>read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(this.<Map<String, Object>>read(result, "$.params"))
                .isEqualTo(Map.of("kind", "UserAccount", "id", UNKNOWN.toString()));
        assertThat(recordedOutcomes(result)).containsExactly("REFUSED NOT_FOUND");
    }

    @Test
    void GivenAnInvalidPhone_WhenRegisterDriver_ThenInvalidPhoneNumber() {
        MvcTestResult result = register(FIRST, Map.of("phone", "12"));

        assertRefused(result, "INVALID_PHONE_NUMBER", Map.of("field", "phone"));
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"start", "end"})
    void GivenATimeThatIsNoHourAndMinute_WhenRegisterDriver_Then400NamesIt(String time) {
        Map<String, Object> shift = new HashMap<>(Map.of("start", "08:00", "end", "16:00"));
        shift.put(time, "24:00");

        MvcTestResult result = register(FIRST, Map.of("defaultShift", shift));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo("WRONG_FORMAT");
        assertThat(this.<String>read(result, "$.errors[0].pointer")).isEqualTo("/defaultShift/" + time);
        assertThat(storedNames()).isEmpty();
    }

    @Test
    void GivenTheCurrentVersion_WhenChangeDriverDetails_Then204WithTheNextETagAndEveryDetailIsReadBack() {
        register(FIRST, Map.of());
        long changesBefore = successesNamingFirst("changeDriverDetails");

        MvcTestResult result = change(
                FIRST.value(),
                "\"0\"",
                Map.of(
                        "name",
                        "Dana Cohen",
                        "phone",
                        "+972 52-345-6780",
                        "defaultShift",
                        Map.of("start", "06:15", "end", "14:00"),
                        "defaultVehicleId",
                        OTHER_VEHICLE));

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(successesNamingFirst("changeDriverDetails")).isEqualTo(changesBefore + 1);
        assertThat(listDrivers())
                .containsExactly(Map.of(
                        "accountId",
                        FIRST.value().toString(),
                        "name",
                        "Dana Cohen",
                        "phone",
                        "+972523456780",
                        "defaultShift",
                        Map.of("start", "06:15", "end", "14:00"),
                        "defaultVehicleId",
                        OTHER_VEHICLE.toString(),
                        "active",
                        true,
                        "etag",
                        "\"1\""));
    }

    @Test
    void GivenAStaleIfMatch_WhenChangeDriverDetails_Then412AndTheDriverIsKept() {
        register(FIRST, Map.of());
        change(FIRST.value(), "\"0\"", Map.of("name", "First Change"));

        MvcTestResult result = change(FIRST.value(), "\"0\"", Map.of("name", "Second Change"));

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(this.<String>read(result, "$.code")).isEqualTo("STALE_VERSION");
        // The lost update the version guards against (BR-76).
        assertThat(storedNames()).containsExactly("First Change");
        assertThat(recordedOutcomes(result)).containsExactly("REFUSED STALE_VERSION");
    }

    @Test
    void GivenNoIfMatch_WhenChangeDriverDetails_Then400MissingIfMatch() {
        MvcTestResult result = mvc.put()
                .uri("/api/v1/fleet/drivers/{accountId}", FIRST.value())
                .accept(APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(detailsWith(Map.of())))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(this.<String>read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenAnAccountWithNoDriverRecord_WhenChangeDriverDetails_Then404NamesTheDriver() {
        MvcTestResult result = change(SECOND.value(), "\"0\"", Map.of());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(this.<Map<String, Object>>read(result, "$.params"))
                .isEqualTo(Map.of("kind", "Driver", "id", SECOND.value().toString()));
    }

    @Test
    void GivenARetiredAndAnAnonymizedDriver_WhenListed_ThenBothAreInactiveAndTheAnonymizedOneHasNoContact() {
        register(FIRST, Map.of());
        register(SECOND, Map.of());
        Instant at = Instant.parse("2030-06-11T07:00:00Z");
        changeStoredDriver(FIRST, driver -> driver.retire(PlanUses.none(), LocalDate.of(2030, 6, 11), at));
        changeStoredDriver(SECOND, driver -> driver.anonymizeWithAccount(at));

        List<Map<String, Object>> drivers = listDrivers();

        assertThat(drivers).extracting(driver -> driver.get("active")).containsExactly(false, false);
        assertThat(drivers.getFirst()).containsEntry("name", "Dana Levi");
        assertThat(drivers.getLast()).doesNotContainKeys("name", "phone");
    }

    @Test
    void GivenARetiredDriver_WhenChangeDriverDetails_ThenNotAnActiveDriver() {
        register(FIRST, Map.of());
        changeStoredDriver(
                FIRST,
                driver -> driver.retire(
                        PlanUses.none(), LocalDate.of(2030, 6, 11), Instant.parse("2030-06-11T07:00:00Z")));

        MvcTestResult result = change(FIRST.value(), "\"1\"", Map.of("name", "Dana Cohen"));

        assertRefused(
                result, "NOT_AN_ACTIVE_DRIVER", Map.of("driver", FIRST.value().toString()));
        assertThat(storedNames()).containsExactly("Dana Levi");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedValues")
    void GivenARefusedValue_WhenRegisterDriver_Then422WithItsParams(
            String code, Map<String, Object> replaced, Map<String, Object> params) {
        MvcTestResult result = register(FIRST, replaced);

        assertRefused(result, code, params);
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedValues")
    void GivenARefusedValue_WhenChangeDriverDetails_Then422WithItsParams(
            String code, Map<String, Object> replaced, Map<String, Object> params) {
        register(FIRST, Map.of());

        MvcTestResult result = change(FIRST.value(), "\"0\"", replaced);

        assertRefused(result, code, params);
        assertThat(storedNames()).containsExactly("Dana Levi");
    }

    static Stream<Arguments> refusedValues() {
        return Stream.of(
                Arguments.of("BLANK_DRIVER_NAME", Map.of("name", "   "), Map.of("field", "name")),
                Arguments.of(
                        "TEXT_HAS_FORBIDDEN_CHARACTERS",
                        Map.of("name", "Dana\u202ELevi"),
                        Map.of("field", "name", "kind", "NAME")),
                Arguments.of(
                        "TEXT_TOO_LONG",
                        Map.of("name", "D".repeat(101)),
                        Map.of("field", "name", "kind", "NAME", "maxLength", 100)),
                Arguments.of("INVALID_PHONE_NUMBER", Map.of("phone", ""), Map.of("field", "phone")),
                Arguments.of(
                        "INVALID_SHIFT",
                        Map.of("defaultShift", Map.of("start", "16:00", "end", "08:00")),
                        Map.of("start", "16:00:00", "end", "08:00:00")));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"accountId", "name", "phone", "defaultShift", "defaultVehicleId"})
    void GivenAMissingDetail_WhenRegisterDriver_Then400Required(String detail) {
        Map<String, Object> body = detailsWith(Map.of("accountId", FIRST.value()));
        body.remove(detail);

        MvcTestResult result = post(body);

        assertInvalid(result, "REQUIRED", "/" + detail);
        assertThat(storedNames()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"name", "phone", "defaultShift", "defaultVehicleId"})
    void GivenAMissingDetail_WhenChangeDriverDetails_Then400Required(String detail) {
        register(FIRST, Map.of());
        Map<String, Object> body = detailsWith(Map.of("name", "Renamed"));
        body.remove(detail);

        MvcTestResult result = put(FIRST.value(), "\"0\"", body);

        assertInvalid(result, "REQUIRED", "/" + detail);
        assertThat(storedNames()).containsExactly("Dana Levi");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"start", "end"})
    void GivenAShiftWithATimeMissing_WhenEitherOperationIsCalled_Then400Required(String time) {
        Map<String, Object> shift = new HashMap<>(Map.of("start", "08:00", "end", "16:00"));
        shift.remove(time);
        Map<String, Object> incomplete = Map.of("defaultShift", shift);

        assertInvalid(register(FIRST, incomplete), "REQUIRED", "/defaultShift/" + time);
        assertThat(register(FIRST, Map.of())).hasStatus(HttpStatus.CREATED);
        assertInvalid(change(FIRST.value(), "\"0\"", incomplete), "REQUIRED", "/defaultShift/" + time);
    }

    /** The order the contract states: a refused value answers before a missing record or old version. */
    @Test
    void GivenARefusedPhoneAndAnUnknownOrStaleRecord_WhenEitherOperationIsCalled_ThenThePhoneAnswers() {
        Map<String, Object> badPhone = Map.of("phone", "12");

        assertRefused(register(AccountId.of(UNKNOWN), badPhone), "INVALID_PHONE_NUMBER", Map.of("field", "phone"));
        assertRefused(change(UNKNOWN, "\"0\"", badPhone), "INVALID_PHONE_NUMBER", Map.of("field", "phone"));
        assertThat(register(FIRST, Map.of())).hasStatus(HttpStatus.CREATED);
        assertRefused(change(FIRST.value(), "\"7\"", badPhone), "INVALID_PHONE_NUMBER", Map.of("field", "phone"));
    }

    /** Waits a bounded time, polling, until one session waits for another's uncommitted row. */
    private void awaitOneSessionWaitingForAnotherTransaction() {
        long deadline = System.nanoTime() + RACE_WAIT.toNanos();
        while (sessionsWaitingForAnotherTransaction() != 1) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no call waited for the first registration within " + RACE_WAIT);
            }
            Thread.onSpinWait();
        }
    }

    /** Each statement of the core's pool runs in a transaction of its own, so it reads the state afresh. */
    private int sessionsWaitingForAnotherTransaction() {
        return app.sql("""
                        SELECT count(*) FROM pg_catalog.pg_stat_activity
                        WHERE wait_event_type = 'Lock' AND wait_event = 'transactionid'
                          AND datname = current_database()
                        """).query(Integer.class).single();
    }

    /** Changes a stored driver through the domain, for a state no operation reaches yet. */
    private void changeStoredDriver(AccountId account, Consumer<Driver> change) {
        transactions.inTransaction(() -> {
            Driver driver = drivers.find(account).orElseThrow();
            change.accept(driver);
            drivers.save(driver);
        });
    }

    /** A driver's details as a request sends them, with some of its properties replaced. */
    private static Map<String, Object> detailsWith(Map<String, Object> replaced) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "name",
                "Dana Levi",
                "phone",
                "052-345-6789",
                "defaultShift",
                Map.of("start", "08:00", "end", "16:30"),
                "defaultVehicleId",
                VEHICLE));
        body.putAll(replaced);
        return body;
    }

    private MvcTestResult register(AccountId account, Map<String, Object> replaced) {
        Map<String, Object> body = detailsWith(replaced);
        body.put("accountId", account.value());
        return post(body);
    }

    private MvcTestResult post(Map<String, Object> body) {
        return mvc.post()
                .uri("/api/v1/fleet/drivers")
                .accept(APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))
                .exchange();
    }

    private MvcTestResult change(UUID account, String ifMatch, Map<String, Object> replaced) {
        return put(account, ifMatch, detailsWith(replaced));
    }

    private MvcTestResult put(UUID account, String ifMatch, Map<String, Object> body) {
        return mvc.put()
                .uri("/api/v1/fleet/drivers/{accountId}", account)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))
                .exchange();
    }

    private MvcTestResult get(String path) {
        return mvc.get().uri(path).accept(APPS_ACCEPT).exchange();
    }

    private List<Map<String, Object>> listDrivers() {
        MvcTestResult result = get("/api/v1/fleet/drivers");
        assertThat(result).hasStatusOk();
        return read(result, "$.drivers");
    }

    /** The answer is a 422 with exactly this code and {@code params}, and its refusal is recorded. */
    private void assertRefused(MvcTestResult result, String code, Map<String, Object> params) {
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(this.<String>read(result, "$.code")).isEqualTo(code);
        assertThat(this.<Map<String, Object>>read(result, "$.params")).isEqualTo(params);
        assertThat(recordedOutcomes(result)).containsExactly("REFUSED " + code);
    }

    /** The answer is a 400 whose one error is at this pointer into the body. */
    private void assertInvalid(MvcTestResult result, String code, String pointer) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(this.<List<Object>>read(result, "$.errors")).hasSize(1);
        assertThat(this.<String>read(result, "$.errors[0].code")).isEqualTo(code);
        assertThat(this.<String>read(result, "$.errors[0].pointer")).isEqualTo(pointer);
    }

    /** The outcome and error code of each audit record of a refused call, found by its trace ID. */
    private List<String> recordedOutcomes(MvcTestResult result) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(this.<String>read(result, "$.traceId"))
                .query(String.class)
                .list();
    }

    /**
     * How many successes of an operation name the first account. The audit trail is never cleared and
     * other tests name the account too, so a test compares the count before its call and after.
     */
    private long successesNamingFirst(String operation) {
        return owner.sql("""
                        SELECT count(*)
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'ACCOUNT' AND n.record_id = ? AND r.operation = ? AND r.outcome = 'SUCCEEDED'
                        """).params(FIRST.value(), operation).query(Long.class).single();
    }

    /** The names of the stored drivers, in the order they were registered. */
    private List<String> storedNames() {
        return owner.sql("SELECT name FROM fleet.driver ORDER BY registration_order")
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
