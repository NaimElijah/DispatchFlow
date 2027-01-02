package com.dispatchflow.orders.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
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
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The customer operations of the generated {@code OrdersCustomersApi} — registering a customer,
 * searching and listing customers, finding likely duplicates, listing the flagged customers,
 * reading the geocoding backlog and placing a customer's location by hand — as the stand-in
 * Dispatcher, against PostgreSQL and the committed Be'er Sheva boundary: the contract's validation,
 * the statuses and headers, and what the calls store or answer.
 *
 * <p>The database is shared, so a test that needs customers of its own stores them under {@link
 * #KEY_PREFIX} or with a search token it alone carries. The backlog tests also clear the geocoding
 * outbox and the day's lookup tries. The flagged list holds other tests' flagged customers too, so
 * a listing test reads only its own out of it.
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

    /** The {@code Accept} the apps' shared client sends by default (ADR-160 decision 4). */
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
        CustomerId customer = saveFlaggedCustomer(1);

        MvcTestResult result =
                putLocation(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"1\"");
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(storedLocationAndFlags(customer))
                .isEqualTo(new Stored(new Location.HandPlaced(BEER_SHEVA), Set.of()));
    }

    @Test
    void GivenTheCurrentVersion_WhenPuttingTheLocation_ThenItsSuccessIsRecorded() {
        CustomerId customer = saveFlaggedCustomer(2);

        putLocation(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(recordedOutcomesNaming(customer)).containsExactly("SUCCEEDED");
    }

    @Test
    void GivenTheReturnedETag_WhenPuttingTheLocationAgain_Then204WithTheNextETag() {
        CustomerId customer = saveFlaggedCustomer(7);
        MvcTestResult first =
                putLocation(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());
        String returned = first.getResponse().getHeader(HttpHeaders.ETAG);

        MvcTestResult second = putLocation(
                customer.value().toString(), returned, ALSO_BEER_SHEVA.latitude(), ALSO_BEER_SHEVA.longitude());

        // The returned tag is the stored version, so the next change it guards goes through.
        assertThat(second).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(second).headers().hasValue(HttpHeaders.ETAG, "\"2\"");
        assertThat(storedLocationAndFlags(customer).location()).isEqualTo(new Location.HandPlaced(ALSO_BEER_SHEVA));
    }

    @Test
    void GivenAnOlderIfMatch_WhenPuttingTheLocation_Then412StaleVersionAndTheRaceIsRecorded() {
        CustomerId customer = saveFlaggedCustomer(3);
        putLocation(customer.value().toString(), "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        MvcTestResult result = putLocation(
                customer.value().toString(), "\"0\"", ALSO_BEER_SHEVA.latitude(), ALSO_BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(read(result, "$.code")).isEqualTo("STALE_VERSION");
        assertThat(read(result, "$.params.kind")).isEqualTo("Customer");
        assertThat(read(result, "$.params.id")).isEqualTo(customer.value().toString());
        // The first placing stands: the lost update the version guards against (BR-76).
        assertThat(storedLocationAndFlags(customer).location()).isEqualTo(new Location.HandPlaced(BEER_SHEVA));
        // The race's one refused record names the customer whose version moved (NFR-93, ADR-162).
        assertThat(recordedOutcomesNaming(customer)).containsExactly("SUCCEEDED", "REFUSED STALE_VERSION");
    }

    @Test
    void GivenALatitudeOf91_WhenPuttingTheLocation_Then400TooLarge() {
        CustomerId customer = saveFlaggedCustomer(4);

        MvcTestResult result = putLocation(customer.value().toString(), "\"0\"", 91, BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_LARGE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/latitude");
        assertThat(storedLocationAndFlags(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @ParameterizedTest
    @CsvSource({
        "11, -91, 34.7965, TOO_SMALL, /latitude",
        "12, 31.2433, 181, TOO_LARGE, /longitude",
        "13, 31.2433, -181, TOO_SMALL, /longitude"
    })
    void GivenAPointOffTheGlobe_WhenPuttingTheLocation_Then400WithItsRangeItem(
            int n, double latitude, double longitude, String code, String pointer) {
        CustomerId customer = saveFlaggedCustomer(n);

        MvcTestResult result = putLocation(customer.value().toString(), "\"0\"", latitude, longitude);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo(code);
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo(pointer);
        assertThat(storedLocationAndFlags(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @Test
    void GivenTheGlobesCorner_WhenPuttingTheLocation_Then422OutsideServiceArea() {
        CustomerId customer = saveFlaggedCustomer(14);

        MvcTestResult result = putLocation(customer.value().toString(), "\"0\"", 90, 180);

        // Both values pass the contract's ranges, so only the service area refuses the point.
        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("OUTSIDE_SERVICE_AREA");
    }

    @Test
    void GivenARetiredCustomer_WhenPuttingTheLocation_Then422CustomerRetired() {
        CustomerId customer = saveFlaggedCustomer(15, true);

        MvcTestResult result =
                putLocation(customer.value().toString(), "\"1\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo("CUSTOMER_RETIRED");
        assertThat(read(result, "$.params.customer")).isEqualTo(customer.value().toString());
        assertThat(recordedOutcomesNaming(customer)).containsExactly("REFUSED CUSTOMER_RETIRED");
    }

    @Test
    void GivenAPointOutsideTheServiceArea_WhenPuttingTheLocation_Then422OutsideServiceAreaAndItsRefusalIsRecorded() {
        CustomerId customer = saveFlaggedCustomer(5);

        MvcTestResult result =
                putLocation(customer.value().toString(), "\"0\"", TEL_AVIV.latitude(), TEL_AVIV.longitude());

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("OUTSIDE_SERVICE_AREA");
        assertThat(recordedOutcomesNaming(customer)).containsExactly("REFUSED OUTSIDE_SERVICE_AREA");
        assertThat(storedLocationAndFlags(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @Test
    void GivenNoSuchCustomer_WhenPuttingTheLocation_Then404NotFound() {
        MvcTestResult result = putLocation(NO_CUSTOMER, "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(read(result, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(read(result, "$.params.kind")).isEqualTo("Customer");
        assertThat(read(result, "$.params.id")).isEqualTo(NO_CUSTOMER);
    }

    @Test
    void GivenNoIfMatch_WhenPuttingTheLocation_Then400MissingParameter() {
        CustomerId customer = saveFlaggedCustomer(6);

        MvcTestResult result = mvc.put()
                .uri("/api/v1/customers/{customerId}/location", customer.value())
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(locationBody(BEER_SHEVA.latitude(), BEER_SHEVA.longitude()))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(read(result, "$.errors[0].parameter.name")).isEqualTo(HttpHeaders.IF_MATCH);
    }

    @Test
    void GivenACustomerGeocodingFoundNothingFor_WhenListingTheFlagged_Then200WithItsFlagAndETagButNoLocation() {
        CustomerId customer = saveFlaggedCustomer(21);

        MvcTestResult result = listFlagged();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        Map<String, Object> listed = listedEntryOf(result, customer);
        assertThat(listed)
                .containsEntry("name", "Customer 21")
                .containsEntry("address", "רגר 21, באר שבע")
                .containsEntry("flags", List.of("NO_MATCH"))
                .containsEntry("etag", "\"0\"")
                .doesNotContainKey("location");
    }

    @Test
    void GivenACustomerGeocodedOutsideTheArea_WhenListingTheFlagged_ThenItCarriesItsPointAndBothFlags() {
        CustomerId customer = saveCustomerGeocodedOutsideArea(22);

        Map<String, Object> listed = listedEntryOf(listFlagged(), customer);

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

        Map<String, Object> listed = listedEntryOf(listFlagged(), customer.id());

        assertThat(listed).containsEntry("flags", List.of("CREATED_BY_IMPORT")).doesNotContainKey("location");
    }

    @Test
    void
            GivenACustomerGeocodedAmbiguouslyFarFromARoad_WhenListingTheFlagged_ThenItCarriesAmbiguousMatchAndFarFromRoad() {
        int n = 26;
        Customer customer = unsavedCustomer(n);
        customer.recordGeocode(
                new GeocodeResult.Found(
                        NormalizedAddress.of(addressOf(n)),
                        CustomerBuilder.INSIDE,
                        MatchQuality.AMBIGUOUS,
                        Customer.FAR_FROM_ROAD_METRES + 1),
                CustomerBuilder.AREA);
        transactions.inTransaction(() -> customers.add(customer));

        Map<String, Object> listed = listedEntryOf(listFlagged(), customer.id());

        assertThat(listed.get("flags"))
                .asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly("AMBIGUOUS_MATCH", "FAR_FROM_ROAD");
    }

    @Test
    void GivenTheListedETag_WhenPuttingTheLocation_Then204AndTheCustomerLeavesTheList() {
        CustomerId customer = saveFlaggedCustomer(23);
        String listedETag = (String) listedEntryOf(listFlagged(), customer).get("etag");

        MvcTestResult placed =
                putLocation(customer.value().toString(), listedETag, BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        // The place-location screen sends back the list's tag. A hand-placed location has no flag.
        assertThat(placed).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(listedEntriesOf(listFlagged(), customer)).isEmpty();
    }

    @Test
    void GivenARegeocodedCustomer_WhenListingTheFlagged_ThenItsETagIsOneAndPlacingWithItSucceeds() {
        int n = 27;
        CustomerId customer = saveFlaggedCustomer(n);
        // A second answer moves the version, as the geocoding job's save does after a registration.
        transactions.inTransaction(() -> {
            Customer stored = customers.find(customer).orElseThrow();
            stored.recordGeocode(
                    new GeocodeResult.Found(
                            NormalizedAddress.of(addressOf(n)), CustomerBuilder.INSIDE, MatchQuality.PARTIAL, 12.5),
                    CustomerBuilder.AREA);
            customers.save(stored);
        });
        String listedETag = (String) listedEntryOf(listFlagged(), customer).get("etag");

        MvcTestResult placed =
                putLocation(customer.value().toString(), listedETag, BEER_SHEVA.latitude(), BEER_SHEVA.longitude());

        assertThat(listedETag).isEqualTo("\"1\"");
        assertThat(placed).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(placed).headers().hasValue(HttpHeaders.ETAG, "\"2\"");
    }

    @Test
    void GivenARetiredFlaggedCustomer_WhenListingTheFlagged_ThenItIsLeftOut() {
        CustomerId customer = saveFlaggedCustomer(24, true);

        assertThat(listedEntriesOf(listFlagged(), customer)).isEmpty();
    }

    @Test
    void GivenACustomerJustRegistered_WhenReadingTheGeocodingBacklog_Then200WithItsLookupWaiting() {
        emptyTheGeocodingOutbox();
        postCustomer(registerBody("QXBACKLOG חנות", "03-555-0396", "רחוב 9, תל אביב"));

        MvcTestResult result = getGeocodingBacklog();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(result).bodyJson().isStrictlyEqualTo("{\"waiting\":1,\"capReached\":false}");
    }

    @Test
    void GivenTodaysLookupsUsedUp_WhenReadingTheGeocodingBacklog_ThenCapReachedIsTrue() {
        emptyTheGeocodingOutbox();
        owner.sql("INSERT INTO orders.geocode_tries (day, tried) VALUES (?, ?)")
                .param(SettableClock.startDay())
                .param(GeocodeRequests.DAILY_LOOKUPS)
                .update();

        try {
            assertThat(getGeocodingBacklog()).bodyJson().isStrictlyEqualTo("{\"waiting\":0,\"capReached\":true}");
        } finally {
            // Left at the cap, the day would stop another test's geocoding run.
            emptyTheGeocodingOutbox();
        }
    }

    @Test
    void GivenAnInvalidPhone_WhenRegisterCustomer_ThenInvalidPhoneNumberAndNoCustomerStored() {
        MvcTestResult result = postCustomer(registerBody("QXBADPHONE חנות", "not-a-phone", "רחוב 9, תל אביב"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_PHONE_NUMBER");
        // The refused registration stored no customer, but its refusal is recorded (ADR-149).
        assertThat(readList(searchCustomers("QXBADPHONE", 50), "$.customers[*].customerId"))
                .isEmpty();
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED INVALID_PHONE_NUMBER");
    }

    @Test
    void GivenAServiceTimeWithNoWindow_WhenRegisterCustomer_ThenTheBodyIsRefused() {
        String body = "{\"name\":\"QXNOWIN חנות\",\"phone\":\"+972521230000\","
                + "\"address\":\"רחוב 9, תל אביב\",\"defaults\":{\"serviceTimeMinutes\":10}}";

        MvcTestResult result = postCustomer(body);

        // The defaults carry a window, so a service time without one is a malformed body (400).
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("REQUIRED");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/defaults/window");
    }

    @Test
    void GivenADefaultServiceTimeOf1440Minutes_WhenRegisterCustomer_Then201() {
        assertThat(postCustomer(bodyWithDefaultServiceTime("052-765-4343", 1440)))
                .hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @ValueSource(ints = {1441, Integer.MAX_VALUE})
    void GivenADefaultServiceTimeOver1440Minutes_WhenRegisterCustomer_Then400AtTheServiceTime(int minutes) {
        MvcTestResult result = postCustomer(bodyWithDefaultServiceTime("052-765-4344", minutes));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_LARGE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/defaults/serviceTimeMinutes");
    }

    @Test
    void GivenANumberAsTheName_WhenRegisterCustomer_Then400AtTheNameAndNoCustomerStored() {
        MvcTestResult result =
                postCustomer("{\"name\":438438,\"phone\":\"052-765-4350\",\"address\":\"רחוב 9, תל אביב\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_TYPE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/name");
        assertThat(readList(searchCustomers("438438", 50), "$.customers[*].customerId"))
                .isEmpty();
    }

    /** Jackson reads each as a number that isn't finite, and the contract's range refuses it (ADR-212). */
    @ParameterizedTest
    @ValueSource(strings = {"\"NaN\"", "\"Infinity\"", "\"-Infinity\"", "1e400"})
    void GivenALatitudeThatIsNoFiniteNumber_WhenPuttingTheLocation_Then400AtTheLatitude(String latitude) {
        MvcTestResult result = mvc.put()
                .uri("/api/v1/customers/{customerId}/location", NO_CUSTOMER)
                .header(HttpHeaders.IF_MATCH, "\"0\"")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"latitude\":" + latitude + ",\"longitude\":34.7965}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_REQUEST");
        assertThat(Set.copyOf(readList(result, "$.errors[*].pointer"))).containsExactly("/latitude");
        assertThat(readList(result, "$.errors[*].code")).isNotEmpty().isSubsetOf("TOO_SMALL", "TOO_LARGE");
    }

    /** Proxies log URLs, so what the dispatcher typed never goes in one (ADR-223). */
    @Test
    void GivenTheTextInTheUrl_WhenSearched_ThenNoOperationReadsIt() {
        MvcTestResult onTheCustomers = mvc.get()
                .uri("/api/v1/customers?text={text}&limit={limit}", "QXINTHEURL", 50)
                .exchange();
        MvcTestResult onTheSearch = mvc.post()
                .uri("/api/v1/customers/search?text={text}&limit={limit}", "QXINTHEURL", 50)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .exchange();

        // GET /customers is the list, which reads only an offset and a limit from the URL:
        // the text is no parameter of it, so the call is refused for the offset it lacks.
        assertThat(onTheCustomers).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(onTheCustomers, "$.errors[0].code")).isEqualTo("MISSING_PARAMETER");
        assertThat(read(onTheCustomers, "$.errors[0].parameter.name")).isEqualTo("offset");
        assertThat(onTheSearch).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(readList(onTheSearch, "$.errors[*].pointer")).containsExactlyInAnyOrder("/text", "/limit");
        assertThat(Set.copyOf(readList(onTheSearch, "$.errors[*].code"))).containsExactly("REQUIRED");
    }

    /** The search is a {@code POST} that only reads, and reads are not audited (NFR-23, ADR-223). */
    @Test
    void GivenASearchTheContractRefuses_WhenSearched_ThenNoAuditRecordIsWritten() {
        MvcTestResult result = searchCustomers("QXUNAUDITED", 51);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(recordedOutcomes(traceIdOf(result))).isEmpty();
    }

    @Test
    void GivenAPropertyTheContractLacks_WhenSearched_Then400AtTheProperty() {
        MvcTestResult result = postSearch("{\"text\":\"QXEXTRA\",\"limit\":10,\"retired\":false}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("UNKNOWN_PROPERTY");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/retired");
    }

    @Test
    void GivenANegativeLimit_WhenSearched_ThenTheContractsRangeRefusesIt() {
        MvcTestResult result = searchCustomers("QXLIMIT", -5);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_SMALL");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/limit");
    }

    @Test
    void GivenALimitOf51_WhenSearched_ThenTheContractRefusesIt() {
        MvcTestResult result = searchCustomers("חנות", 51);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("TOO_LARGE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/limit");
    }

    @Test
    void GivenAnAddressWrittenInFull_WhenSearchedWithItsAbbreviation_ThenTheCustomerIsFound() {
        MvcTestResult registered =
                postCustomer(registerBody("QXFULLADDR חנות", "052-765-4322", "רחוב QXFULLADDR 7, תל אביב"));
        assertThat(registered).hasStatus(HttpStatus.CREATED);
        String id = read(registered, "$.customerId");

        // Stored in full "רחוב", searched by its abbreviation "רח'": the normalized form they share.
        MvcTestResult found = searchCustomers("רח' QXFULLADDR", 50);

        assertThat(found).hasStatus(HttpStatus.OK);
        assertThat(found).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(found).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(readList(found, "$.customers[*].customerId")).containsExactly(id);
    }

    @Test
    void GivenANulInTheText_WhenSearched_Then400() {
        // Escaped as JSON writes it, since a raw NUL would make the whole body unreadable.
        MvcTestResult result = postSearch("{\"text\":\"QX\\u0000NUL\",\"limit\":50}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/text");
    }

    @Test
    void GivenABlankName_WhenRegisterCustomer_Then422BlankContactName() {
        MvcTestResult result = postCustomer(registerBody("   ", "052-765-4330", "רחוב 9, תל אביב"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(result, "$.code")).isEqualTo("BLANK_CONTACT_NAME");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED BLANK_CONTACT_NAME");
    }

    @Test
    void GivenAWindowThatEndsBeforeItStarts_WhenRegisterCustomer_Then422InvalidDailyWindow() {
        String body = "{\"name\":\"QXWINDOW חנות\",\"phone\":\"052-765-4331\",\"address\":\"רחוב 9, תל אביב\","
                + "\"defaults\":{\"window\":{\"start\":\"18:00\",\"end\":\"08:00\"}}}";

        MvcTestResult result = postCustomer(body);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(read(result, "$.code")).isEqualTo("INVALID_DAILY_WINDOW");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED INVALID_DAILY_WINDOW");
    }

    @Test
    void GivenAFormWithDefaultsAndANote_WhenRegisterCustomer_Then201WithLocationAndETagAndTheStoredCustomer() {
        String body = "{\"name\":\"QXFULL חנות\",\"phone\":\"052-765-4321\",\"address\":\"רחוב אלנבי 1, תל אביב\","
                + "\"note\":\"קוד בניין 1234\","
                + "\"defaults\":{\"window\":{\"start\":\"08:00\",\"end\":\"20:00\"},\"serviceTimeMinutes\":10}}";

        MvcTestResult registered = postCustomer(body);

        assertThat(registered).hasStatus(HttpStatus.CREATED);
        assertThat(registered).hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        String id = read(registered, "$.customerId");
        assertThat(registered).headers().hasValue(HttpHeaders.LOCATION, "/api/v1/customers/" + id);
        assertThat(registered).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(registered).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        CustomerId customer = CustomerId.of(UUID.fromString(id));
        assertThat(recordedOutcomesNaming(customer)).containsExactly("SUCCEEDED");
        transactions.inTransaction(() -> {
            Customer stored = customers.find(customer).orElseThrow();
            // The typed "052-765-4321" is stored in E.164.
            assertThat(stored.phone().orElseThrow().e164()).isEqualTo("+972527654321");
            // The form's window and a 10-minute service time of 600 seconds, not the company's.
            assertThat(stored.orderDefaults())
                    .isEqualTo(new OrderDefaults(
                            DailyWindow.of(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                            Optional.of(ServiceTime.ofSeconds(600))));
            assertThat(stored.note()).contains(DriverNote.of("קוד בניין 1234").orElseThrow());
        });

        // The 201's entity tag is usable: it guards the next change through.
        MvcTestResult located = putLocation(id, "\"0\"", BEER_SHEVA.latitude(), BEER_SHEVA.longitude());
        assertThat(located).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void GivenANameWithABidiCharacter_WhenRegisterCustomer_Then422ForbiddenCharactersAndItsRefusalIsRecorded() {
        // U+202E (right-to-left override) passes the contract but the name refuses it (ADR-111).
        MvcTestResult result = postCustomer(registerBody("QXBIDI\u202E חנות", "052-765-4341", "רחוב 9, תל אביב"));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo("TEXT_HAS_FORBIDDEN_CHARACTERS");
        assertThat(read(result, "$.params.kind")).isEqualTo("NAME");
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED TEXT_HAS_FORBIDDEN_CHARACTERS");
    }

    /**
     * The contract refuses a property it doesn't declare, so a name that comes back is one the form can
     * find its field by.
     */
    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("refusedCustomerFields")
    void GivenARefusedTextOrPhone_WhenRegisterCustomer_Then422NamesItsField(
            String field, String code, String refused, Map<String, Object> paramsOfTheRule) {
        Map<String, String> form =
                new HashMap<>(Map.of("name", "QXFIELD חנות", "phone", "052-765-4342", "address", "רחוב 9, תל אביב"));
        form.put(field, refused);

        MvcTestResult result = postCustomer(jsonOf(form));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(read(result, "$.code")).isEqualTo(code);
        Map<String, Object> expected = new HashMap<>(paramsOfTheRule);
        expected.put("field", field);
        assertThat(paramsOf(result)).isEqualTo(expected);
        assertThat(recordedOutcomes(traceIdOf(result))).containsExactly("REFUSED " + code);
    }

    static Stream<Arguments> refusedCustomerFields() {
        String forbidden = "QX\u202Eחנות";
        return Stream.of(
                Arguments.of("name", "TEXT_HAS_FORBIDDEN_CHARACTERS", forbidden, Map.of("kind", "NAME")),
                Arguments.of("address", "TEXT_HAS_FORBIDDEN_CHARACTERS", forbidden, Map.of("kind", "ADDRESS")),
                Arguments.of("note", "TEXT_HAS_FORBIDDEN_CHARACTERS", forbidden, Map.of("kind", "NOTE")),
                Arguments.of("name", "TEXT_TOO_LONG", "א".repeat(101), Map.of("kind", "NAME", "maxLength", 100)),
                Arguments.of("address", "TEXT_TOO_LONG", "א".repeat(201), Map.of("kind", "ADDRESS", "maxLength", 200)),
                Arguments.of("note", "TEXT_TOO_LONG", "א".repeat(501), Map.of("kind", "NOTE", "maxLength", 500)),
                Arguments.of("phone", "INVALID_PHONE_NUMBER", "not-a-phone", Map.of()),
                Arguments.of("name", "BLANK_CONTACT_NAME", " ", Map.of()),
                Arguments.of("address", "BLANK_ADDRESS", " ", Map.of()));
    }

    @Test
    void GivenATextOfOnlyAsciiSpaces_WhenSearched_Then400() {
        MvcTestResult result = searchCustomers("   ", 50);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/text");
    }

    @Test
    void GivenATextOf201Characters_WhenSearched_Then400AtTheText() {
        MvcTestResult result = searchCustomers("א".repeat(201), 50);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("WRONG_SIZE");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/text");
    }

    @Test
    void GivenARetiredCustomer_WhenSearchedByName_ThenTheAnswerShowsItRetiredAndWhole() {
        CustomerId customer = saveFlaggedCustomer(16, true);

        MvcTestResult found = searchCustomers("Customer 16", 50);

        assertThat(found).hasStatus(HttpStatus.OK);
        assertThat(readList(found, "$.customers[*].customerId"))
                .containsExactly(customer.value().toString());
        assertThat(read(found, "$.customers[0].name")).isEqualTo("Customer 16");
        assertThat(read(found, "$.customers[0].phone")).isEqualTo("+972527000016");
        assertThat(read(found, "$.customers[0].address")).contains("רגר 16");
        assertThat(readBoolean(found, "$.customers[0].retired")).isTrue();
    }

    @Test
    void GivenATextWithSpacesAroundIt_WhenSearched_ThenItIsStrippedAndFindsTheCustomer() {
        MvcTestResult registered = postCustomer(registerBody("חנות QXTRIM", "052-765-4342", "רחוב 9, תל אביב"));
        assertThat(registered).hasStatus(HttpStatus.CREATED);
        String id = read(registered, "$.customerId");

        // The spaces around the token are stripped, so the search still finds the customer.
        MvcTestResult found = searchCustomers(" QXTRIM ", 50);

        assertThat(found).hasStatus(HttpStatus.OK);
        assertThat(readList(found, "$.customers[*].customerId")).containsExactly(id);
    }

    @Test
    void GivenAnActiveCustomerWithThePhone_WhenChecked_ThenItIsAnswered() {
        CustomerId stored = saveDuplicateCandidate(931, "QXDUP Phone", "+972500009131", "רחוב QXDUP 31, דימונה", false);

        // The phone is typed in its national form, so only its E.164 form can match it.
        MvcTestResult result = findLikelyDuplicates("050-000-9131", "רחוב QXDUP 99, ערד");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(readList(result, "$.duplicates[*].customer.customerId"))
                .containsExactly(stored.value().toString());
        assertThat(read(result, "$.duplicates[0].customer.name")).isEqualTo("QXDUP Phone");
        assertThat(readBoolean(result, "$.duplicates[0].samePhone")).isTrue();
        assertThat(readBoolean(result, "$.duplicates[0].sameAddress")).isFalse();
    }

    @Test
    void GivenAnActiveCustomerAtTheAddress_WhenChecked_ThenItIsAnswered() {
        CustomerId stored =
                saveDuplicateCandidate(932, "QXDUP Address", "+972500009132", "רח' QXDUP 32, דימונה", false);

        // The abbreviation and the punctuation differ, but the normalized addresses are equal (FR-398).
        MvcTestResult result = findLikelyDuplicates("050-000-9932", "רחוב  QXDUP 32 / דימונה");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(readList(result, "$.duplicates[*].customer.customerId"))
                .containsExactly(stored.value().toString());
        assertThat(readBoolean(result, "$.duplicates[0].samePhone")).isFalse();
        assertThat(readBoolean(result, "$.duplicates[0].sameAddress")).isTrue();
    }

    @Test
    void GivenTwoCustomersSharingOneEach_WhenChecked_ThenBothComeByName() {
        CustomerId byAddress =
                saveDuplicateCandidate(933, "QXDUP Bet", "+972500009133", "רחוב QXDUP 33, דימונה", false);
        CustomerId byPhone = saveDuplicateCandidate(934, "QXDUP Alef", "+972500009134", "רחוב QXDUP 34, דימונה", false);

        MvcTestResult result = findLikelyDuplicates("+972500009134", "רחוב QXDUP 33, דימונה");

        assertThat(readList(result, "$.duplicates[*].customer.customerId"))
                .containsExactly(byPhone.value().toString(), byAddress.value().toString());
    }

    @Test
    void GivenOnlyARetiredCustomerWithThePhone_WhenChecked_ThenNoneIsAnswered() {
        saveDuplicateCandidate(935, "QXDUP Retired", "+972500009135", "רחוב QXDUP 35, דימונה", true);

        MvcTestResult result = findLikelyDuplicates("050-000-9135", "רחוב QXDUP 35, דימונה");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(readList(result, "$.duplicates[*]")).isEmpty();
    }

    @Test
    void GivenNoMatch_WhenChecked_ThenTheListIsEmpty() {
        MvcTestResult result = findLikelyDuplicates("050-000-9136", "רחוב QXDUP 36, דימונה");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(readList(result, "$.duplicates[*]")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                "phone | not-a-phone | רחוב QXDUP 37, דימונה | INVALID_PHONE_NUMBER",
                "address | 050-000-9137 | ' , ' | BLANK_ADDRESS"
            })
    void GivenAValueTheSaveWouldRefuse_WhenChecked_Then422OnItsFieldAndNoAuditRecord(
            String field, String phone, String address, String code) {
        MvcTestResult result = findLikelyDuplicates(phone, address);

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(read(result, "$.code")).isEqualTo(code);
        assertThat(read(result, "$.params.field")).isEqualTo(field);
        // It only reads, so even its refusal leaves no audit record (@ReadsOnly, NFR-23).
        assertThat(recordedOutcomes(traceIdOf(result))).isEmpty();
    }

    @Test
    void GivenAPropertyTheContractLacks_WhenChecked_Then400() {
        MvcTestResult result =
                postLikelyDuplicates("{\"phone\":\"050-000-9138\",\"address\":\"רחוב QXDUP 38\",\"name\":\"QXDUP\"}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(result, "$.errors[0].code")).isEqualTo("UNKNOWN_PROPERTY");
        assertThat(read(result, "$.errors[0].pointer")).isEqualTo("/name");
    }

    private MvcTestResult findLikelyDuplicates(String phone, String address) {
        return postLikelyDuplicates("{\"phone\":\"" + phone + "\",\"address\":\"" + address + "\"}");
    }

    private MvcTestResult postLikelyDuplicates(String body) {
        return mvc.post()
                .uri("/api/v1/customers/likely-duplicates")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    /**
     * Stores customer {@code n} with its own name, phone and address, retired a minute after it was
     * created if asked, so no other test's customer shares its phone or address.
     */
    private CustomerId saveDuplicateCandidate(int n, String name, String phone, String address, boolean retired) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of(name),
                PhoneNumber.ofStored(phone),
                Address.of(address),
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

    @Test
    void GivenThreeCustomers_WhenListed_ThenTheyComeByNameWithRetiredOnesAndWithoutAnonymizedOnes() {
        // By ID and in the order they are stored, the names run backwards: the order is the query's.
        CustomerId retired = saveNamedCustomer(901, "QXLIST Bet", CustomerEnd.RETIRED);
        CustomerId anonymized = saveNamedCustomer(902, "QXLIST Gimel", CustomerEnd.ANONYMIZED);
        CustomerId active = saveNamedCustomer(903, "QXLIST Alef", CustomerEnd.NONE);

        // Every IT shares the database, so the list holds other customers too: read every page, and
        // look for these three among them by ID, since an anonymized one has no name to look for.
        Set<String> stored = Set.of(
                active.value().toString(),
                retired.value().toString(),
                anonymized.value().toString());
        List<Map<String, Object>> listed = everyListedCustomer().stream()
                .filter(entry -> stored.contains(String.valueOf(entry.get("customerId"))))
                .toList();

        assertThat(listed)
                .extracting(entry -> entry.get("customerId"))
                .containsExactly(active.value().toString(), retired.value().toString());
        assertThat(listed).extracting(entry -> entry.get("retired")).containsExactly(false, true);
        assertThat(listed.getFirst())
                .containsEntry("phone", "+972527000903")
                .containsEntry("address", "רגר 903, באר שבע");
    }

    @Test
    void GivenMoreCustomersThanThePage_WhenTheFirstPageIsListed_Then200WithMoreAndNoStore() {
        saveNamedCustomer(904, "QXPAGE Dalet", CustomerEnd.NONE);
        saveNamedCustomer(905, "QXPAGE He", CustomerEnd.NONE);

        MvcTestResult page = listCustomers(0, 1);

        assertThat(page).hasStatus(HttpStatus.OK);
        assertThat(page).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(readList(page, "$.customers[*].customerId")).hasSize(1);
        assertThat(readBoolean(page, "$.more")).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "0, 51, limit, TOO_LARGE",
        "0, 0, limit, TOO_SMALL",
        "-1, 10, offset, TOO_SMALL",
        "100001, 10, offset, TOO_LARGE"
    })
    void GivenAPageTheContractRefuses_WhenListed_Then400AtItsParameter(
            int offset, int limit, String parameter, String code) {
        MvcTestResult refused = listCustomers(offset, limit);

        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(refused, "$.errors[0].code")).isEqualTo(code);
        assertThat(read(refused, "$.errors[0].parameter.name")).isEqualTo(parameter);
        assertThat(read(refused, "$.errors[0].parameter.in")).isEqualTo("query");
    }

    @Test
    void GivenAnOffsetWithAPlusSign_WhenListed_Then400WrongTypeAtTheOffset() {
        MvcTestResult refused = mvc.get()
                .uri("/api/v1/customers?offset=%2B1&limit=10")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();

        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(read(refused, "$.errors[0].code")).isEqualTo("WRONG_TYPE");
        assertThat(read(refused, "$.errors[0].parameter.name")).isEqualTo("offset");
    }

    private MvcTestResult postCustomer(String body) {
        return mvc.post()
                .uri("/api/v1/customers")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult listCustomers(int offset, int limit) {
        return mvc.get()
                .uri("/api/v1/customers?offset={offset}&limit={limit}", offset, limit)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    /** Every customer the list answers, page after page, until one says no more follow. */
    private List<Map<String, Object>> everyListedCustomer() {
        List<Map<String, Object>> listed = new ArrayList<>();
        boolean more = true;
        while (more) {
            MvcTestResult page = listCustomers(listed.size(), CustomerQueries.MAX_LIST_PAGE);
            assertThat(page).hasStatus(HttpStatus.OK);
            List<Map<String, Object>> customers = readEntries(page, "$.customers[*]");
            listed.addAll(customers);
            more = readBoolean(page, "$.more");
            // A page that says more follow is full, so the loop always moves on.
            assertThat(!more || customers.size() == CustomerQueries.MAX_LIST_PAGE)
                    .isTrue();
        }
        return listed;
    }

    private MvcTestResult searchCustomers(String text, int limit) {
        return postSearch("{\"text\":\"" + text + "\",\"limit\":" + limit + "}");
    }

    private MvcTestResult postSearch(String body) {
        return mvc.post()
                .uri("/api/v1/customers/search")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static String registerBody(String name, String phone, String address) {
        return "{\"name\":\"" + name + "\",\"phone\":\"" + phone + "\",\"address\":\"" + address + "\"}";
    }

    private static String bodyWithDefaultServiceTime(String phone, int minutes) {
        return "{\"name\":\"QXDAY חנות\",\"phone\":\"" + phone + "\",\"address\":\"רחוב 9, תל אביב\",\"defaults\":"
                + "{\"window\":{\"start\":\"08:00\",\"end\":\"20:00\"},\"serviceTimeMinutes\":" + minutes + "}}";
    }

    /** A form of texts alone, as a JSON object. */
    private static String jsonOf(Map<String, String> form) {
        return form.entrySet().stream()
                .map(entry -> "\"" + entry.getKey() + "\":\"" + entry.getValue() + "\"")
                .collect(Collectors.joining(",", "{", "}"));
    }

    /** The outbox and the day's tries are every customer's, so a backlog test starts with neither. */
    private void emptyTheGeocodingOutbox() {
        owner.sql("DELETE FROM orders.geocode_request").update();
        owner.sql("DELETE FROM orders.geocode_tries").update();
    }

    private MvcTestResult getGeocodingBacklog() {
        return mvc.get()
                .uri("/api/v1/customers/geocoding-backlog")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    private MvcTestResult listFlagged() {
        return mvc.get()
                .uri("/api/v1/customers/flagged")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    /** The one entry of the list that is the customer's, refused unless there is exactly one. */
    private static Map<String, Object> listedEntryOf(MvcTestResult result, CustomerId customer) {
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

    /**
     * Sends the apps' {@code Accept}, as the test of the first operation with no success body must
     * (ADR-160 decision 4).
     */
    private MvcTestResult putLocation(String customer, String ifMatch, double latitude, double longitude) {
        return mvc.put()
                .uri("/api/v1/customers/{customerId}/location", customer)
                .header(HttpHeaders.IF_MATCH, ifMatch)
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .contentType(MediaType.APPLICATION_JSON)
                .content(locationBody(latitude, longitude))
                .exchange();
    }

    private static String locationBody(double latitude, double longitude) {
        return "{\"latitude\":" + latitude + ",\"longitude\":" + longitude + "}";
    }

    /** Registers a customer and records that geocoding found nothing for it, at version 0. */
    private CustomerId saveFlaggedCustomer(int n) {
        return saveFlaggedCustomer(n, false);
    }

    /**
     * Registers a customer, records that geocoding found nothing for it and stores it. If asked, it
     * then retires the customer in a second transaction, which makes its version 1.
     */
    private CustomerId saveFlaggedCustomer(int n, boolean retired) {
        Customer customer = unsavedCustomer(n);
        customer.recordGeocode(new GeocodeResult.NotFound(NormalizedAddress.of(addressOf(n))), CustomerBuilder.AREA);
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

    /**
     * Registers a customer and records that geocoding placed it only partly, outside the geocoding's
     * test area, so it carries two flags and a point, at version 0.
     */
    private CustomerId saveCustomerGeocodedOutsideArea(int n) {
        Customer customer = unsavedCustomer(n);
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

    /** How a customer stored for the list ends: still active, retired, or anonymized. */
    private enum CustomerEnd {
        NONE,
        RETIRED,
        ANONYMIZED
    }

    /**
     * Stores customer {@code n} under a name of its own, then retires or anonymizes it if asked. It is
     * anonymized past its retention, a year and more after it was created with no order.
     */
    private CustomerId saveNamedCustomer(int n, String name, CustomerEnd end) {
        Customer customer = Customer.register(
                CustomerId.of(new UUID(KEY_PREFIX, n)),
                ContactName.of(name),
                phoneOf(n),
                addressOf(n),
                DriverNote.of("הכניסה מהחצר"),
                DEFAULTS,
                CREATED);
        transactions.inTransaction(() -> customers.add(customer));
        if (end != CustomerEnd.NONE) {
            transactions.inTransaction(() -> {
                Customer stored = customers.find(customer.id()).orElseThrow();
                if (end == CustomerEnd.RETIRED) {
                    stored.retire(InUse.NONE, CREATED.plusSeconds(60));
                } else {
                    stored.anonymize(Optional.empty(), CREATED.plus(Duration.ofDays(400)));
                }
                customers.save(stored);
            });
        }
        return customer.id();
    }

    /** Customer {@code n}, registered with no location yet and not stored. */
    private static Customer unsavedCustomer(int n) {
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
    private Stored storedLocationAndFlags(CustomerId id) {
        return transactions.inTransaction(() -> {
            Customer customer = customers.find(id).orElseThrow();
            return new Stored(customer.location(), Set.copyOf(customer.flags()));
        });
    }

    private static String traceIdOf(MvcTestResult result) {
        return read(result, "$.traceId");
    }

    /** The outcome and error code of each audit record of the call, keyed by its trace ID. */
    private List<String> recordedOutcomes(String traceId) {
        return owner.sql("SELECT outcome || ' ' || coalesce(error_code, '') FROM audit.audit_record WHERE trace_id = ?")
                .param(traceId)
                .query(String.class)
                .list();
    }

    /** The outcome and error code of each audit record that names the customer. */
    private List<String> recordedOutcomesNaming(CustomerId customer) {
        return owner.sql("""
                        SELECT trim(r.outcome || ' ' || coalesce(r.error_code, ''))
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'CUSTOMER' AND n.record_id = ?
                        """).param(customer.value()).query(String.class).list();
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

    /** One boolean of an answer's JSON body. */
    private static boolean readBoolean(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** The objects a multi-result JSON path reads from an answer's body, each as a map. */
    private static List<Map<String, Object>> readEntries(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** The strings a multi-result JSON path reads from an answer's body. */
    private static List<String> readList(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    /** What the call leaves stored. */
    private record Stored(Location location, Set<AddressFlag> flags) {}
}
