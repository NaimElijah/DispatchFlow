package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
 * The order operation of the generated {@code OrdersOrdersApi}, placing an order (FR-09), as the
 * stand-in Dispatcher against PostgreSQL: the contract's validation, the statuses and headers,
 * what the call stores, and the audit record of each outcome.
 *
 * <p>The database is shared and never cleaned, so test {@code n} keys its own customer under
 * {@link #KEY_PREFIX} and places its orders on its own delivery date, {@code dateOf(n)}, years
 * ahead of the real clock and on dates no other test uses.
 */
@IntegrationTest
class OrderControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6f72_6372L;
    private static final LocalDate FIRST_DAY = LocalDate.of(2033, 3, 1);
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
        CustomerId customer = aCustomer(1, false);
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
            Order stored = orders.get(order).orElseThrow();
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
        CustomerId customer = aCustomer(2, false);

        MvcTestResult placed = postOrder(bareBody(customer.value().toString(), dateOf(2)));

        assertThat(placed).hasStatus(HttpStatus.CREATED);
        OrderId order = OrderId.of(UUID.fromString(read(placed, "$.orderId")));
        transactions.inTransaction(() -> {
            Order stored = orders.get(order).orElseThrow();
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
        CustomerId customer = aCustomer(4, true);

        MvcTestResult result = postOrder(bareBody(customer.value().toString(), dateOf(4)));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("CUSTOMER_RETIRED");
        assertThat(read(result, "$.params.customer")).isEqualTo(customer.value().toString());
        assertThat(recordedOutcomesNaming("CUSTOMER", customer.value())).containsExactly("REFUSED CUSTOMER_RETIRED");
    }

    @Test
    void GivenAPastDate_WhenPlacingAnOrder_Then422DateInPast() {
        CustomerId customer = aCustomer(5, false);
        LocalDate past = LocalDate.of(2020, 1, 1);

        MvcTestResult result = postOrder(bareBody(customer.value().toString(), past));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("DATE_IN_PAST");
        assertThat(read(result, "$.params.date")).isEqualTo(past.toString());
    }

    @Test
    void GivenAReferenceUsedOnTheDate_WhenPlacingAnotherWithIt_Then422DuplicateOrderReference() {
        CustomerId customer = aCustomer(6, false);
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
        CustomerId customer = aCustomer(7, false);
        String body = "{\"customerId\":\"" + customer.value() + "\",\"date\":\"" + dateOf(7)
                + "\",\"window\":{\"start\":\"12:00\",\"end\":\"10:00\"},\"weight\":1,\"volume\":1}";

        MvcTestResult result = postOrder(body);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_TIME_WINDOW");
    }

    /** A lenient reader takes the Base64 form for the customer's ID, and places the order (#438). */
    @Test
    void GivenACustomerIdInItsBase64Form_WhenPlacingAnOrder_Then400AtTheCustomer() {
        UUID customer = aCustomer(11, false).value();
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
        CustomerId customer = aCustomer(8, false);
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
        CustomerId customer = aCustomer(n, false);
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
        CustomerId customer = aCustomer(26, false);

        MvcTestResult placed = postOrder(bodyWithServiceTime(customer, dateOf(26), 1440));

        assertThat(placed).hasStatus(HttpStatus.CREATED);
        OrderId order = OrderId.of(UUID.fromString(read(placed, "$.orderId")));
        transactions.inTransaction(() ->
                assertThat(orders.get(order).orElseThrow().serviceTime()).isEqualTo(ServiceTime.ofSeconds(86_400)));
    }

    @ParameterizedTest
    @CsvSource({"1441, 27", "2147483647, 28"})
    void GivenAServiceTimeOver1440Minutes_WhenPlacingAnOrder_Then400AtTheServiceTime(int minutes, int n) {
        MvcTestResult result = postOrder(bodyWithServiceTime(aCustomer(n, false), dateOf(n), minutes));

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
        "reference, NAME, 12",
        "note, NOTE, 13",
        "recipientName, NAME, 14",
        "floor, NAME, 15",
        "apartment, NAME, 16",
        "entranceCode, NAME, 17"
    })
    void GivenAForbiddenCharacterInAText_WhenPlacingAnOrder_Then422NamesItsField(String field, String kind, int n) {
        CustomerId customer = aCustomer(n, false);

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
        "reference, NAME, 100, 18",
        "note, NOTE, 500, 19",
        "recipientName, NAME, 100, 20",
        "floor, NAME, 100, 21",
        "apartment, NAME, 100, 22",
        "entranceCode, NAME, 100, 23"
    })
    void GivenATextOverItsLength_WhenPlacingAnOrder_Then422NamesItsField(
            String field, String kind, int maxLength, int n) {
        CustomerId customer = aCustomer(n, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(n), field, "3".repeat(maxLength + 1)));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("TEXT_TOO_LONG");
        assertThat(paramsOf(result)).isEqualTo(Map.of("kind", kind, "maxLength", maxLength, "field", field));
    }

    @Test
    void GivenAnInvalidRecipientPhone_WhenPlacingAnOrder_Then422NamesTheRecipientPhone() {
        CustomerId customer = aCustomer(24, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(24), "recipientPhone", REFUSED_WORD));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_PHONE_NUMBER");
        assertThat(paramsOf(result)).isEqualTo(Map.of("field", "recipientPhone"));
        assertThat(result).bodyText().doesNotContain(REFUSED_WORD);
    }

    @Test
    void GivenABlankRecipientName_WhenPlacingAnOrder_Then422NamesTheRecipientName() {
        CustomerId customer = aCustomer(25, false);

        MvcTestResult result = postOrder(bodyWithText(customer, dateOf(25), "recipientName", " "));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("BLANK_CONTACT_NAME");
        assertThat(paramsOf(result)).isEqualTo(Map.of("field", "recipientName"));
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

    /** Test {@code n}'s own delivery date, a week from the next test's. */
    private static LocalDate dateOf(int n) {
        return FIRST_DAY.plusWeeks(n);
    }

    /** Stores customer {@code n}, retired if asked. */
    private CustomerId aCustomer(int n, boolean retired) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of("Order customer " + n),
                PhoneNumber.ofStored("+97252%07d".formatted(8_000_000 + n)),
                Address.of("רגר " + n + ", באר שבע"),
                Optional.empty(),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));
        if (retired) {
            transactions.inTransaction(() -> {
                Customer stored = customers.get(customer.id()).orElseThrow();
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
