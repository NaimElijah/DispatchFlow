package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.customer.CustomerList;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.api.OrdersCustomersApi;
import com.dispatchflow.shared.adapter.in.web.model.CustomerDefaultsDto;
import com.dispatchflow.shared.adapter.in.web.model.CustomerSearchResultDto;
import com.dispatchflow.shared.adapter.in.web.model.CustomerSummaryDto;
import com.dispatchflow.shared.adapter.in.web.model.DailyWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.PlaceCustomerLocationRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisterCustomerRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisteredCustomerDto;
import java.net.URI;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's customers, the generated {@code OrdersCustomersApi}: its one controller
 * (ApplicationRules rule 22), so every customer operation of the {@code orders-customers} tag lands
 * here. It registers a customer (FR-08, FR-59), finds customers (FR-134), and places a customer's
 * location by hand (FR-14, FR-218, FR-320). It maps the contract's types to the use cases' and
 * back, and decides nothing.
 *
 * <p>Registering builds the customer's name, phone, address, note and default window from the form
 * at the boundary (FR-377). Each is a value only the domain refuses, so a bad one throws a {@code
 * RuleViolation} that {@code KernelErrorHandler} answers 422 with its code, such as {@code
 * INVALID_PHONE_NUMBER}; a service time sent without a window is refused by the contract as a
 * malformed body. The use case takes the built values and records only its success.
 *
 * <p>A customer's version travels as a strong entity tag, {@code "<version>"}: a register's 201 and
 * a place's 204 send the new one, and the next change sends it back as {@code If-Match} (ADR-057,
 * ADR-157). The generated interface's pattern has already refused any {@code If-Match} but one such
 * tag, so this reads it without checking it again. A new customer is stored at version 0, which the
 * use case answers.
 *
 * <p>Placing a location: the contract bounds the latitude to -90 to 90 and the longitude to -180 to
 * 180, the kernel's own ranges, so the {@code GeoPoint} built here is never refused: only the
 * service area refuses a point, inside the use case's recorded attempt (ADR-160 decision 8).
 *
 * <p>Every operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class CustomerController implements OrdersCustomersApi {

    private static final String CUSTOMER_PATH = ClientApi.BASE_PATH + "/customers/{customerId}";
    private static final int SECONDS_PER_MINUTE = 60;
    private static final String QUOTE = "\"";

    private final RegisterCustomer registerCustomer;
    private final CustomerQueries customerQueries;
    private final PlaceCustomerLocation placeCustomerLocation;

    CustomerController(
            RegisterCustomer registerCustomer,
            CustomerQueries customerQueries,
            PlaceCustomerLocation placeCustomerLocation) {
        this.registerCustomer = registerCustomer;
        this.customerQueries = customerQueries;
        this.placeCustomerLocation = placeCustomerLocation;
    }

    @Override
    public ResponseEntity<RegisteredCustomerDto> registerCustomer(
            RegisterCustomerRequestDto registerCustomerRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        RegisterCustomer.Command command = new RegisterCustomer.Command(
                ContactName.of(registerCustomerRequestDto.name()),
                PhoneNumber.parse(registerCustomerRequestDto.phone()),
                Address.of(registerCustomerRequestDto.address()),
                Optional.ofNullable(registerCustomerRequestDto.note()).flatMap(DriverNote::of),
                Optional.ofNullable(registerCustomerRequestDto.defaults()).map(CustomerController::defaultsOf));
        RegisterCustomer.Registered registered = registerCustomer.register(CurrentActor.get(), command);
        UUID customer = registered.customer().value();
        return ResponseEntity.created(path(customer))
                .eTag(entityTag(registered.version()))
                .body(new RegisteredCustomerDto(customer));
    }

    @Override
    public ResponseEntity<CustomerSearchResultDto> searchCustomers(
            String text, Integer limit, @Nullable String xApp, @Nullable String xAppVersion) {
        CustomerList found = customerQueries.search(CurrentActor.get(), text, limit);
        List<CustomerSummaryDto> customers =
                found.customers().stream().map(CustomerController::summaryOf).toList();
        return ResponseEntity.ok(new CustomerSearchResultDto(customers, found.more()));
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

    /** The company's default window and service time a form sends, built at the boundary. */
    private static OrderDefaults defaultsOf(CustomerDefaultsDto defaults) {
        DailyWindowDto window = defaults.window();
        return new OrderDefaults(
                DailyWindow.of(LocalTime.parse(window.opens()), LocalTime.parse(window.closes())),
                Optional.ofNullable(defaults.serviceTimeMinutes())
                        .map(minutes -> ServiceTime.ofSeconds((long) minutes * SECONDS_PER_MINUTE)));
    }

    /** One found customer as the contract carries it; an anonymized one is never in the list. */
    private static CustomerSummaryDto summaryOf(CustomerSummary summary) {
        return new CustomerSummaryDto(
                summary.customer().value(),
                summary.name().text(),
                summary.phone().e164(),
                summary.address().text(),
                summary.state() instanceof Customer.State.Retired);
    }

    /** A customer's path under the client API, as a relative reference, never with a host. */
    private static URI path(UUID customer) {
        return UriComponentsBuilder.fromPath(CUSTOMER_PATH)
                .buildAndExpand(customer)
                .toUri();
    }

    private static String entityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version versionOf(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
