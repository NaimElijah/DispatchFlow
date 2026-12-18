package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PhoneNumber;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.InstanceOfAssertFactories;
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
 * The customer operations of the generated {@code OrdersCustomersApi}, so far placing a customer's
 * location by hand (#209) and listing the flagged customers (#219), as the stand-in Dispatcher,
 * against PostgreSQL and the committed Be'er Sheva boundary: the contract's validation, the
 * statuses and headers, and what the call stores or answers.
 *
 * <p>Each test stores a customer of its own, under {@link #KEY_PREFIX}, since the database is
 * shared and never cleaned. Each is registered and then flagged {@code NO_MATCH}, as one geocoding
 * found nothing for, the case placing exists for (FR-218). The list holds every test's customers,
 * so a listing test reads only its own out of it.
 */
@IntegrationTest
class CustomerControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_706c_6163L;
    private static final Instant CREATED = Instant.parse("2026-11-01T08:00:00Z");
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));

    /** Be'er Sheva's central bus station, inside the committed boundary. */
    private static final GeoPoint BEER_SHEVA = GeoPoint.of(31.2433, 34.7965);

    /** Be'er Sheva's university, inside the boundary too. */
    private static final GeoPoint ALSO_BEER_SHEVA = GeoPoint.of(31.2620, 34.8014);

    /** Tel Aviv's Dizengoff Square, outside it. */
    private static final GeoPoint TEL_AVIV = GeoPoint.of(32.0779, 34.7740);

    private static final String NO_CUSTOMER = "0190a5e2-706c-6163-8000-00000000dead";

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

    @Test
    void GivenTheCurrentVersion_WhenPuttingTheLocation_Then204WithANewETag() {
        CustomerId customer = aFlaggedCustomer(1);

        MvcTestResult result = put(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(stored(customer)).isEqualTo(new Stored(new Location.HandPlaced(BEER_SHEVA), Set.of()));
    }

    @Test
    void GivenTheCurrentVersion_WhenPuttingTheLocation_ThenItsSuccessIsRecorded() {
        CustomerId customer = aFlaggedCustomer(2);

        put(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(recordedOutcomesNaming(customer)).containsExactly("SUCCEEDED");
    }

    @Test
    void GivenTheReturnedETag_WhenPuttingTheLocationAgain_Then204WithTheNextETag() {
        CustomerId customer = aFlaggedCustomer(7);
        MvcTestResult first = put(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());
        String returned = first.getResponse().getHeader(HttpHeaders.ETAG);

        MvcTestResult second =
                put(customer.value().toString(), returned, ALSO_BEER_SHEVA.latitude(), ALSO_BEER_SHEVA.longitude());

        // The returned tag is the stored version, so the next change it guards goes through.
        assertThat(second).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(second).headers().hasValue(HttpHeaders.ETAG, "\"2\"");
        assertThat(stored(customer).location()).isEqualTo(new Location.HandPlaced(ALSO_BEER_SHEVA));
    }

    @Test
    void GivenAnOlderIfMatch_WhenPuttingTheLocation_Then412StaleVersionAndTheRaceIsRecorded() {
        CustomerId customer = aFlaggedCustomer(3);
        put(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        MvcTestResult result =
                put(customer.value().toString(), "\"0\"", ALSO_BEER_SHEVA.latitude(), ALSO_BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(result, "$.params.kind")).isEqualTo("Customer");
        assertThat(read(result, "$.params.id")).isEqualTo(customer.value().toString());
        // The first placing stands: the lost update the version guards against (BR-76).
        assertThat(stored(customer).location()).isEqualTo(new Location.HandPlaced(BEER_SHEVA));
        // The race's one refused record names the customer whose version moved (NFR-93, ADR-162).
        assertThat(recordedOutcomesNaming(customer)).containsExactly("SUCCEEDED", "REFUSED STALE_VERSION");
    }

    @Test
    void GivenALatitudeOf91_WhenPuttingTheLocation_Then400TooLarge() {
        CustomerId customer = aFlaggedCustomer(4);

        MvcTestResult result = put(customer.value().toString(), "\"0\"", 91, BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_LARGE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/latitude");
        assertThat(stored(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @ParameterizedTest
    @CsvSource({
        "11, -91, 34.7965, TOO_SMALL, /latitude",
        "12, 31.2433, 181, TOO_LARGE, /longitude",
        "13, 31.2433, -181, TOO_SMALL, /longitude"
    })
    void GivenAPointOffTheGlobe_WhenPuttingTheLocation_Then400WithItsRangeItem(
            int n, double latitude, double longitude, String code, String pointer) {
        CustomerId customer = aFlaggedCustomer(n);

        MvcTestResult result = put(customer.value().toString(), "\"0\"", latitude, longitude);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo(code);
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo(pointer);
        assertThat(stored(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @Test
    void GivenTheGlobesCorner_WhenPuttingTheLocation_Then422OutsideServiceArea() {
        CustomerId customer = aFlaggedCustomer(14);

        MvcTestResult result = put(customer.value().toString(), "\"0\"", 90, 180);

        // Both values pass the contract's ranges, so only the service area refuses the point.
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("OUTSIDE_SERVICE_AREA");
    }

    @Test
    void GivenARetiredCustomer_WhenPuttingTheLocation_Then422CustomerRetired() {
        CustomerId customer = aFlaggedCustomer(15, true);

        MvcTestResult result = put(customer.value().toString(), "\"1\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("CUSTOMER_RETIRED");
        assertThat(read(result, "$.params.customer")).isEqualTo(customer.value().toString());
        assertThat(recordedOutcomesNaming(customer)).containsExactly("REFUSED CUSTOMER_RETIRED");
    }

    @Test
    void GivenAPointOutsideTheServiceArea_WhenPuttingTheLocation_Then422OutsideServiceAreaAndItsRefusalIsRecorded() {
        CustomerId customer = aFlaggedCustomer(5);

        MvcTestResult result = put(customer.value().toString(), "\"0\"", TEL_AVIV.latitude(), TEL_AVIV.longitude());

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("OUTSIDE_SERVICE_AREA");
        assertThat(recordedOutcomesNaming(customer)).containsExactly("REFUSED OUTSIDE_SERVICE_AREA");
        assertThat(stored(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @Test
    void GivenNoSuchCustomer_WhenPuttingTheLocation_Then404NotFound() {
        MvcTestResult result = put(NO_CUSTOMER, "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(read(result, "$.params.kind")).isEqualTo("Customer");
        assertThat(read(result, "$.params.id")).isEqualTo(NO_CUSTOMER);
    }

    @Test
    void GivenNoIfMatch_WhenPuttingTheLocation_Then400MissingParameter() {
        CustomerId customer = aFlaggedCustomer(6);

        MvcTestResult result = mvc.put()
                .uri("/api/v1/customers/{customerId}/location", customer.value())
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(BEER_SHEVA.latitude(), BEER_SHEVA.longitude()))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenACustomerGeocodingFoundNothingFor_WhenListingTheFlagged_Then200WithItsFlagAndETagButNoLocation() {
        CustomerId customer = aFlaggedCustomer(21);

        MvcTestResult result = listFlagged();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        Map<String, Object> listed = listedIn(result, customer);
        assertThat(listed)
                .containsEntry("name", "Customer 21")
                .containsEntry("address", "רגר 21, באר שבע")
                .containsEntry("flags", List.of("NO_MATCH"))
                .containsEntry("etag", "\"0\"")
                .doesNotContainKey("location");
    }

    @Test
    void GivenACustomerGeocodedOutsideTheArea_WhenListingTheFlagged_ThenItCarriesItsPointAndBothFlags() {
        CustomerId customer = aCustomerGeocodedOutsideTheArea(22);

        Map<String, Object> listed = listedIn(listFlagged(), customer);

        assertThat(listed.get("location"))
                .isEqualTo(Map.of(
                        "latitude", CustomerBuilder.OUTSIDE.latitude(),
                        "longitude", CustomerBuilder.OUTSIDE.longitude()));
        assertThat(listed.get("flags"))
                .asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly("PARTIAL_MATCH", "OUTSIDE_SERVICE_AREA");
    }

    @Test
    void GivenACustomerAnImportCreated_WhenListingTheFlagged_ThenItCarriesTheImportFlagAndNoLocation() {
        int n = 25;
        Customer customer = CustomerBuilder.registeredFromImport(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of("Customer " + n),
                phoneOf(n),
                addressOf(n),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));

        Map<String, Object> listed = listedIn(listFlagged(), customer.id());

        assertThat(listed).containsEntry("flags", List.of("CREATED_BY_IMPORT")).doesNotContainKey("location");
    }

    @Test
    void
            GivenACustomerGeocodedAmbiguouslyFarFromARoad_WhenListingTheFlagged_ThenItCarriesAmbiguousMatchAndFarFromRoad() {
        int n = 26;
        Customer customer = registered(n);
        customer.recordGeocode(
                new GeocodeResult.Found(
                        NormalizedAddress.of(addressOf(n)),
                        CustomerBuilder.INSIDE,
                        MatchQuality.AMBIGUOUS,
                        Customer.FAR_FROM_ROAD_METRES + 1),
                CustomerBuilder.AREA);
        transactions.inTransaction(() -> customers.add(customer));

        Map<String, Object> listed = listedIn(listFlagged(), customer.id());

        assertThat(listed.get("flags"))
                .asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly("AMBIGUOUS_MATCH", "FAR_FROM_ROAD");
    }

    @Test
    void GivenTheListedETag_WhenPuttingTheLocation_Then204AndTheCustomerLeavesTheList() {
        CustomerId customer = aFlaggedCustomer(23);
        String listedETag = (String) listedIn(listFlagged(), customer).get("etag");

        MvcTestResult placed =
                put(customer.value().toString(), listedETag, BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        // The list's tag is the one #220's screen sends back, and a hand-placed location has no flag.
        assertThat(placed).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(listedEntriesOf(listFlagged(), customer)).isEmpty();
    }

    @Test
    void GivenARetiredFlaggedCustomer_WhenListingTheFlagged_ThenItIsLeftOut() {
        CustomerId customer = aFlaggedCustomer(24, true);

        assertThat(listedEntriesOf(listFlagged(), customer)).isEmpty();
    }

    private MvcTestResult listFlagged() {
        return mvc.get()
                .uri("/api/v1/customers/flagged")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    /** The one entry of the list that is the customer's, refused unless there is exactly one. */
    private static Map<String, Object> listedIn(MvcTestResult result, CustomerId customer) {
        List<Map<String, Object>> entries = listedEntriesOf(result, customer);
        assertThat(entries).hasSize(1);
        return entries.getFirst();
    }

    /** The entries of the list that are the customer's. */
    private static List<Map<String, Object>> listedEntriesOf(MvcTestResult result, CustomerId customer) {
        try {
            return JsonPath.read(
                    result.getResponse().getContentAsString(),
                    "$.customers[?(@.customerId == '" + customer.value() + "')]");
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** Sends the apps' {@code Accept}, as the first operation with no success body must (ADR-162). */
    private MvcTestResult put(String customer, String ifMatch, double latitude, double longitude) {
        return mvc.put()
                .uri("/api/v1/customers/{customerId}/location", customer)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(latitude, longitude))
                .exchange();
    }

    private static String body(double latitude, double longitude) {
        return "{\"latitude\":" + latitude + ",\"longitude\":" + longitude + "}";
    }

    /** Registers a customer and records that geocoding found nothing for it, at version 0. */
    private CustomerId aFlaggedCustomer(int n) {
        return aFlaggedCustomer(n, false);
    }

    /**
     * Registers a customer, records that geocoding found nothing for it and, if asked, retires it
     * before storing it, which makes its version 1.
     */
    private CustomerId aFlaggedCustomer(int n, boolean retired) {
        Customer customer = registered(n);
        customer.recordGeocode(new GeocodeResult.NotFound(NormalizedAddress.of(addressOf(n))), CustomerBuilder.AREA);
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

    /**
     * Registers a customer and records that geocoding placed it only partly, outside the geocoding's
     * test area, so it carries two flags and a point, at version 0.
     */
    private CustomerId aCustomerGeocodedOutsideTheArea(int n) {
        Customer customer = registered(n);
        customer.recordGeocode(
                new GeocodeResult.Found(
                        NormalizedAddress.of(addressOf(n)), CustomerBuilder.OUTSIDE, MatchQuality.PARTIAL, 12.5),
                CustomerBuilder.AREA);
        transactions.inTransaction(() -> customers.add(customer));
        return customer.id();
    }

    private static Address addressOf(int n) {
        return Address.of("רגר " + n + ", באר שבע");
    }

    /** Customer {@code n}, registered with no location yet and not stored. */
    private static Customer registered(int n) {
        return Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of("Customer " + n),
                phoneOf(n),
                addressOf(n),
                DriverNote.of("הכניסה מהחצר"),
                DEFAULTS,
                CREATED);
    }

    private static PhoneNumber phoneOf(int n) {
        return PhoneNumber.ofStored("+97252%07d".formatted(7_000_000 + n));
    }

    /** The customer's stored location and flags, read inside a transaction of their own. */
    private Stored stored(CustomerId id) {
        return transactions.inTransaction(() -> {
            Customer customer = customers.get(id).orElseThrow();
            return new Stored(customer.location(), Set.copyOf(customer.flags()));
        });
    }

    /** The outcome and error code of each audit record that names the customer. */
    private List<String> recordedOutcomesNaming(CustomerId customer) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'CUSTOMER' AND n.record_id = ?
                        """).param(customer.value()).query(String.class).list();
    }

    /** One string of an answer's JSON body. */
    private static String read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** What the call leaves stored. */
    private record Stored(Location location, Set<AddressFlag> flags) {}
}
