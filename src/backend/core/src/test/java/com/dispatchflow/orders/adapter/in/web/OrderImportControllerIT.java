package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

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
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The order import operations of the generated {@code OrdersImportsApi} (FR-10, FR-203, FR-204,
 * FR-312, FR-399, FR-413, FR-414, ADR-086, ADR-172), as the stand-in Dispatcher against PostgreSQL:
 * a file uploaded and previewed, read again, confirmed or discarded, with each call's statuses and
 * headers, and the audit records it leaves.
 *
 * <p>This class never cleans the shared database, so a test keys its addresses by {@link
 * #ADDRESS_TAG} and its number {@code n}, and dates its rows on {@code dateOf(n)}, one of this
 * class's {@link DaysAhead}; the test that fills a date takes {@code dateOf(5)} too. Two tests that
 * only preview share number 0. The clock is the shared {@link SettableClock}, which a test moves
 * when it needs time to pass.
 */
@IntegrationTest
class OrderImportControllerIT {

    private static final String IMPORTS = "/api/v1/order-imports";
    private static final long KEY_PREFIX = 0x0190a5e2_6f69_6d70L;
    private static final int FIRST_DAY_AHEAD = 130;
    private static final String ADDRESS_TAG = "ייבוא";
    private static final String BAD_WEIGHT = "12 kilos";
    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");

    /** Over {@link Customer#RETENTION} before the clock's start, so a customer created then may be anonymized. */
    private static final Instant LONG_AGO = Instant.parse("2025-01-01T08:00:00Z");

    private static final JsonMapper JSON = JsonMapper.shared();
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
        String file = file(goodRow(0, 1, dateOf(0)), rowWithoutWeight(0, 2, dateOf(0)));

        MvcTestResult uploaded = upload(file);

        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        String id = readText(uploaded, "$.importId");
        assertThat(uploaded).headers().hasValue(HttpHeaders.LOCATION, IMPORTS + "/" + id);
        assertThat(uploaded).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(uploaded).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(uploaded, "$.kind")).isEqualTo("PREVIEWED");
        assertThat(read(uploaded, "$.encoding")).isEqualTo("UTF_8");
        assertThat(Instant.parse(readText(uploaded, "$.expiresAt")))
                .isEqualTo(clock.now().plus(ImportBatch.PREVIEW_LIFETIME));
        assertThat((Integer) read(uploaded, "$.rejectedRows")).isEqualTo(1);
        assertThat(readList(uploaded, "$.rows[*].row")).containsExactly(2, 3);
        assertThat(readList(uploaded, "$.rows[0].errors")).isEmpty();
        assertThat(readText(uploaded, "$.rows[0].fields.address")).isEqualTo(addressOf(0, 1));
        assertThat(readText(uploaded, "$.rows[0].fields.phone")).isEqualTo("+972523456780");
        assertThat(readText(uploaded, "$.rows[0].fields.window.start")).isEqualTo("08:00");
        assertThat((Integer) read(uploaded, "$.rows[0].fields.serviceTimeSeconds"))
                .isEqualTo(900);
        assertThat(readList(uploaded, "$.rows[?(@.row == 3)].fields")).isEmpty();
        assertThat(readText(uploaded, "$.rows[1].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(readText(uploaded, "$.rows[1].errors[0].params.column")).isEqualTo("WEIGHT_KG");
        assertThat(recordedOutcomesNaming(UUID.fromString(id))).containsExactly("SUCCEEDED");
    }

    /** The row ADR-228 starts from: the screen needs its customer and its two times (FR-420). */
    @Test
    void GivenARowWhoseWindowEndsBeforeItStarts_WhenUploadedAndReadAgain_ThenItGivesItsCellsTextsWithTheWrongOne() {
        String date = dateOf(0).format(FILE_DATE);
        String reversed = "Buyer 02," + addressOf(0, 2) + ",050-0012340," + date + ",10:00,09:00,1.5,2,15,3,no,";
        MvcTestResult uploaded = upload(file(goodRow(0, 1, dateOf(0)), reversed, reversed + "R2,shifted"));

        MvcTestResult readAgain =
                mvc.get().uri(IMPORTS + "/" + readText(uploaded, "$.importId")).exchange();

        for (MvcTestResult answer : List.of(uploaded, readAgain)) {
            List<Map<String, String>> texts = readList(answer, "$.rows[*].cellTexts");
            assertThat(texts).hasSize(3);
            assertThat(texts.get(1))
                    .containsOnly(
                            entry("CUSTOMER_NAME", "Buyer 02"),
                            entry("ADDRESS", addressOf(0, 2)),
                            entry("PHONE", "050-0012340"),
                            entry("DATE", date),
                            entry("WINDOW_START", "10:00"),
                            entry("WINDOW_END", "09:00"),
                            entry("WEIGHT_KG", "1.5"),
                            entry("VOLUME_L", "2"),
                            entry("SERVICE_MIN", "15"),
                            entry("PRIORITY", "3"),
                            entry("LEAVE_AT_DOOR", "no"));
            assertThat(texts.get(0)).as("a row read whole has its fields").isEmpty();
            assertThat(texts.get(2)).as("its cells may have shifted").isEmpty();
            assertThat(readList(answer, "$.rows[?(@.fields)].row")).containsExactly(2);
        }
    }

    @Test
    void GivenAFileWithOneBadRow_WhenConfirmed_Then200TheGoodRowsAreImportedAndTheBadRowIsListed() {
        MvcTestResult uploaded =
                upload(file(goodRow(1, 1, dateOf(1)), rowWithABadWeight(1, 2, dateOf(1)), goodRow(1, 3, dateOf(1))));
        String id = readText(uploaded, "$.importId");

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(readList(confirmed, "$.orders")).hasSize(2);
        assertThat(readList(confirmed, "$.newCustomers")).hasSize(2);
        assertThat(readList(confirmed, "$.rejected[*].row")).containsExactly(3);
        assertThat(readText(confirmed, "$.rejected[0].errors[0].code")).isEqualTo("FIELD_UNREADABLE");
        assertThat(body(confirmed))
                .doesNotContain(ADDRESS_TAG)
                .doesNotContain("Buyer")
                .doesNotContain(BAD_WEIGHT);
        assertThat(countOrdersOn(dateOf(1))).isEqualTo(2);
        assertThat(recordedOutcomesNaming(UUID.fromString(id))).containsExactlyInAnyOrder("SUCCEEDED", "SUCCEEDED");
        assertThat(countGeocodeRequestsFor(readList(confirmed, "$.newCustomers")))
                .isEqualTo(2);
    }

    @Test
    void GivenAConfirmedImport_WhenRead_ThenItsRejectedRowIsListedWithoutItsContents() {
        String id = readText(upload(file(goodRow(2, 1, dateOf(2)), rowWithoutWeight(2, 2, dateOf(2)))), "$.importId");
        clock.advanceBy(Duration.ofMinutes(10));
        assertThat(confirm(id, "\"0\"")).hasStatus(HttpStatus.OK);

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(shown).hasStatus(HttpStatus.OK);
        assertThat(shown).headers().doesNotContainHeader(HttpHeaders.ETAG);
        assertThat(read(shown, "$.kind")).isEqualTo("CONFIRMED");
        assertThat(Instant.parse(readText(shown, "$.confirmedAt"))).isEqualTo(clock.now());
        assertThat(readList(shown, "$.rejected[*].row")).containsExactly(3);
        assertThat(readText(shown, "$.rejected[0].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(body(shown)).doesNotContain(ADDRESS_TAG).doesNotContain("Buyer");
    }

    @Test
    void GivenAFileWhoseEveryRowIsBad_WhenConfirmed_Then422NothingToImportAndNoOrderExists() {
        String id = readText(
                upload(file(rowWithoutWeight(3, 1, dateOf(3)), rowWithoutWeight(3, 2, dateOf(3)))), "$.importId");

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(confirmed, "$.code")).isEqualTo("NOTHING_TO_IMPORT");
        assertThat((Integer) read(confirmed, "$.params.rejectedRows")).isEqualTo(2);
        assertThat(readList(confirmed, "$.errors[*].code")).containsExactly("ROW_REFUSED", "ROW_REFUSED");
        assertThat(readList(confirmed, "$.errors[*].params.row")).containsExactly(2, 3);
        assertThat(readText(confirmed, "$.errors[0].params.reason.code")).isEqualTo("FIELD_MISSING");
        assertThat(body(confirmed)).doesNotContain(ADDRESS_TAG).doesNotContain("Buyer");
        assertThat(countOrdersOn(dateOf(3))).isZero();
        assertThat(recordedOutcomesNaming(UUID.fromString(id)))
                .containsExactlyInAnyOrder("SUCCEEDED", "REFUSED NOTHING_TO_IMPORT");
        assertThat(read(mvc.get().uri(IMPORTS + "/" + id).exchange(), "$.kind")).isEqualTo("PREVIEWED");
    }

    @Test
    void
            GivenADateFilledAfterThePreview_WhenConfirmed_Then200TheRowsThatNoLongerFitAreListedWithDateFullAndTheRestImport() {
        String first = readText(upload(file(goodRow(4, 1, dateOf(4)), goodRow(4, 2, dateOf(5)))), "$.importId");
        String[] fillingRows = IntStream.rangeClosed(10, 209)
                .mapToObj(n -> goodRow(4, n, dateOf(4)))
                .toArray(String[]::new);
        String filling = readText(upload(file(fillingRows)), "$.importId");
        MvcTestResult filled = confirm(filling, "\"0\"");
        assertThat(readList(filled, "$.orders")).hasSize(200);

        MvcTestResult confirmed = confirm(first, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(readList(confirmed, "$.orders")).hasSize(1);
        assertThat(readList(confirmed, "$.rejected[*].row")).containsExactly(2);
        assertThat(readText(confirmed, "$.rejected[0].errors[0].code")).isEqualTo("DATE_FULL");
        assertThat((Integer) read(confirmed, "$.rejected[0].errors[0].params.limit"))
                .isEqualTo(200);
        assertThat(countOrdersOn(dateOf(4))).isEqualTo(200);
        assertThat(countOrdersOn(dateOf(5))).isEqualTo(1);
    }

    @Test
    void GivenAPreviewMadeOverAnHourAgo_WhenConfirmed_ThenImportExpired() {
        String id = readText(upload(file(goodRow(6, 1, dateOf(6)))), "$.importId");
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME);

        MvcTestResult confirmed = confirm(id, "\"0\"");

        assertThat(confirmed).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(confirmed, "$.code")).isEqualTo("IMPORT_EXPIRED");
        assertThat(countOrdersOn(dateOf(6))).isZero();
        assertThat(recordedOutcomesNaming(UUID.fromString(id)))
                .containsExactlyInAnyOrder("SUCCEEDED", "REFUSED IMPORT_EXPIRED");
    }

    @Test
    void GivenARowMatchingTwoCustomers_WhenThePreviewIsRead_ThenItListsEachMatchByNameAndAddress() {
        CustomerId first = saveCustomerAt(7, 1, addressOf(7, 1));
        CustomerId second = saveCustomerAt(7, 2, addressOf(7, 1));
        String id = readText(upload(file(goodRow(7, 1, dateOf(7)))), "$.importId");

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(shown).hasStatus(HttpStatus.OK);
        assertThat(shown).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(readText(shown, "$.rows[0].errors[0].code")).isEqualTo("AMBIGUOUS_ADDRESS");
        List<Map<String, String>> matches = readList(shown, "$.rows[0].errors[0].matches");
        assertThat(matches)
                .extracting(match -> match.get("customerId"))
                .containsExactlyInAnyOrder(
                        first.value().toString(), second.value().toString());
        assertThat(matches).extracting(match -> match.get("address")).containsOnly(addressOf(7, 1));
        assertThat(matches).extracting(match -> match.get("name")).containsExactlyInAnyOrder("Buyer 71", "Buyer 72");
    }

    @Test
    void GivenAStaleIfMatch_WhenConfirmed_Then412() {
        String id = readText(upload(file(goodRow(8, 1, dateOf(8)))), "$.importId");

        MvcTestResult confirmed = confirm(id, "\"7\"");

        assertThat(confirmed).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(confirmed, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(countOrdersOn(dateOf(8))).isZero();
    }

    @Test
    void GivenAPreview_WhenDiscarded_Then204AndItIsNoLongerFound() {
        String id = readText(upload(file(goodRow(9, 1, dateOf(9)))), "$.importId");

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
        int recordedBefore = countRecordedRefusals("IMPORT_FILE_NOT_UTF8");
        byte[] windows1255 = {(byte) 0xF9, (byte) 0xEC, (byte) 0xE5, (byte) 0xED};

        MvcTestResult uploaded = upload(windows1255);

        assertThat(uploaded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(uploaded, "$.code")).isEqualTo("IMPORT_FILE_NOT_UTF8");
        assertThat(countRecordedRefusals("IMPORT_FILE_NOT_UTF8")).isEqualTo(recordedBefore + 1);
    }

    @Test
    void GivenTwoFilesInOneUpload_WhenUploaded_Then400AtTheRepeatedPartAndItsRefusalIsRecorded() {
        int recordedBefore = countRecordedRefusals("INVALID_REQUEST");

        MvcTestResult uploaded = mvc.post()
                .uri(IMPORTS)
                .multipart()
                .file(csvPart("file", "first.csv"))
                .file(csvPart("file", "second.csv"))
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();

        assertInvalidAt(uploaded, "DUPLICATE_PROPERTY", "/file");
        assertThat(countRecordedRefusals("INVALID_REQUEST")).isEqualTo(recordedBefore + 1);
    }

    @Test
    void GivenAFileUnderAnotherNameBesideTheFile_WhenUploaded_Then400AtThatPart() {
        MvcTestResult uploaded = mvc.post()
                .uri(IMPORTS)
                .multipart()
                .file(csvPart("file", "orders.csv"))
                .file(csvPart("extra/rows", "more.csv"))
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();

        assertInvalidAt(uploaded, "UNKNOWN_PROPERTY", "/extra~1rows");
    }

    @Test
    void GivenATextFieldBesideTheFile_WhenUploaded_Then400AtThatField() {
        MvcTestResult uploaded = mvc.post()
                .uri(IMPORTS)
                .multipart()
                .file(csvPart("file", "orders.csv"))
                .part(new MockPart("note", "deliver early".getBytes(StandardCharsets.UTF_8)))
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();

        assertInvalidAt(uploaded, "UNKNOWN_PROPERTY", "/note");
    }

    @Test
    void GivenAFileWithAMissingColumn_WhenUploaded_Then422NamingTheColumnByItsKey() {
        MvcTestResult uploaded = upload("customer_name,address\nBuyer,Somewhere\n".getBytes(StandardCharsets.UTF_8));

        assertThat(uploaded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(uploaded, "$.code")).isEqualTo("IMPORT_FILE_MISSING_COLUMN");
        assertThat(read(uploaded, "$.params.column")).isEqualTo("PHONE");
    }

    @Test
    void GivenARowWithEveryColumnFilled_WhenUploaded_ThenThePreviewAnswersEachFieldInItsOwnPlace() {
        String header = Arrays.stream(ImportColumn.values())
                .map(ImportColumn::columnName)
                .collect(Collectors.joining(","));
        String row = String.join(
                ",",
                "Buyer Every",
                addressOf(10, 1),
                "052-345-6780",
                dateOf(10).format(FILE_DATE),
                "09:15",
                "11:45",
                "12.5",
                "40",
                "7",
                "4",
                "yes",
                "REF-EVERY-1",
                "Ring twice",
                "3",
                "12",
                "1234#",
                "Dana Levi",
                "052-345-6789");

        MvcTestResult uploaded = upload(header + "\n" + row + "\n");

        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        assertThat(readList(uploaded, "$.rows[0].errors")).isEmpty();
        assertThat((JsonNode) JSON.valueToTree(read(uploaded, "$.rows[0].fields")))
                .isEqualTo(JSON.readTree("""
                        {"address": "%s", "customerName": "Buyer Every", "phone": "+972523456780",
                         "date": "%s", "window": {"start": "09:15", "end": "11:45"},
                         "weight": 12.5, "volume": 40, "serviceTimeSeconds": 420, "priority": 4,
                         "leaveAtDoor": true, "reference": "REF-EVERY-1", "recipientName": "Dana Levi",
                         "recipientPhone": "+972523456789", "note": "Ring twice", "floor": "3",
                         "apartment": "12", "entranceCode": "1234#"}
                        """.formatted(addressOf(10, 1), dateOf(10))));
    }

    @Test
    void GivenTwoAmbiguousRows_WhenThePreviewIsRead_ThenEachListsOnlyItsOwnMatchesAndNotOneAnonymizedSince() {
        CustomerId first = saveCustomerAt(11, 1, addressOf(11, 1));
        CustomerId anonymizedSince = saveCustomerAt(11, 2, addressOf(11, 1), LONG_AGO);
        CustomerId third = saveCustomerAt(11, 3, addressOf(11, 3));
        CustomerId fourth = saveCustomerAt(11, 4, addressOf(11, 3));
        String id = readText(
                upload(file(
                        goodRow(11, 1, dateOf(11)), goodRow(11, 3, dateOf(11)), rowWithoutWeight(11, 5, dateOf(11)))),
                "$.importId");
        transactions.inTransaction(() -> {
            Customer customer = customers.find(anonymizedSince).orElseThrow();
            customer.anonymize(Optional.empty(), clock.now());
            customers.save(customer);
        });

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(readList(shown, "$.rows[0].errors[0].params.customers"))
                .containsExactlyInAnyOrder(
                        first.value().toString(), anonymizedSince.value().toString());
        assertThat(readList(shown, "$.rows[0].errors[0].matches[*].customerId"))
                .containsExactly(first.value().toString());
        assertThat(readList(shown, "$.rows[1].errors[0].matches[*].customerId"))
                .containsExactlyInAnyOrder(
                        third.value().toString(), fourth.value().toString());
        assertThat(readText(shown, "$.rows[2].errors[0].code")).isEqualTo("FIELD_MISSING");
        assertThat(readList(shown, "$.rows[2].errors[0].matches")).isEmpty();
    }

    @Test
    void GivenAPreviewMadeOverAnHourAgo_WhenRead_Then404() {
        String id = readText(upload(file(goodRow(12, 1, dateOf(12)))), "$.importId");
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME);

        MvcTestResult shown = mvc.get().uri(IMPORTS + "/" + id).exchange();

        assertThat(shown).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(shown, "$.params.kind")).isEqualTo("ImportBatch");
    }

    static Stream<Arguments> brokenFiles() {
        String overTheLimit = IntStream.rangeClosed(1, 1_001)
                .mapToObj(n -> goodRow(13, n, dateOf(13)))
                .collect(Collectors.joining("\n"));
        return Stream.of(
                Arguments.of(
                        "a quote left open",
                        file(goodRow(13, 1, dateOf(13)), "\"Buyer 13" + goodRow(13, 2, dateOf(13))),
                        "IMPORT_FILE_MALFORMED",
                        "row",
                        3),
                Arguments.of(
                        "a line break in a cell",
                        file(goodRow(13, 1, dateOf(13)), "\"Buyer\n13\"," + addressOf(13, 2) + ",052-345-6780"),
                        "IMPORT_FILE_MALFORMED",
                        "row",
                        3),
                Arguments.of(
                        "1,001 rows", HEADER + "\n" + overTheLimit + "\n", "IMPORT_FILE_TOO_MANY_ROWS", "limit", 1000));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenFiles")
    void GivenABrokenFile_WhenUploaded_Then422WithItsNumberAsANumber(
            String broken, String file, String code, String param, int value) {
        MvcTestResult uploaded = upload(file);

        assertThat(uploaded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(uploaded, "$.code")).isEqualTo(code);
        assertThat(read(uploaded, "$.params." + param)).isEqualTo(value);
    }

    /** MockMvc parses no multipart body, so no servlet cap applies and the reader's cap answers. */
    @Test
    void GivenAFileOverTheReadersCapThatNoServletCapStopped_WhenUploaded_Then413BodyTooLarge() {
        byte[] file = new byte[5 * 1024 * 1024 + 1];
        Arrays.fill(file, (byte) 'a');

        MvcTestResult uploaded = upload(file);

        assertThat(uploaded).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(read(uploaded, "$.code")).isEqualTo("BODY_TOO_LARGE");
    }

    @Test
    void GivenAStaleIfMatch_WhenDiscarded_Then412AndThePreviewStays() {
        String id = readText(upload(file(goodRow(14, 1, dateOf(14)))), "$.importId");

        MvcTestResult discarded = discard(id, "\"7\"");

        assertThat(discarded).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(discarded, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(mvc.get().uri(IMPORTS + "/" + id).exchange(), "$.kind")).isEqualTo("PREVIEWED");
    }

    @Test
    void GivenNoImportWithTheId_WhenDiscarded_Then404AndItsRefusalNamesIt() {
        UUID unknown = new UUID(KEY_PREFIX + 1, 15);

        MvcTestResult discarded = discard(unknown.toString(), "\"0\"");

        assertThat(discarded).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(discarded, "$.params.kind")).isEqualTo("ImportBatch");
        assertThat(recordedOutcomesNaming(unknown)).containsExactly("REFUSED NOT_FOUND");
    }

    @Test
    void GivenAConfirmedImport_WhenDiscardedWithItsCurrentTag_Then422ImportAlreadyConfirmed() {
        String id = readText(upload(file(goodRow(16, 1, dateOf(16)))), "$.importId");
        assertThat(confirm(id, "\"0\"")).hasStatus(HttpStatus.OK);

        MvcTestResult discarded = discard(id, "\"1\"");

        assertThat(discarded).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(discarded, "$.code")).isEqualTo("IMPORT_ALREADY_CONFIRMED");
    }

    @Test
    void GivenAConfirmedImport_WhenConfirmedAgainWithThePreviewsTag_Then412AndTheDateKeepsItsOrders() {
        String id = readText(upload(file(goodRow(17, 1, dateOf(17)), goodRow(17, 2, dateOf(17)))), "$.importId");
        assertThat(confirm(id, "\"0\"")).hasStatus(HttpStatus.OK);

        MvcTestResult again = confirm(id, "\"0\"");

        assertThat(again).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(countOrdersOn(dateOf(17))).isEqualTo(2);
    }

    private MvcTestResult discard(String id, String ifMatch) {
        return mvc.post()
                .uri(IMPORTS + "/" + id + "/discard")
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();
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

    /** A row with every field read, at the address of its test and row. */
    private static String goodRow(int test, int row, LocalDate date) {
        return "Buyer " + test + row + "," + addressOf(test, row) + ",052-345-6780," + date.format(FILE_DATE)
                + ",08:00,12:00,1.5,2,15,3,no,";
    }

    /** A row with no weight, which the parser refuses with {@code FIELD_MISSING}. */
    private static String rowWithoutWeight(int test, int row, LocalDate date) {
        return "Buyer " + test + row + "," + addressOf(test, row) + ",052-345-6780," + date.format(FILE_DATE)
                + ",08:00,12:00,,2,15,3,no,";
    }

    /** A row whose weight isn't a number, which the parser refuses with {@code FIELD_UNREADABLE}. */
    private static String rowWithABadWeight(int test, int row, LocalDate date) {
        return goodRow(test, row, date).replace(",1.5,", "," + BAD_WEIGHT + ",");
    }

    private static String addressOf(int test, int row) {
        return "רחוב " + ADDRESS_TAG + " " + test + " בית " + row + " באר שבע";
    }

    private CustomerId saveCustomerAt(int test, int n, String address) {
        return saveCustomerAt(test, n, address, CREATED);
    }

    private CustomerId saveCustomerAt(int test, int n, String address, Instant created) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, test * 100L + n)),
                ContactName.of("Buyer " + test + n),
                PhoneNumber.ofStored("+97252%07d".formatted(7_000_000 + test * 100 + n)),
                Address.of(address),
                Optional.empty(),
                DEFAULTS,
                created);
        transactions.inTransaction(() -> customers.add(customer));
        return customer.id();
    }

    private static LocalDate dateOf(int n) {
        return DaysAhead.of(FIRST_DAY_AHEAD + n);
    }

    private int countOrdersOn(LocalDate date) {
        return owner.sql("SELECT count(*) FROM orders.customer_order WHERE date = ?")
                .param(date)
                .query(Integer.class)
                .single();
    }

    private int countGeocodeRequestsFor(List<String> customerIds) {
        return owner.sql("SELECT count(*) FROM orders.geocode_request WHERE customer_id = ANY (?::uuid[])")
                .param(customerIds.stream().collect(Collectors.joining(",", "{", "}")))
                .query(Integer.class)
                .single();
    }

    /**
     * The outcome and error code of each audit record that names the import. The shared clock
     * stands still until a test moves it, so records may share their time and come in no order.
     */
    private List<String> recordedOutcomesNaming(UUID batch) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'IMPORT_BATCH' AND n.record_id = ?
                        """).param(batch).query(String.class).list();
    }

    /** A part holding a file; its rows don't matter, since the parts are checked before any is read. */
    private static MockMultipartFile csvPart(String part, String fileName) {
        return new MockMultipartFile(part, fileName, "text/csv", file().getBytes(StandardCharsets.UTF_8));
    }

    private static void assertInvalidAt(MvcTestResult answer, String itemCode, String pointer) {
        assertThat(answer).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(answer, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(answer, "$.errors[0].code")).isEqualTo(itemCode);
        assertThat(read(answer, "$.errors[0].pointer")).isEqualTo(pointer);
    }

    private int countRecordedRefusals(String code) {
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
    private static String readText(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    /** One list of an answer's JSON body. */
    private static <T> List<T> readList(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }
}
