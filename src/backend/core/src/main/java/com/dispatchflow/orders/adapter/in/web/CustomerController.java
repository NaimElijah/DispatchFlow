package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.api.OrdersCustomersApi;
import com.dispatchflow.shared.adapter.in.web.model.AddressFlagDto;
import com.dispatchflow.shared.adapter.in.web.model.FlaggedCustomerDto;
import com.dispatchflow.shared.adapter.in.web.model.FlaggedCustomersDto;
import com.dispatchflow.shared.adapter.in.web.model.LocationPointDto;
import com.dispatchflow.shared.adapter.in.web.model.PlaceCustomerLocationRequestDto;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the company's customers, the generated {@code OrdersCustomersApi}: its one controller
 * (ApplicationRules rule 22), so every customer operation of the {@code orders-customers} tag lands
 * here. So far it places a customer's location by hand (FR-14, FR-218, FR-320, BR-76) and lists
 * the flagged customers (FR-63, FR-149). It maps the contract's types to the use cases' and back,
 * and decides nothing.
 *
 * <p>Placing a location: the contract bounds the latitude to -90 to 90 and the longitude to -180 to
 * 180, the kernel's own ranges, so the {@code GeoPoint} built here is never refused: only the
 * service area refuses a point, inside the use case's recorded attempt (ADR-160 decision 8).
 *
 * <p>A customer's version travels as a strong entity tag, {@code "<version>"}: the 204 sends the new
 * one, and the next change sends it back as {@code If-Match} (ADR-057, ADR-157). The generated
 * interface's pattern has already refused any {@code If-Match} but one such tag, so this reads it
 * without checking it again. The list carries each customer's version as the same tag, in its
 * {@code etag} field, so the screen that places the location sends it back unchanged.
 *
 * <p>Listing: a location's point goes out only if it has one, so a customer geocoding found nothing
 * for carries no {@code location}. Each flag maps by name, so a flag the contract lacks fails here,
 * loudly, rather than going out unnamed.
 *
 * <p>The operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class CustomerController implements OrdersCustomersApi {

    private static final String QUOTE = "\"";

    private final PlaceCustomerLocation placeCustomerLocation;
    private final CustomerQueries queries;

    CustomerController(PlaceCustomerLocation placeCustomerLocation, CustomerQueries queries) {
        this.placeCustomerLocation = placeCustomerLocation;
        this.queries = queries;
    }

    @Override
    public ResponseEntity<FlaggedCustomersDto> listFlaggedCustomers(
            @Nullable String xApp, @Nullable String xAppVersion) {
        return ResponseEntity.ok(new FlaggedCustomersDto(queries.flagged(CurrentActor.get()).customers().stream()
                .map(CustomerController::dtoOf)
                .toList()));
    }

    @Override
    public ResponseEntity<Void> placeCustomerLocation(
            UUID customerId,
            String ifMatch,
            PlaceCustomerLocationRequestDto placeCustomerLocationRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        GeoPoint point =
                GeoPoint.of(placeCustomerLocationRequestDto.latitude(), placeCustomerLocationRequestDto.longitude());
        Version placed =
                placeCustomerLocation.place(CurrentActor.get(), CustomerId.of(customerId), point, versionOf(ifMatch));
        return ResponseEntity.noContent().eTag(entityTag(placed)).build();
    }

    private static FlaggedCustomerDto dtoOf(FlaggedCustomer flagged) {
        return new FlaggedCustomerDto(
                flagged.customer().value(),
                flagged.name().text(),
                flagged.address().text(),
                flagged.location()
                        .point()
                        .map(point -> new LocationPointDto(point.latitude(), point.longitude()))
                        .orElse(null),
                flagsOf(flagged.flags()),
                entityTag(flagged.version()));
    }

    /** The flags, in the domain's order, which the view keeps; the contract's enum names each one. */
    private static Set<AddressFlagDto> flagsOf(Set<AddressFlag> flags) {
        return flags.stream()
                .map(flag -> AddressFlagDto.fromValue(flag.name()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String entityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version versionOf(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
