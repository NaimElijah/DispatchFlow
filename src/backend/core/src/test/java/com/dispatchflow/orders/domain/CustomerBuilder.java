package com.dispatchflow.orders.domain;

import static com.dispatchflow.orders.domain.OrdersTestData.CUSTOMER;
import static com.dispatchflow.orders.domain.OrdersTestData.DEFAULTS;
import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;

/**
 * The test builder of {@link Customer}: {@link #registered()} goes through {@link
 * Customer#register} alone, and {@link #build()} reaches the state the builder describes through a
 * factory and the commands (ADR-127 decision 1), then saves it in memory (decision 2).
 *
 * <p>The builder describes the customer it wants; {@link #build} replays the commands that lead
 * there and fails when they reach another state, so a test never starts from a state no command
 * reaches, such as an exact match flagged as partial. {@link #description} is the state described.
 */
public final class CustomerBuilder {

    static final Address ADDRESS = Address.of("רח' הרצל 5, תל אביב");
    static final ContactName NAME = ContactName.of("משה כהן");
    static final PhoneNumber PHONE = PhoneNumber.parse("03-123-4567");
    static final DriverNote NOTES = DriverNote.of("הכניסה מהחצר").orElseThrow();

    /** 1 January 2025 at 10:00 in Israel, before every other time these tests use. */
    public static final Instant CREATED = Instant.parse("2025-01-01T08:00:00Z");

    /** A square around central Tel Aviv: longitudes 34.70 to 34.90, latitudes 32.00 to 32.20. */
    public static final ServiceArea AREA = ServiceArea.of(new GeometryFactory().createPolygon(new Coordinate[] {
        new Coordinate(34.70, 32.00),
        new Coordinate(34.90, 32.00),
        new Coordinate(34.90, 32.20),
        new Coordinate(34.70, 32.20),
        new Coordinate(34.70, 32.00)
    }));

    public static final GeoPoint INSIDE = GeoPoint.of(32.08, 34.78);
    public static final GeoPoint ALSO_INSIDE = GeoPoint.of(32.10, 34.80);
    public static final GeoPoint OUTSIDE = GeoPoint.of(31.25, 34.79);

    /** Metres from a road past {@link Customer#FAR_FROM_ROAD_METRES}, for a geocode flagged far from one. */
    private static final double FAR_FROM_A_ROAD = Customer.FAR_FROM_ROAD_METRES + 1;

    private CustomerId id = CUSTOMER;
    private Address address = ADDRESS;
    private Instant createdAt = CREATED;
    private boolean createdByImport;
    private Location location = new Location.Missing();
    private Set<AddressFlag> geocodeFlags = EnumSet.noneOf(AddressFlag.class);
    private @Nullable Instant retiredAt;
    private @Nullable Instant anonymizedAt;

    private CustomerBuilder() {}

    /**
     * Starts a builder of an active customer with the default ID and details, no location and no
     * flag.
     *
     * @return a new builder
     */
    public static CustomerBuilder aCustomer() {
        return new CustomerBuilder();
    }

    /**
     * Another customer than the default one, for a test that needs two: its own ID and address.
     *
     * @param otherId the customer's ID
     * @param typed its address as typed
     * @return this builder
     */
    public CustomerBuilder withIdAndAddress(CustomerId otherId, String typed) {
        this.id = otherId;
        this.address = Address.of(typed);
        return this;
    }

    /**
     * Builds a customer as an import row creates it (FR-311), with the ID and details a test
     * outside this package gives: registered through the import's own command, so it has no note
     * and no location and carries the location-check flag.
     *
     * @return the customer, never saved
     */
    public static Customer registeredFromImport(
            CustomerId id, ContactName name, PhoneNumber phone, Address address, OrderDefaults defaults, Instant now) {
        return Customer.registerFromImport(id, name, phone, address, defaults, now);
    }

    CustomerBuilder createdAt(Instant at) {
        this.createdAt = at;
        return this;
    }

    /**
     * Created by an import row (FR-311), so it has no note, and carries the location-check flag
     * unless its location is placed by hand or it is anonymized.
     */
    CustomerBuilder createdByImport() {
        this.createdByImport = true;
        return this;
    }

    /**
     * Geocoded at a point with a match quality. {@code withFlags} are the flags the answer should
     * give, such as the quality's or outside {@link #AREA}, which {@link #build} checks. Listing
     * {@code FAR_FROM_ROAD} also puts the answer's point far from a road, and listing {@code
     * CREATED_BY_IMPORT} makes the customer an import's.
     */
    public CustomerBuilder geocodedAt(GeoPoint point, MatchQuality quality, AddressFlag... withFlags) {
        this.location = new Location.Geocoded(point, quality);
        this.geocodeFlags = EnumSet.noneOf(AddressFlag.class);
        this.geocodeFlags.addAll(List.of(withFlags));
        this.createdByImport |= geocodeFlags.contains(AddressFlag.CREATED_BY_IMPORT);
        return this;
    }

    /** Geocoded at a point as an exact match; see the overload that takes a match quality. */
    public CustomerBuilder geocodedAt(GeoPoint point, AddressFlag... withFlags) {
        return geocodedAt(point, MatchQuality.EXACT, withFlags);
    }

    /** Places the location by hand; {@link #build} is refused for a point outside {@link #AREA}. */
    public CustomerBuilder placedByHandAt(GeoPoint point) {
        this.location = new Location.HandPlaced(point);
        this.geocodeFlags = EnumSet.noneOf(AddressFlag.class);
        return this;
    }

    /** Retired at a time. */
    public CustomerBuilder retiredAt(Instant at) {
        this.retiredAt = at;
        return this;
    }

    /** Anonymized at a time its retention is over, from its retirement or from its creation. */
    public CustomerBuilder anonymizedAt(Instant at) {
        this.anonymizedAt = at;
        return this;
    }

    /**
     * Registers the customer a dispatcher created, and does nothing more.
     *
     * @return the customer, never saved
     */
    Customer registered() {
        return Customer.register(id, NAME, PHONE, address, Optional.of(NOTES), DEFAULTS, createdAt);
    }

    /**
     * The customer this builder describes.
     *
     * @return the description {@link #build}'s customer matches
     */
    CustomerDescription description() {
        if (anonymizedAt != null) {
            return new CustomerDescription(
                    id,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    new Location.Missing(),
                    Set.of(),
                    DEFAULTS,
                    new Customer.State.Anonymized(anonymizedAt),
                    createdAt);
        }
        EnumSet<AddressFlag> flags = EnumSet.noneOf(AddressFlag.class);
        if (!(location instanceof Location.HandPlaced)) {
            flags.addAll(geocodeFlags);
            if (createdByImport) {
                flags.add(AddressFlag.CREATED_BY_IMPORT);
            }
        }
        return new CustomerDescription(
                id,
                Optional.of(NAME),
                Optional.of(PHONE),
                Optional.of(address),
                createdByImport ? Optional.empty() : Optional.of(NOTES),
                location,
                Collections.unmodifiableSet(flags),
                DEFAULTS,
                retiredAt == null ? new Customer.State.Active() : new Customer.State.Retired(retiredAt),
                createdAt);
    }

    /**
     * Registers the customer, records its geocode or places its location, retires and anonymizes it
     * as described, and saves it.
     *
     * @return the customer, at version 0 with no pending event
     * @throws AssertionError when the commands reach another state than the builder describes
     * @throws com.dispatchflow.shared.RuleViolation when a command refuses, such as a location
     *     placed outside {@link #AREA} or an anonymization before retention is over
     */
    public Customer build() {
        Customer customer = createdByImport
                ? Customer.registerFromImport(id, NAME, PHONE, address, DEFAULTS, createdAt)
                : registered();
        switch (location) {
            case Location.Missing missing -> {}
            case Location.Geocoded geocoded -> {
                double metresToRoad = geocodeFlags.contains(AddressFlag.FAR_FROM_ROAD) ? FAR_FROM_A_ROAD : 0;
                customer.recordGeocode(
                        new GeocodeResult.Found(
                                NormalizedAddress.of(address),
                                geocoded.coordinates(),
                                geocoded.quality(),
                                metresToRoad),
                        AREA);
            }
            case Location.HandPlaced handPlaced -> customer.placeLocation(handPlaced.coordinates(), AREA);
        }
        if (retiredAt != null) {
            customer.retire(InUse.NONE, retiredAt);
        }
        if (anonymizedAt != null) {
            customer.anonymize(Optional.empty(), anonymizedAt);
        }
        if (!CustomerDescription.of(customer).equals(description())) {
            throw new AssertionError(
                    "the commands reached " + CustomerDescription.of(customer) + ", not " + description());
        }
        return saveInMemory(customer);
    }
}
