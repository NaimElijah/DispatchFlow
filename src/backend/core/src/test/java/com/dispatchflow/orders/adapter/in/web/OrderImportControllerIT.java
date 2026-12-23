package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The order import operations of the generated {@code OrdersImportsApi} (FR-10, FR-203, FR-204,
 * FR-312, FR-399, FR-413, FR-414, ADR-086, ADR-172), as the stand-in Dispatcher against PostgreSQL:
 * a file uploaded and previewed, read again, confirmed or discarded, with the statuses, headers and
 * audit records each answers with.
 *
 * <p>The database is shared and never cleaned, so test {@code n} names its own addresses, keyed by
 * {@link #ADDRESS_TAG} and {@code n}, and dates its rows on its own day, {@code dateOf(n)}, one of
 * this class's {@link DaysAhead}. The clock is the shared {@link SettableClock}, which one test moves
 * past a preview's hour.
 */
@IntegrationTest
class OrderImportControllerIT {

    private static final String IMPORTS = "/api/v1/order-imports";
    private static final long KEY_PREFIX = 0x0190a5e2_6f69_6d70L;
    private static final int FIRST_DAY_AHEAD = 130;
    private static final String ADDRESS_TAG = "ייבוא";
    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("d/M/yyyy");
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";
    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";
    private static final String APPS_ACCEPT =
            MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private Transactions transactions;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private SettableClock clock;

    @Test
    void GivenAFileWithOneBadRow_WhenUploaded_Then201AndThePreviewListsItsReason() {
        String file = file(goodRow(0, 1, dateOf(0)), badRow(0, 2, dateOf(0)));

        MvcTestResult uploaded = upload(file);

        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        String id = text(uploaded, "$.importId");
        assertThat(uploaded).headers().hasValue(HttpHeaders.LOCATION, IMPORTS + "/" + id);
        assertThat(uploaded).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(uploaded).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(uploaded, "$.kind")).isEqualTo("PREVIEWED");
        assertThat(read(uploaded, "$.encoding")).isEqualTo("UTF_8");
        assertThat(Instant.parse(text(uploaded, "$.expiresAt")))
                .isEqualTo(clock.now().plus(ImportBatch.PREVIEW_LIFETIME));
        assertThat((Integer) read(uploaded, "$.rejectedRows")).isEqualTo(1);
        assertThat(list(uploaded, "$.rows[*].row")).containsExactly(2, 3);
        assertThat(list(uploaded, "$.rows[0].errors")).isEmpty();
        assertThat(text(uploaded, "$.rows[0].fields.address")).isEqualTo(addressOf(0, 1));
        assertThat(text(uploaded, "$.rows[0].fields.phone")).isEqualTo("+972523456780");
        assertThat(text(uploaded, "$.rows[0].fields.window.start")).isEqualTo("08:00");
        assertThat((Integer) read(uploaded, "$.rows[0].fields.serviceTimeSeconds"))
                .isEqualTo(900);
        assertThat(list(uploaded, "$.rows[?(@.row == 3)].fields")).isEmpty();
        assertThat(text(uploaded, "$.rows[1].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(text(uploaded, "$.rows[1].errors[0].params.column")).isEqualTo("WEIGHT_KG");
        assertThat(recordedOutcomesNaming(UUID.fromString(id))).containsExactly("SUCCEEDED");
    }

    @Test
    void GivenAFileWithOneBadRow_WhenConfirmed_Then200TheGoodRowsAreImportedAndTheBadRowIsListed() {
        MvcTestResult uploaded =
                upload(file(goodRow(1, 1, dateOf(1)), badRow(1, 2, dateOf(1)), goodRow(1, 3, dateOf(1))));
        String id = text(uploaded, "$.importId");

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(list(confirmed, "$.orders")).hasSize(2);
        assertThat(list(confirmed, "$.newCustomers")).hasSize(2);
        assertThat(list(confirmed, "$.rejected[*].row")).containsExactly(3);
        assertThat(text(confirmed, "$.rejected[0].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(ordersOn(dateOf(1))).isEqualTo(2);
        assertThat(recordedOutcomesNaming(UUID.fromString(id))).containsExactlyInAnyOrder("SUCCEEDED", "SUCCEEDED");
        assertThat(geocodeRequestsFor(list(confirmed, "$.newCustomers"))).isEqualTo(2);
    }

    @Test
    void GivenAConfirmedImport_WhenRead_ThenItsRejectedRowIsListedWithoutItsContents() {
        String id = text(upload(file(goodRow(2, 1, dateOf(2)), badRow(2, 2, dateOf(2)))), "$.importId");
        assertThat(confirm(id, "\"0\"")).hasStatus(HttpStatus.OK);

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(shown).hasStatus(HttpStatus.OK);
        assertThat(shown).headers().doesNotContainHeader(HttpHeaders.ETAG);
        assertThat(read(shown, "$.kind")).isEqualTo("CONFIRMED");
        assertThat(list(shown, "$.rejected[*].row")).containsExactly(3);
        assertThat(text(shown, "$.rejected[0].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(body(shown)).doesNotContain(ADDRESS_TAG).doesNotContain("Buyer");
    }

    @Test
    void GivenAFileWhoseEveryRowIsBad_WhenConfirmed_Then422NothingToImportAndNoOrderExists() {
        String id = text(upload(file(badRow(3, 1, dateOf(3)), badRow(3, 2, dateOf(3)))), "$.importId");

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(confirmed, "$.code")).isEqualTo("NOTHING_TO_IMPORT");
        assertThat((Integer) read(confirmed, "$.params.rejectedRows")).isEqualTo(2);
        assertThat(list(confirmed, "$.errors[*].code")).containsExactly("ROW_REFUSED", "ROW_REFUSED");
        assertThat(list(confirmed, "$.errors[*].params.row")).containsExactly(2, 3);
        assertThat(text(confirmed, "$.errors[0].params.reason.code")).isEqualTo("FIELD_MISSING");
        assertThat(ordersOn(dateOf(3))).isZero();
        assertThat(recordedOutcomesNaming(UUID.fromString(id)))
                .containsExactlyInAnyOrder("SUCCEEDED", "REFUSED NOTHING_TO_IMPORT");
        assertThat(read(mvc.get().uri(IMPORTS + "/" + id).exchange(), "$.kind")).isEqualTo("PREVIEWED");
    }

    @Test
    void
            GivenADateFilledAfterThePreview_WhenConfirmed_Then200TheRowsThatNoLongerFitAreListedWithDateFullAndTheRestImport() {
        String first = text(upload(file(goodRow(4, 1, dateOf(4)), goodRow(4, 2, dateOf(5)))), "$.importId");
        String[] fillingRows = IntStream.rangeClosed(10, 209)
                .mapToObj(n -> goodRow(4, n, dateOf(4)))
                .toArray(String[]::new);
        String filling = text(upload(file(fillingRows)), "$.importId");
        MvcTestResult filled = confirm(filling, "\"0\"");
        assertThat(list(filled, "$.orders")).hasSize(200);

        MvcTestResult confirmed = confirm(first, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(list(confirmed, "$.orders")).hasSize(1);
        assertThat(list(confirmed, "$.rejected[*].row")).containsExactly(2);
        assertThat(text(confirmed, "$.rejected[0].errors[0].code")).isEqualTo("DATE_FULL");
        assertThat((Integer) read(confirmed, "$.rejected[0].errors[0].params.limit"))
                .isEqualTo(200);
        assertThat(ordersOn(dateOf(4))).isEqualTo(200);
        assertThat(ordersOn(dateOf(5))).isEqualTo(1);
    }

    @Test
    void GivenAPreviewMadeOverAnHourAgo_WhenConfirmed_ThenImportExpired() {
        String id = text(upload(file(goodRow(6, 1, dateOf(6)))), "$.importId");
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME);

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(confirmed, "$.code")).isEqualTo("IMPORT_EXPIRED");
        assertThat(ordersOn(dateOf(6))).isZero();
        assertThat(recordedOutcomesNaming(UUID.fromString(id)))
                .containsExactlyInAnyOrder("SUCCEEDED", "REFUSED IMPORT_EXPIRED");
    }

    @Test
    void GivenARowMatchingTwoCustomers_WhenThePreviewIsRead_ThenItListsEachMatchByNameAndAddress() {
        CustomerId first = aCustomerAt(7, 1, addressOf(7, 1));
        CustomerId second = aCustomerAt(7, 2, addressOf(7, 1));
        String id = text(upload(file(goodRow(7, 1, dateOf(7)))), "$.importId");

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(shown).hasStatus(HttpStatus.OK);
        assertThat(shown).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(text(shown, "$.rows[0].errors[0].code")).isEqualTo("AMBIGUOUS_ADDRESS");
        List<Map<String, String>> matches = list(shown, "$.rows[0].errors[0].matches");
        assertThat(matches)
                .extracting(match -> match.get("customerId"))
                .containsExactlyInAnyOrder(
                        first.value().toString(), second.value().toString());
        assertThat(matches).extracting(match -> match.get("address")).containsOnly(addressOf(7, 1));
        assertThat(matches).extracting(match -> match.get("name")).containsExactlyInAnyOrder("Buyer 71", "Buyer 72");
    }

    @Test
    void GivenAStaleIfMatch_WhenConfirmed_Then412() {
        String id = text(upload(file(goodRow(8, 1, dateOf(8)))), "$.importId");

        MvcTestResult confirmed = confirm(id, "\"7\"");

        assertThat(confirmed).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(confirmed, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(ordersOn(dateOf(8))).isZero();
    }

    @Test
    void GivenAPreview_WhenDiscarded_Then204AndItIsNoLongerFound() {
        String id = text(upload(file(goodRow(9, 1, dateOf(9)))), "$.importId");

        MvcTestResult discarded = mvc.post()
                .uri(IMPORTS + "/" + id + "/discard")
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();

        assertThat(discarded).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(discarded).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();
        assertThat(shown).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(shown, "$.params.kind")).isEqualTo("ImportBatch");
        assertThat(owner.sql("SELECT count(*) FROM orders.import_row WHERE import_batch_id = ?")
                        .param(UUID.fromString(id))
                        .query(Integer.class)
                        .single())
                .isZero();
        assertThat(confirm(id, "\"1\""))
                .satisfies(refused -> assertThat(read(refused, "$.code")).isEqualTo("IMPORT_DISCARDED"));
    }

    @Test
    void GivenAFileThatIsNotUtf8_WhenUploaded_Then422AndItsRefusalIsRecorded() {
        int recordedBefore = refusalsRecorded("IMPORT_FILE_NOT_UTF8");
        byte[] windows1255 = {(byte) 0xF9, (byte) 0xEC, (byte) 0xE5, (byte) 0xED};

        MvcTestResult uploaded = upload(windows1255);

        assertThat(uploaded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(uploaded, "$.code")).isEqualTo("IMPORT_FILE_NOT_UTF8");
        assertThat(refusalsRecorded("IMPORT_FILE_NOT_UTF8")).isEqualTo(recordedBefore + 1);
    }

    @Test
    void GivenAFileWithAMissingColumn_WhenUploaded_Then422NamingTheColumnByItsKey() {
        MvcTestResult uploaded = upload("customer_name,address\nBuyer,Somewhere\n".getBytes(StandardCharsets.UTF_8));

        assertThat(uploaded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(uploaded, "$.code")).isEqualTo("IMPORT_FILE_MISSING_COLUMN");
        assertThat(read(uploaded, "$.params.column")).isEqualTo("phone");
    }

    private MvcTestResult upload(String file) {
        return upload(file.getBytes(StandardCharsets.UTF_8));
    }

    private MvcTestResult upload(byte[] bytes) {
        return mvc.post()
                .uri(IMPORTS)
                .multipart()
                .file(new MockMultipartFile("file", "orders.csv", "text/csv", bytes))
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();
    }

    private MvcTestResult confirm(String id, String ifMatch) {
        return mvc.post()
                .uri(IMPORTS + "/" + id + "/confirm")
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();
    }

    private static String file(String... rows) {
        return HEADER + "\n" + String.join("\n", rows) + "\n";
    }

    /** A row with every field read, for a customer the import creates at its own address. */
    private static String goodRow(int test, int row, LocalDate date) {
        return "Buyer " + test + row + "," + addressOf(test, row) + ",052-345-6780," + date.format(FILE_DATE)
                + ",08:00,12:00,1.5,2,15,3,no,";
    }

    /** A row with no weight, which the parser refuses with {@code FIELD_MISSING}. */
    private static String badRow(int test, int row, LocalDate date) {
        return "Buyer " + test + row + "," + addressOf(test, row) + ",052-345-6780," + date.format(FILE_DATE)
                + ",08:00,12:00,,2,15,3,no,";
    }

    private static String addressOf(int test, int row) {
        return "רחוב " + ADDRESS_TAG + " " + test + " בית " + row + " באר שבע";
    }

    private CustomerId aCustomerAt(int test, int n, String address) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, test * 100L + n)),
                ContactName.of("Buyer " + test + n),
                PhoneNumber.ofStored("+97252%07d".formatted(7_000_000 + test * 100 + n)),
                Address.of(address),
                Optional.empty(),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));
        return customer.id();
    }

    private static LocalDate dateOf(int n) {
        return DaysAhead.of(FIRST_DAY_AHEAD + n);
    }

    private int ordersOn(LocalDate date) {
        return owner.sql("SELECT count(*) FROM orders.customer_order WHERE date = ?")
                .param(date)
                .query(Integer.class)
                .single();
    }

    private int geocodeRequestsFor(List<String> customerIds) {
        return owner.sql("SELECT count(*) FROM orders.geocode_request WHERE customer_id = ANY (?::uuid[])")
                .param(customerIds.stream().collect(Collectors.joining(",", "{", "}")))
                .query(Integer.class)
                .single();
    }

    /**
     * The outcome and error code of each audit record that names the import. The shared clock
     * stands still, so records of one test share their time and come in no order.
     */
    private List<String> recordedOutcomesNaming(UUID batch) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'IMPORT_BATCH' AND n.record_id = ?
                        """).param(batch).query(String.class).list();
    }

    private int refusalsRecorded(String code) {
        return owner.sql("SELECT count(*) FROM audit.audit_record WHERE outcome = 'REFUSED' AND error_code = ?")
                .param(code)
                .query(Integer.class)
                .single();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** One value of an answer's JSON body, its type the path's own. */
    private static Object read(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    /** One string of an answer's JSON body. */
    private static String text(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    /** One list of an answer's JSON body. */
    private static <T> List<T> list(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }
}
