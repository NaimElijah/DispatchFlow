package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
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
 * The customers a confirmed import creates (FR-311, FR-204, ADR-102, ADR-115, ADR-172 decision 8),
 * through the generated {@code OrdersImportsApi} and {@code OrdersCustomersApi} as the stand-in
 * Dispatcher against PostgreSQL: a row at an address no active customer has creates one from its
 * name and phone, flagged {@code CREATED_BY_IMPORT}, rows whose addresses normalize alike share it,
 * a rejected row makes none, and a row that would make a customer but has no phone or no name is
 * rejected while the others import.
 *
 * <p>This class never cleans the shared database, so test {@code n} names its own addresses and
 * names, keyed by {@link #TAG} and {@code n}, and dates its rows on its own day, {@code dateOf(n)},
 * one of this class's {@link DaysAhead}. {@code CustomerSummary} carries no flags, so the flag is
 * read on the stored customer.
 */
@IntegrationTest
class ImportedCustomersIT {

    private static final String IMPORTS = "/api/v1/order-imports";
    private static final int FIRST_DAY_AHEAD = 180;

    /** A token no other class's names or addresses hold, so a search finds only this class's customers. */
    private static final String TAG = "QXIMPORTED";

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("d/M/yyyy");
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";
    /** Phones from the range kept for made-up numbers (NFR-207): these tests name no real one. */
    private static final String PHONE = "050-0012340";

    private static final String OTHER_PHONE = "050-0012345";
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

    @Test
    void GivenARowWithAnUnknownAddressAndANameAndPhone_WhenConfirmed_ThenAFlaggedCustomerIsCreated() {
        String id = uploadRows(row(nameOf(0, 1), addressOf(0), PHONE, dateOf(0)));

        MvcTestResult confirmed = confirm(id);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        List<String> created = readList(confirmed, "$.newCustomers");
        assertThat(created).hasSize(1);
        Customer customer = storedCustomer(created.getFirst());
        assertThat(customer.flags()).containsExactly(AddressFlag.CREATED_BY_IMPORT);
        assertThat(customer.name()).contains(ContactName.of(nameOf(0, 1)));
        assertThat(customer.phone()).contains(PhoneNumber.parse(PHONE));
        assertThat(customer.address()).contains(Address.of(addressOf(0)));
        assertThat(readList(searchCustomers(nameOf(0, 1)), "$.customers[*].customerId"))
                .containsExactly(created.getFirst());
    }

    @Test
    void GivenTwoRowsWhoseAddressesNormalizeAlike_WhenConfirmed_ThenOneCustomerIsCreated() {
        String id = uploadRows(
                row(nameOf(1, 1), "\"רח' " + streetOf(1) + " 5, באר שבע\"", PHONE, dateOf(1)),
                row(nameOf(1, 1), "רחוב  " + streetOf(1) + " 5 באר-שבע", PHONE, dateOf(1)));

        MvcTestResult confirmed = confirm(id);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(readList(confirmed, "$.orders")).hasSize(2);
        List<String> created = readList(confirmed, "$.newCustomers");
        assertThat(created).hasSize(1);
        assertThat(customerIdsOfOrdersOn(dateOf(1))).containsOnly(UUID.fromString(created.getFirst()));
    }

    @Test
    void GivenARowWhoseNameAndPhoneDifferFromItsNewCustomers_WhenConfirmed_ThenTheyBecomeItsOrdersRecipient() {
        String id = uploadRows(
                row(nameOf(2, 1), addressOf(2), PHONE, dateOf(2)),
                row(nameOf(2, 2), addressOf(2), OTHER_PHONE, dateOf(2)));

        MvcTestResult confirmed = confirm(id);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        Customer customer =
                storedCustomer(readList(confirmed, "$.newCustomers").getFirst().toString());
        assertThat(customer.name()).contains(ContactName.of(nameOf(2, 1)));
        assertThat(recipientsOn(dateOf(2)))
                .containsExactlyInAnyOrder(
                        "- -",
                        nameOf(2, 2) + " " + PhoneNumber.parse(OTHER_PHONE).e164());
    }

    @Test
    void GivenARejectedFirstRowAndAValidSecondRowAtOneNewAddress_WhenConfirmed_ThenTheCustomerIsMadeFromTheSecondRow() {
        LocalDate tooFarAhead = SettableClock.startDay().plusYears(1).plusDays(5);
        String id = uploadRows(
                row(nameOf(3, 1), addressOf(3), PHONE, tooFarAhead),
                row(nameOf(3, 2), addressOf(3), OTHER_PHONE, dateOf(3)));

        MvcTestResult confirmed = confirm(id);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(readList(confirmed, "$.rejected[*].row")).containsExactly(2);
        assertThat(readText(confirmed, "$.rejected[0].errors[0].code")).isEqualTo("DATE_TOO_FAR_AHEAD");
        List<String> created = readList(confirmed, "$.newCustomers");
        assertThat(created).hasSize(1);
        Customer customer = storedCustomer(created.getFirst());
        assertThat(customer.name()).contains(ContactName.of(nameOf(3, 2)));
        assertThat(customer.phone()).contains(PhoneNumber.parse(OTHER_PHONE));
        assertThat(recipientsOn(dateOf(3))).containsExactly("- -");
    }

    @Test
    void
            GivenRowsWithAnUnknownAddressAndNoPhoneOrNoName_WhenConfirmed_ThenEachIsRejectedWithNewCustomerNeedsNameAndPhoneAndTheOtherRowImports() {
        String id = uploadRows(
                row(nameOf(4, 1), addressOf(4) + " בית 1", "", dateOf(4)),
                row(nameOf(4, 2), addressOf(4) + " בית 2", PHONE, dateOf(4)),
                row("", addressOf(4) + " בית 3", PHONE, dateOf(4)));

        MvcTestResult confirmed = confirm(id);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(readList(confirmed, "$.rejected[*].row")).containsExactly(2, 4);
        assertThat(readList(confirmed, "$.rejected[*].errors[*].code"))
                .containsExactly("NEW_CUSTOMER_NEEDS_NAME_AND_PHONE", "NEW_CUSTOMER_NEEDS_NAME_AND_PHONE");
        assertThat(readList(confirmed, "$.orders")).hasSize(1);
        List<String> created = readList(confirmed, "$.newCustomers");
        assertThat(created).hasSize(1);
        assertThat(storedCustomer(created.getFirst()).name()).contains(ContactName.of(nameOf(4, 2)));
        assertThat(readList(searchCustomers(nameOf(4, 1)), "$.customers")).isEmpty();
    }

    private String uploadRows(String... rows) {
        String file = HEADER + "\n" + String.join("\n", rows) + "\n";
        MvcTestResult uploaded = mvc.post()
                .uri(IMPORTS)
                .multipart()
                .file(new MockMultipartFile("file", "orders.csv", "text/csv", file.getBytes(StandardCharsets.UTF_8)))
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .exchange();
        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        return readText(uploaded, "$.importId");
    }

    private MvcTestResult confirm(String id) {
        return mvc.post()
                .uri(IMPORTS + "/" + id + "/confirm")
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();
    }

    private MvcTestResult searchCustomers(String text) {
        MvcTestResult found = mvc.post()
                .uri("/api/v1/customers/search")
                .header(HttpHeaders.ACCEPT, APPS_ACCEPT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"" + text + "\",\"limit\":50}")
                .exchange();
        assertThat(found).hasStatus(HttpStatus.OK);
        return found;
    }

    private Customer storedCustomer(String customerId) {
        return transactions
                .inTransaction(() -> customers.find(CustomerId.of(UUID.fromString(customerId))))
                .orElseThrow();
    }

    /** A row with no recipient columns: its name and phone are in the customer's columns. */
    private static String row(String name, String address, String phone, LocalDate date) {
        return name + "," + address + "," + phone + "," + date.format(FILE_DATE) + ",08:00,12:00,1.5,2,15,3,no,";
    }

    private static String nameOf(int test, int row) {
        return TAG + " Buyer " + test + row;
    }

    private static String streetOf(int test) {
        return "הנביאים " + TAG + " " + test;
    }

    private static String addressOf(int test) {
        return streetOf(test) + " 7 באר שבע";
    }

    private static LocalDate dateOf(int n) {
        return DaysAhead.of(FIRST_DAY_AHEAD + n);
    }

    private List<UUID> customerIdsOfOrdersOn(LocalDate date) {
        return owner.sql("SELECT customer FROM orders.customer_order WHERE date = ?")
                .param(date)
                .query(UUID.class)
                .list();
    }

    /**
     * Each order's recipient on a date, as its name and phone, each {@code -} when missing, so a
     * recipient with only one of them shows.
     */
    private List<String> recipientsOn(LocalDate date) {
        return owner.sql("""
                        SELECT coalesce(recipient_name, '-') || ' ' || coalesce(recipient_phone, '-')
                        FROM orders.customer_order WHERE date = ?
                        """).param(date).query(String.class).list();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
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
