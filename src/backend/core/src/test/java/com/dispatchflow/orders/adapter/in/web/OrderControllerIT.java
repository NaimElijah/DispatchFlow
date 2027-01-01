package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.orders.domain.StopState;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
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
 * The order operations of the generated {@code OrdersOrdersApi}, placing an order (FR-09),
 * listing a date's orders (FR-76, #211) and finding a page of every order (FR-421, #533), as the
 * stand-in Dispatcher against PostgreSQL: the
 * contract's validation, the statuses and headers, what the call stores or reads, and the audit
 * record of each placing's outcome.
 *
 * <p>The database is shared and never cleaned, so test {@code n} keys its own customer under
 * {@link #KEY_PREFIX} and places its orders on its own delivery date, {@code dateOf(n)}, one of
 * this class's {@link DaysAhead}. One test alone uses the latest date the core takes, a year ahead.
 */
@IntegrationTest
class OrderControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6f72_6372L;

    /** The day ahead of test 0's; {@link DaysAhead} keeps this class's days apart from others'. */
    private static final int FIRST_DAY_AHEAD = 10;

    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));
    private static final String NO_CUSTOMER = "0190a5e2-6f72-6372-8000-00000000dead";

    /** A word no answer holds of itself, so finding it in one shows that a refused text came back. */
    private static final String REFUSED_WORD = "QXREFUSED";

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
    private CustomerRepository customers;

    @Autowired
    private OrderRepository orders;

    @Test
    void GivenAFullForm_WhenPlacingAnOrder_Then201WithLocationAndETagAndTheStoredOrder() {
        CustomerId customer = saveCustomer(1, false);
        String body = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(1) + "\","
                + "\"window\":{\"start\":\"10:00\",\"end\":\"12:30\"},\"weight\":3.25,\"volume\":7,"
                + "\"serviceTimeMinutes\":4,\"priority\":1,\"reference\":\"SHOP-1001\","
                + "\"note\":\"לא לצלצל\",\"recipientName\":\"דנה לוי\",\"recipientPhone\":\"052-345-6789\","
                + "\"floor\":\"3\",\"apartment\":\"12\",\"entranceCode\":\"1234#\"}";

        MvcTestResult placed = postOrder(body);

        assertThat(placed).hasStatus(HttpStatus.CREATED);
        assertThat(placed).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        String id = read(placed, "$.orderId");
        assertThat(placed).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/orders/" + id);
        assertThat(placed).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(placed).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        OrderId order = OrderId.of(UUID.fromString(id));
        assertThat(recordedOutcomesNaming("ORDER", order.value())).containsExactly("SUCCEEDED");
        transactions.inTransaction(() -> {
            Order stored = orders.find(order).orElseThrow();
            assertThat(stored.customer()).isEqualTo(customer);
            assertThat(stored.date()).isEqualTo(DeliveryDate.of(dateOf(1)));
            assertThat(stored.window())
                    .isEqualTo(TimeWindow.on(DeliveryDate.of(dateOf(1)), LocalTime.of(10, 0), LocalTime.of(12, 30)));
            assertThat(stored.weight()).isEqualTo(Weight.kilograms(new BigDecimal("3.25")));
            assertThat(stored.volume()).isEqualTo(Volume.litres(new BigDecimal("7")));
            // Four minutes are 240 seconds, the order's own, not the customer's 300.
            assertThat(stored.serviceTime()).isEqualTo(ServiceTime.ofSeconds(240));
            assertThat(stored.priority()).isEqualTo(Priority.of(1));
            assertThat(stored.leaveAtDoor()).isFalse();
            assertThat(stored.reference()).isEqualTo(ExternalReference.of("SHOP-1001"));
            assertThat(stored.note()).isEqualTo(DriverNote.of("לא לצלצל"));
            // The typed "052-345-6789" is stored in E.164.
            assertThat(stored.recipient())
                    .isEqualTo(new Recipient(
                            Optional.of(ContactName.of("דנה לוי")),
                            Optional.of(PhoneNumber.ofStored("+972523456789"))));
            assertThat(stored.access()).isEqualTo(AccessDetails.of("3", "12", "1234#"));
            assertThat(stored.placedAt()).isEqualTo(stored.lastChangedAt());
        });
    }

    @Test
    void GivenABareForm_WhenPlacingAnOrder_ThenItTakesTheCustomersDefaultsAndPriority3() {
        CustomerId customer = saveCustomer(2, false);

        MvcTestResult placed = postOrder(bareBody(customer.value().toString(), dateOf(2)));

        assertThat(placed).hasStatus(HttpStatus.CREATED);
        OrderId order = OrderId.of(UUID.fromString(read(placed, "$.orderId")));
        transactions.inTransaction(() -> {
            Order stored = orders.find(order).orElseThrow();
            assertThat(stored.window()).isEqualTo(DEFAULTS.window().on(DeliveryDate.of(dateOf(2))));
            assertThat(stored.serviceTime()).isEqualTo(ServiceTime.ofSeconds(300));
            assertThat(stored.priority()).isEqualTo(Priority.byDefault());
        });
    }

    @Test
    void GivenNoSuchCustomer_WhenPlacingAnOrder_Then404NotFoundAndItsRefusalIsRecorded() {
        MvcTestResult result = postOrder(bareBody(NO_CUSTOMER, dateOf(3)));

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(read(result, "$.params.kind")).isEqualTo("Customer");
        assertThat(read(result, "$.params.id")).isEqualTo(NO_CUSTOMER);
        assertThat(recordedOutcomesNaming("CUSTOMER", UUID.fromString(NO_CUSTOMER)))
                .containsExactly("REFUSED NOT_FOUND");
    }

    @Test
    void GivenARetiredCustomer_WhenPlacingAnOrder_Then422CustomerRetiredAndItsRefusalIsRecorded() {
        CustomerId customer = saveCustomer(4, true);

        MvcTestResult result = postOrder(bareBody(customer.value().toString(), dateOf(4)));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("CUSTOMER_RETIRED");
        assertThat(read(result, "$.params.customer")).isEqualTo(customer.value().toString());
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value())).containsExactly("REFUSED CUSTOMER_RETIRED");
    }

    @Test
    void GivenAPastDate_WhenPlacingAnOrder_Then422DateInPast() {
        CustomerId customer = saveCustomer(5, false);
        LocalDate past = LocalDate.of(2020, 1, 1);

        MvcTestResult result = postOrder(bareBody(customer.value().toString(), past));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DATE_IN_PAST");
        assertThat(read(result, "$.params.date")).isEqualTo(past.toString());
    }

    /** A year is counted from the core's own today, the shared clock's day. */
    @Test
    void GivenADateOneYearAhead_WhenPlacingAnOrder_Then201() {
        CustomerId customer = saveCustomer(47, false);
        LocalDate aYearAhead = DaysAhead.today().plusYears(1);

        MvcTestResult placed = postOrder(bareBody(customer.value().toString(), aYearAhead));

        assertThat(placed).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void GivenAMistypedYear_WhenPlacingAnOrder_Then422DateTooFarAheadWithTheLatestDate() {
        CustomerId customer = saveCustomer(48, false);

        MvcTestResult result = postOrder(bareBody(customer.value().toString(), LocalDate.of(9999, 12, 31)));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DATE_TOO_FAR_AHEAD");
        assertThat(paramsOf(result)).containsOnlyKeys("date", "latest").containsEntry("date", "9999-12-31");
        assertThat(LocalDate.parse(read(result, "$.params.latest")))
                .isEqualTo(DaysAhead.today().plusYears(1));
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value())).containsExactly("REFUSED DATE_TOO_FAR_AHEAD");
    }

    @Test
    void GivenAReferenceUsedOnTheDate_WhenPlacingAnotherWithIt_Then422DuplicateOrderReference() {
        CustomerId customer = saveCustomer(6, false);
        String withReference = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(6)
                + "\",\"weight\":1,\"volume\":1,\"reference\":\"SHOP-6\"}";
        assertThat(postOrder(withReference)).hasStatus(HttpStatus.CREATED);

        MvcTestResult result = postOrder(withReference);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DUPLICATE_ORDER_REFERENCE");
        assertThat(read(result, "$.params.date")).isEqualTo(dateOf(6).toString());
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value()))
                .containsExactly("REFUSED DUPLICATE_ORDER_REFERENCE");
    }

    @Test
    void GivenAWindowThatEndsBeforeItStarts_WhenPlacingAnOrder_Then422InvalidTimeWindow() {
        CustomerId customer = saveCustomer(7, false);
        String body = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(7)
                + "\",\"window\":{\"start\":\"12:00\",\"end\":\"10:00\"},\"weight\":1,\"volume\":1}";

        MvcTestResult result = postOrder(body);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_TIME_WINDOW");
    }

    /** A lenient reader takes the Base64 form for the customer's ID, and places the order (#438). */
    @Test
    void GivenACustomerIdInItsBase64Form_WhenPlacingAnOrder_Then400AtTheCustomer() {
        UUID customer = saveCustomer(11, false).value();
        byte[] idBytes = ByteBuffer.allocate(2 * Long.BYTES)
                .putLong(customer.getMostSignificantBits())
                .putLong(customer.getLeastSignificantBits())
                .array();

        MvcTestResult result = postOrder(bareBody(Base64.getEncoder().encodeToString(idBytes), dateOf(11)));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_TYPE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/customerId");
        assertThat(owner.sql("SELECT count(*) FROM orders.customer_order WHERE customer = ?")
                        .param(customer)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void GivenAPriorityOf6_WhenPlacingAnOrder_Then400() {
        CustomerId customer = saveCustomer(8, false);
        String body = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(8)
                + "\",\"weight\":1,\"volume\":1,\"priority\":6}";

        MvcTestResult result = postOrder(body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"weight, 1.125, 1, WEIGHT, 9", "volume, 1, 1.125, VOLUME, 10"})
    void GivenAQuantityWithThreeDecimals_WhenPlacingAnOrder_Then422QuantityOutOfRangeNamingIt(
            String field, String weight, String volume, String measure, int n) {
        CustomerId customer = saveCustomer(n, false);
        String body = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(n) + "\",\"weight\":" + weight
                + ",\"volume\":" + volume + "}";

        MvcTestResult result = postOrder(body);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("QUANTITY_OUT_OF_RANGE");
        assertThat(read(result, "$.params.measure")).isEqualTo(measure);
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value()))
                .containsExactly("REFUSED QUANTITY_OUT_OF_RANGE");
    }

    @Test
    void GivenAServiceTimeOf1440Minutes_WhenPlacingAnOrder_Then201() {
        CustomerId customer = saveCustomer(44, false);

        MvcTestResult placed = postOrder(bodyWithServiceTime(customer, dateOf(44), 1440));

        assertThat(placed).hasStatus(HttpStatus.CREATED);
        OrderId order = OrderId.of(UUID.fromString(read(placed, "$.orderId")));
        transactions.inTransaction(() ->
                assertThat(orders.find(order).orElseThrow().serviceTime()).isEqualTo(ServiceTime.ofSeconds(86_400)));
    }

    @ParameterizedTest
    @CsvSource({"1441, 45", "2147483647, 46"})
    void GivenAServiceTimeOver1440Minutes_WhenPlacingAnOrder_Then400AtTheServiceTime(int minutes, int n) {
        MvcTestResult result = postOrder(bodyWithServiceTime(saveCustomer(n, false), dateOf(n), minutes));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_LARGE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/serviceTimeMinutes");
    }

    /**
     * The contract refuses a property it doesn't declare, so a name that comes back is one the form can
     * find its field by.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "reference, NAME, 30",
        "note, NOTE, 31",
        "recipientName, NAME, 32",
        "floor, NAME, 33",
        "apartment, NAME, 34",
        "entranceCode, NAME, 35"
    })
    void GivenAForbiddenCharacterInAText_WhenPlacingAnOrder_Then422NamesItsField(String field, String kind, int n) {
        CustomerId customer = saveCustomer(n, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(n), field, REFUSED_WORD + "\u202E3"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("TEXT_HAS_FORBIDDEN_CHARACTERS");
        assertThat(paramsOf(result)).isEqualTo(Map.of("kind", kind, "field", field));
        assertThat(result).bodyText().doesNotContain(REFUSED_WORD);
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value()))
                .containsExactly("REFUSED TEXT_HAS_FORBIDDEN_CHARACTERS");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "reference, NAME, 100, 36",
        "note, NOTE, 500, 37",
        "recipientName, NAME, 100, 38",
        "floor, NAME, 100, 39",
        "apartment, NAME, 100, 40",
        "entranceCode, NAME, 100, 41"
    })
    void GivenATextOverItsLength_WhenPlacingAnOrder_Then422NamesItsField(
            String field, String kind, int maxLength, int n) {
        CustomerId customer = saveCustomer(n, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(n), field, "3".repeat(maxLength + 1)));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("TEXT_TOO_LONG");
        assertThat(paramsOf(result)).isEqualTo(Map.of("kind", kind, "maxLength", maxLength, "field", field));
    }

    @Test
    void GivenAnInvalidRecipientPhone_WhenPlacingAnOrder_Then422NamesTheRecipientPhone() {
        CustomerId customer = saveCustomer(42, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(42), "recipientPhone", REFUSED_WORD));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_PHONE_NUMBER");
        assertThat(paramsOf(result)).isEqualTo(Map.of("field", "recipientPhone"));
        assertThat(result).bodyText().doesNotContain(REFUSED_WORD);
    }

    @Test
    void GivenABlankRecipientName_WhenPlacingAnOrder_Then422NamesTheRecipientName() {
        CustomerId customer = saveCustomer(43, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(43), "recipientName", " "));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("BLANK_CONTACT_NAME");
        assertThat(paramsOf(result)).isEqualTo(Map.of("field", "recipientName"));
    }

    // --- a date's orders (FR-76, #211)

    @Test
    void
            GivenOrdersOnADate_WhenListOrdersOnDateIsCalled_ThenEachCarriesItsReferenceAddressWindowKgLitresDoorCancellationLocationAndFlags() {
        int n = 20;
        GeoPoint placedHere = GeoPoint.of(32.08, 34.78);
        GeoPoint outside = GeoPoint.of(31.25, 34.79);
        CustomerId located = saveCustomer(n, false);
        change(located, customer -> customer.placeLocation(placedHere, CustomerBuilder.AREA));
        CustomerId unlocated = saveCustomer(n + 1, false);
        change(
                unlocated,
                customer -> customer.recordGeocode(
                        new GeocodeResult.NotFound(
                                NormalizedAddress.of(customer.address().orElseThrow())),
                        CustomerBuilder.AREA));
        CustomerId twoFlags = saveCustomer(n + 2, false);
        change(
                twoFlags,
                customer -> customer.recordGeocode(
                        new GeocodeResult.Found(
                                NormalizedAddress.of(customer.address().orElseThrow()),
                                outside,
                                MatchQuality.PARTIAL,
                                12.5),
                        CustomerBuilder.AREA));
        CustomerId anonymized = saveCustomer(n + 3, false);
        String late = read(
                postOrder("{\"customerId\":\"" + located.value() + "\",\"date\":\"" + dateOf(n) + "\","
                        + "\"window\":{\"start\":\"13:00\",\"end\":\"15:30\"},\"weight\":3.25,\"volume\":7,"
                        + "\"priority\":1,\"reference\":\"SHOP-2001\"}"),
                "$.orderId");
        String early = read(postOrder(bareBody(unlocated.value().toString(), dateOf(n))), "$.orderId");
        // The form has no door flag, so this order is placed as an import row with "yes" places it.
        String atTheDoor = placeLeaveAtDoorOrder(n, twoFlags, dateOf(n), LocalTime.of(8, 0), LocalTime.of(8, 30));
        String ofAnAnonymizedCustomer = read(
                postOrder("{\"customerId\":\"" + anonymized.value() + "\",\"date\":\"" + dateOf(n) + "\","
                        + "\"window\":{\"start\":\"16:00\",\"end\":\"18:00\"},\"weight\":1,\"volume\":1}"),
                "$.orderId");
        cancel(OrderId.of(UUID.fromString(late)));
        change(anonymized, customer -> customer.anonymize(Optional.empty(), CREATED.plus(Duration.ofDays(800))));

        MvcTestResult listed = getOrders(dateOf(n).toString());

        assertThat(listed).hasStatus(HttpStatus.OK);
        assertThat(listed).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(listed).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.date")
                .asString()
                .isEqualTo(dateOf(n).toString());
        // Ordered by window's start: 08:00, the customer's default 09:00 to 17:00, 13:00, 16:00.
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.orders[*].orderId")
                .asArray()
                .containsExactly(atTheDoor, early, late, ofAnAnonymizedCustomer);
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.orders[0]")
                .convertTo(Map.class)
                .satisfies(order -> {
                    assertThat(order)
                            .containsEntry("customerId", twoFlags.value().toString());
                    assertThat(order).containsEntry("window", Map.of("start", "08:00", "end", "08:30"));
                    assertThat(order).containsEntry("leaveAtDoor", true);
                    assertThat(order).containsEntry("cancelled", false);
                    assertThat(order).containsEntry("location", Map.of("latitude", 31.25, "longitude", 34.79));
                    assertThat(order).containsEntry("flags", List.of("PARTIAL_MATCH", "OUTSIDE_SERVICE_AREA"));
                });
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.orders[1]")
                .convertTo(Map.class)
                .satisfies(order -> {
                    assertThat(order).containsEntry("window", Map.of("start", "09:00", "end", "17:00"));
                    assertThat(order).containsEntry("weight", 12.5);
                    assertThat(order).containsEntry("volume", 40);
                    assertThat(order).containsEntry("priority", 3);
                    assertThat(order).containsEntry("leaveAtDoor", false);
                    assertThat(order).containsEntry("cancelled", false);
                    assertThat(order).doesNotContainKeys("reference", "location");
                    assertThat(order).containsEntry("flags", List.of("NO_MATCH"));
                });
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.orders[2]")
                .convertTo(Map.class)
                .satisfies(order -> {
                    assertThat(order)
                            .containsEntry("customerId", located.value().toString());
                    assertThat(order).containsEntry("customerName", "Buyer " + n);
                    assertThat(order).containsEntry("address", "רגר " + n + ", באר שבע");
                    assertThat(order).containsEntry("reference", "SHOP-2001");
                    assertThat(order).containsEntry("window", Map.of("start", "13:00", "end", "15:30"));
                    assertThat(order).containsEntry("weight", 3.25);
                    assertThat(order).containsEntry("volume", 7);
                    assertThat(order).containsEntry("priority", 1);
                    assertThat(order).containsEntry("leaveAtDoor", false);
                    assertThat(order).containsEntry("cancelled", true);
                    assertThat(order).containsEntry("location", Map.of("latitude", 32.08, "longitude", 34.78));
                    assertThat(order).containsEntry("flags", List.of());
                    assertThat(order).doesNotContainKey("status");
                });
        // Its customer anonymized, the order is still listed, without a name, an address or a point.
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.orders[3]")
                .convertTo(Map.class)
                .satisfies(order -> {
                    assertThat(order)
                            .containsEntry("customerId", anonymized.value().toString());
                    assertThat(order).doesNotContainKeys("customerName", "address", "location");
                    assertThat(order).containsEntry("flags", List.of());
                });
    }

    @Test
    void GivenADateWithNoOrder_WhenListOrdersOnDateIsCalled_Then200WithNoOrders() {
        MvcTestResult listed = getOrders(dateOf(22).toString());

        assertThat(listed).hasStatus(HttpStatus.OK);
        assertThat(listed).bodyJson().extractingPath("$.orders").asArray().isEmpty();
    }

    @Test
    void GivenAYearPast9999_WhenListOrdersOnDateIsCalled_Then422DateOutOfRange() {
        // A bare "+" in a query is a space, so the expanded year is sent encoded.
        MvcTestResult listed = getOrders("%2B10000-01-01");

        assertThat(listed).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(listed).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(listed).bodyJson().extractingPath("$.code").asString().isEqualTo("DATE_OUT_OF_RANGE");
    }

    @Test
    void GivenADateThatIsNoDate_WhenListOrdersOnDateIsCalled_Then400NamingTheDate() {
        MvcTestResult listed = getOrders("2033-02-30");

        assertThat(listed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(listed).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(listed, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(listed, "$.errors[0].code")).isEqualTo("WRONG_TYPE");
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.errors[0].parameter")
                .convertTo(Map.class)
                .isEqualTo(Map.of("name", "date", "in", "query"));
    }

    @Test
    void GivenNoDate_WhenListOrdersOnDateIsCalled_Then400NamingTheMissingDate() {
        MvcTestResult listed = mvc.get()
                .uri("/api/v1/orders")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(listed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(listed).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(listed, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(listed, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(listed)
                .bodyJson()
                .extractingPath("$.errors[0].parameter")
                .convertTo(Map.class)
                .isEqualTo(Map.of("name", "date", "in", "query"));
    }

    // --- a page of every order (FR-421, #533)

    @Test
    void GivenAnOrder_WhenSearchOrdersIsCalled_ThenItAnswersItWithoutItsCoordinates() {
        int n = 60;
        CustomerId customer = saveCustomer(n, false);
        change(customer, located -> located.placeLocation(GeoPoint.of(32.08, 34.78), CustomerBuilder.AREA));
        String order = read(
                postOrder("{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(n) + "\","
                        + "\"window\":{\"start\":\"13:00\",\"end\":\"15:30\"},\"weight\":3.25,\"volume\":7,"
                        + "\"priority\":1,\"reference\":\"SHOP-6001\"}"),
                "$.orderId");

        MvcTestResult found = searchOrders("{\"text\":\"shop-600\",\"fromDate\":\"" + dateOf(n) + "\",\"toDate\":\""
                + dateOf(n) + "\",\"offset\":0,\"limit\":50}");

        assertThat(found).hasStatus(HttpStatus.OK);
        assertThat(found).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(found).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(found).bodyJson().extractingPath("$.more").isEqualTo(false);
        // Exactly these fields: the list draws no map, so the customer's point stays in the core.
        assertThat(found).bodyJson().extractingPath("$.orders").asArray().hasSize(1);
        assertThat(found)
                .bodyJson()
                .extractingPath("$.orders[0]")
                .convertTo(Map.class)
                .isEqualTo(Map.ofEntries(
                        Map.entry("orderId", order),
                        Map.entry("date", dateOf(n).toString()),
                        Map.entry("customerId", customer.value().toString()),
                        Map.entry("customerName", "Buyer " + n),
                        Map.entry("address", "רגר " + n + ", באר שבע"),
                        Map.entry("reference", "SHOP-6001"),
                        Map.entry("window", Map.of("start", "13:00", "end", "15:30")),
                        Map.entry("weight", 3.25),
                        Map.entry("volume", 7),
                        Map.entry("priority", 1),
                        Map.entry("cancelled", false),
                        Map.entry("hasLocation", true),
                        Map.entry("flags", List.of())));
    }

    @Test
    void GivenTwoOrdersOnADate_WhenSearchOrdersIsCalledWithALimitOf1_ThenEachPageHoldsOneAndOnlyTheFirstSaysMore() {
        int n = 61;
        CustomerId customer = saveCustomer(n, false);
        String early = read(
                postOrder("{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(n) + "\","
                        + "\"window\":{\"start\":\"08:00\",\"end\":\"09:00\"},\"weight\":1,\"volume\":1}"),
                "$.orderId");
        String late = read(postOrder(bareBody(customer.value().toString(), dateOf(n))), "$.orderId");
        String onTheDate = "\"fromDate\":\"" + dateOf(n) + "\",\"toDate\":\"" + dateOf(n) + "\"";

        MvcTestResult first = searchOrders("{" + onTheDate + ",\"offset\":0,\"limit\":1}");
        MvcTestResult second = searchOrders("{" + onTheDate + ",\"offset\":1,\"limit\":1}");

        assertThat(first)
                .bodyJson()
                .extractingPath("$.orders[*].orderId")
                .asArray()
                .containsExactly(early);
        assertThat(first).bodyJson().extractingPath("$.more").isEqualTo(true);
        assertThat(second)
                .bodyJson()
                .extractingPath("$.orders[*].orderId")
                .asArray()
                .containsExactly(late);
        assertThat(second).bodyJson().extractingPath("$.more").isEqualTo(false);
    }

    @Test
    void GivenALimitAbove50_WhenSearchOrdersIsCalled_Then400AndNoAuditRecord() {
        MvcTestResult result = searchOrders("{\"text\":\"QXUNAUDITED\",\"offset\":0,\"limit\":51}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/limit");
        assertThat(recordedOutcomesOfCall(read(result, "$.traceId"))).isEmpty();
    }

    @Test
    void GivenAYearPast9999_WhenSearchOrdersIsCalled_Then422DateOutOfRange() {
        MvcTestResult result = searchOrders("{\"toDate\":\"+10000-01-01\",\"offset\":0,\"limit\":50}");

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("DATE_OUT_OF_RANGE");
        // It only reads, so even its refusal leaves no audit record (@ReadsOnly, NFR-23).
        assertThat(recordedOutcomesOfCall(read(result, "$.traceId"))).isEmpty();
    }

    @Test
    void GivenOrdersThatEachFailOneFilter_WhenSearchOrdersIsCalledWithAllOfThem_ThenOnlyTheOneThatMatchesComesBack() {
        int n = 62;
        CustomerId toCheck = saveCustomer(n, false);
        change(
                toCheck,
                customer -> customer.recordGeocode(
                        new GeocodeResult.NotFound(
                                NormalizedAddress.of(customer.address().orElseThrow())),
                        CustomerBuilder.AREA));
        CustomerId notToCheck = saveCustomer(n + 1, false);
        LocalDate from = dateOf(n + 1);
        LocalDate to = dateOf(n + 2);
        placeOrderWithReference(toCheck, dateOf(n), "QXFOUR-BEFORE");
        String matching = placeOrderWithReference(toCheck, from, "QXFOUR-MATCH");
        placeOrderWithReference(notToCheck, from, "QXFOUR-NO-FLAG");
        placeOrderWithReference(toCheck, to, "QXANOTHER");
        placeOrderWithReference(toCheck, dateOf(n + 3), "QXFOUR-AFTER");
        cancel(OrderId.of(UUID.fromString(matching)));

        MvcTestResult found = searchOrders("{\"text\":\"QXFOUR\",\"fromDate\":\"" + from + "\",\"toDate\":\"" + to
                + "\",\"onlyAddressToCheck\":true,\"offset\":0,\"limit\":50}");

        assertThat(found).hasStatus(HttpStatus.OK);
        assertThat(found)
                .bodyJson()
                .extractingPath("$.orders[*].orderId")
                .asArray()
                .containsExactly(matching);
        assertThat(found)
                .bodyJson()
                .extractingPath("$.orders[0]")
                .convertTo(Map.class)
                .satisfies(order -> {
                    assertThat(order).containsEntry("cancelled", true);
                    assertThat(order).containsEntry("hasLocation", false);
                    assertThat(order).containsEntry("flags", List.of("NO_MATCH"));
                });
    }

    /** Places a bare order with a reference, and answers its ID; a refused order has none, so it fails here. */
    private String placeOrderWithReference(CustomerId customer, LocalDate date, String reference) {
        return read(postOrder(bodyWithText(customer, date, "reference", reference)), "$.orderId");
    }

    private MvcTestResult searchOrders(String body) {
        return mvc.post()
                .uri("/api/v1/orders/search")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    /** The outcome and error code of each audit record of the call, keyed by its trace ID. */
    private List<String> recordedOutcomesOfCall(String traceId) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(traceId)
                .query(String.class)
                .list();
    }

    private MvcTestResult getOrders(String encodedDate) {
        return mvc.get()
                .uri(URI.create("/api/v1/orders?date=" + encodedDate))
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    /** Places a 2 kg, 5 l order that may be left at the door, as an import row whose door is "yes" does. */
    private String placeLeaveAtDoorOrder(int n, CustomerId customer, LocalDate date, LocalTime start, LocalTime end) {
        OrderId id = OrderId.of(new UUID(KEY_PREFIX + 1, n));
        DeliveryDate on = DeliveryDate.of(date);
        transactions.inTransaction(() -> {
            Order order = Order.place(
                    id,
                    customer,
                    new OrderDetails(
                            Optional.of(TimeWindow.on(on, start, end)),
                            Weight.kilograms(new BigDecimal("2")),
                            Volume.litres(new BigDecimal("5")),
                            Optional.empty(),
                            Priority.of(3),
                            true,
                            Optional.empty(),
                            Recipient.NONE,
                            Optional.empty(),
                            AccessDetails.NONE),
                    DEFAULTS,
                    orders.readCapacityUnderLock(on),
                    date,
                    CREATED);
            orders.add(order);
            return order;
        });
        return id.value().toString();
    }

    private void cancel(OrderId id) {
        transactions.inTransaction(() -> {
            Order order = orders.find(id).orElseThrow();
            order.cancel(new StopState.NoFact(), order.lastChangedAt().plusSeconds(60));
            orders.save(order);
            return order;
        });
    }

    private void change(CustomerId id, Consumer<Customer> change) {
        transactions.inTransaction(() -> {
            Customer customer = customers.find(id).orElseThrow();
            change.accept(customer);
            customers.save(customer);
            return customer;
        });
    }

    private MvcTestResult postOrder(String body) {
        return mvc.post()
                .uri("/api/v1/orders")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static String bareBody(String customer, LocalDate date) {
        return "{\"customerId\":\"" + customer + "\",\"date\":\"" + date + "\",\"weight\":12.5,\"volume\":40}";
    }

    /** A bare form with its own service time. */
    private static String bodyWithServiceTime(CustomerId customer, LocalDate date, int minutes) {
        return "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + date
                + "\",\"weight\":12.5,\"volume\":40,\"serviceTimeMinutes\":" + minutes + "}";
    }

    /** A bare form with one more text. */
    private static String bodyWithText(CustomerId customer, LocalDate date, String field, String text) {
        return "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + date + "\",\"weight\":12.5,\"volume\":40,\""
                + field + "\":\"" + text + "\"}";
    }

    /** Test {@code n}'s own delivery date, the day before the next test's. */
    private static LocalDate dateOf(int n) {
        return DaysAhead.of(FIRST_DAY_AHEAD + n);
    }

    /** Stores customer {@code n}, retired if asked. */
    private CustomerId saveCustomer(int n, boolean retired) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of("Buyer " + n),
                PhoneNumber.ofStored("+97252%07d".formatted(8_000_000 + n)),
                Address.of("רגר " + n + ", באר שבע"),
                Optional.empty(),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));
        if (retired) {
            transactions.inTransaction(() -> {
                Customer stored = customers.find(customer.id()).orElseThrow();
                stored.retire(InUse.NONE, CREATED.plusSeconds(60));
                customers.save(stored);
            });
        }
        return customer.id();
    }

    /** The outcome and error code of each audit record that names the record. */
    private List<String> recordedOutcomesNaming(String kind, UUID record) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = ? AND n.record_id = ?
                        """).param(kind).param(record).query(String.class).list();
    }

    /** Every value a refusal's text needs, under its name. */
    private static Map<String, Object> paramsOf(MvcTestResult result) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), "$.params");
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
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
