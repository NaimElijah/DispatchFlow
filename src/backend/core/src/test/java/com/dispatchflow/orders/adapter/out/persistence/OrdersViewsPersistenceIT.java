package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.InUse;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceArea;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link OrdersViews} against a real PostgreSQL (ADR-178 decision 8): what each view reads back of
 * customers written through their commands and their repository.
 *
 * <p>The database is shared and never cleaned, and a view reads every customer. So test {@code n}
 * keys its own customers ({@code customer(n)}), and reads only its own out of a view's answer.
 */
@IntegrationTest
class OrdersViewsPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7669_6577L;
    private static final Instant CREATED =
            LocalDateTime.of(2025, 3, 27, 8, 0).atZone(IsraelDateTime.ZONE).toInstant();
    private static final Instant RETIRED = CREATED.plusSeconds(86_400);
    private static final OrderDefaults DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(9, 0), LocalTime.of(17, 0)), Optional.of(ServiceTime.ofSeconds(300)));

    /** A square around central Tel Aviv: longitudes 34.70 to 34.90, latitudes 32.00 to 32.20. */
    private static final ServiceArea AREA = ServiceArea.of(new GeometryFactory().createPolygon(new Coordinate[] {
        new Coordinate(34.70, 32.00),
        new Coordinate(34.90, 32.00),
        new Coordinate(34.90, 32.20),
        new Coordinate(34.70, 32.20),
        new Coordinate(34.70, 32.00)
    }));

    private static final GeoPoint INSIDE = GeoPoint.of(32.08, 34.78);
    private static final GeoPoint OUTSIDE = GeoPoint.of(31.25, 34.79);

    @Autowired
    private CustomerRepository repository;

    @Autowired
    private OrdersViews views;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    // --- flagged customers (FR-63, FR-149, FR-217)

    @Test
    void GivenAGeocodedCustomerWithTwoFlags_WhenListing_ThenItComesBackOnceWithItsPointQualityFlagsAndVersion() {
        int n = 1;
        added(geocodedOutsideAndPartly(n));

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.customer()).isEqualTo(customer(n));
            assertThat(flagged.name()).isEqualTo(name(n));
            assertThat(flagged.address()).isEqualTo(address(n));
            assertThat(flagged.location()).isEqualTo(new Location.Geocoded(OUTSIDE, MatchQuality.PARTIAL));
            assertThat(flagged.flags()).containsExactly(AddressFlag.PARTIAL_MATCH, AddressFlag.OUTSIDE_SERVICE_AREA);
            assertThat(flagged.version()).isEqualTo(Version.of(0));
        });
    }

    @Test
    void GivenACustomerGeocodingFoundNothingFor_WhenListing_ThenItComesBackWithNoLocationAndNoMatch() {
        int n = 2;
        added(notFound(n));

        assertThat(flaggedAmong(n)).singleElement().satisfies(flagged -> {
            assertThat(flagged.location()).isEqualTo(new Location.Missing());
            assertThat(flagged.flags()).containsExactly(AddressFlag.NO_MATCH);
        });
    }

    @Test
    void GivenACustomerChangedSinceItWasAdded_WhenListing_ThenItCarriesItsCurrentVersion() {
        int n = 3;
        added(notFound(n));
        transactions.inTransaction(() -> {
            Customer customer = repository.get(customer(n)).orElseThrow();
            customer.recordGeocode(
                    new GeocodeResult.Found(NormalizedAddress.of(address(n)), OUTSIDE, MatchQuality.PARTIAL, 12.5),
                    AREA);
            repository.save(customer);
            return customer;
        });

        assertThat(flaggedAmong(n))
                .singleElement()
                .satisfies(flagged -> assertThat(flagged.version()).isEqualTo(Version.of(1)));
    }

    @Test
    void GivenFlaggedCustomers_WhenListing_ThenTheyAreOrderedByName() {
        // "Customer 41" sorts before "Customer 5", so the name's order is not the key's.
        added(notFound(5));
        added(notFound(41));

        assertThat(flaggedAmong(5, 41))
                .extracting(FlaggedCustomer::customer)
                .containsExactly(customer(41), customer(5));
    }

    @Test
    void GivenARetiredFlaggedCustomer_WhenListing_ThenItIsLeftOut() {
        int n = 6;
        Customer customer = geocodedOutsideAndPartly(n);
        customer.retire(InUse.NONE, RETIRED);
        added(customer);

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAHandPlacedCustomer_WhenListing_ThenItIsLeftOut() {
        int n = 7;
        Customer customer = notFound(n);
        customer.placeLocation(INSIDE, AREA);
        added(customer);

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAnActiveCustomerWithNoFlag_WhenListing_ThenItIsLeftOut() {
        int n = 8;
        added(registered(n));

        assertThat(flaggedAmong(n)).isEmpty();
    }

    @Test
    void GivenAStoredNameTheNameRuleRefuses_WhenListing_ThenTheConvertersStoredStateInvalidIsTheCause() {
        int n = 9;
        added(notFound(n));

        // The damage and the read share a transaction, which the refused read rolls back, so no other
        // test's list meets the damaged name.
        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    jdbc.sql("UPDATE orders.customer SET name = ' ' WHERE id = ?")
                            .param(customer(n).value())
                            .update();
                    return views.flaggedCustomers();
                }))
                .satisfies(thrown -> assertThat(StoredStates.invalidIn(thrown))
                        .hasValueSatisfying(
                                invalid -> assertThat(invalid.subject()).isEqualTo("ContactName")));
    }

    // --- states, reached through the domain's commands

    private void added(Customer customer) {
        transactions.inTransaction(() -> {
            repository.add(customer);
            return customer;
        });
    }

    private static Customer registered(int n) {
        return Customer.register(
                customer(n), name(n), phone(n), address(n), DriverNote.of("הכניסה מהחצר " + n), DEFAULTS, CREATED);
    }

    /** Geocoded outside the service area with a partial match, so it carries two flags. */
    private static Customer geocodedOutsideAndPartly(int n) {
        Customer customer = registered(n);
        customer.recordGeocode(
                new GeocodeResult.Found(NormalizedAddress.of(address(n)), OUTSIDE, MatchQuality.PARTIAL, 12.5), AREA);
        return customer;
    }

    private static Customer notFound(int n) {
        Customer customer = registered(n);
        customer.recordGeocode(new GeocodeResult.NotFound(NormalizedAddress.of(address(n))), AREA);
        return customer;
    }

    // --- reads and keys

    /** The flagged customers among this test's own, in the view's order. */
    private List<FlaggedCustomer> flaggedAmong(int... ns) {
        Set<CustomerId> ours =
                Arrays.stream(ns).mapToObj(OrdersViewsPersistenceIT::customer).collect(Collectors.toSet());
        return transactions.inTransaction(() -> views.flaggedCustomers().stream()
                .filter(flagged -> ours.contains(flagged.customer()))
                .toList());
    }

    private static CustomerId customer(int n) {
        return CustomerId.of(new UUID(KEY_PREFIX, n));
    }

    private static ContactName name(int n) {
        return ContactName.of("Customer " + n);
    }

    /** An Israeli mobile number of its own for each {@code n}, apart from other tests' numbers. */
    private static PhoneNumber phone(int n) {
        return PhoneNumber.ofStored("+97252%07d".formatted(7_000_000 + n));
    }

    private static Address address(int n) {
        return Address.of("ויצמן " + n + ", תל אביב");
    }
}
