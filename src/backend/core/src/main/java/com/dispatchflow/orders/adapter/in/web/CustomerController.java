package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.FlaggedCustomer;
import com.dispatchflow.orders.application.port.out.GeocodingBacklog;
import com.dispatchflow.orders.application.port.out.customer.CustomerList;
import com.dispatchflow.orders.application.port.out.customer.LikelyDuplicate;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.customer.RegisteredCustomer;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.ReadsOnly;
import com.dispatchflow.shared.adapter.in.web.api.OrdersCustomersApi;
import com.dispatchflow.shared.adapter.in.web.model.CustomerDefaultsDto;
import com.dispatchflow.shared.adapter.in.web.model.CustomerPageDto;
import com.dispatchflow.shared.adapter.in.web.model.CustomerSearchResultDto;
import com.dispatchflow.shared.adapter.in.web.model.CustomerSummaryDto;
import com.dispatchflow.shared.adapter.in.web.model.DailyWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.FindLikelyDuplicateCustomersRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.FlaggedCustomerDto;
import com.dispatchflow.shared.adapter.in.web.model.FlaggedCustomersDto;
import com.dispatchflow.shared.adapter.in.web.model.GeocodingBacklogDto;
import com.dispatchflow.shared.adapter.in.web.model.LikelyDuplicateCustomersDto;
import com.dispatchflow.shared.adapter.in.web.model.LikelyDuplicateDto;
import com.dispatchflow.shared.adapter.in.web.model.PlaceCustomerLocationRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisterCustomerRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisteredCustomerDto;
import com.dispatchflow.shared.adapter.in.web.model.SearchCustomersRequestDto;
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
 * here. It registers a customer (FR-08, FR-59), finds customers (FR-134) and the ones a new customer
 * likely duplicates (FR-212), lists every customer a page at a time (FR-56), lists the flagged
 * customers (FR-63, FR-149), tells how many geocoding lookups wait (FR-64, NFR-135), and places a
 * customer's location by hand (FR-14, FR-218, FR-320, BR-76). It maps the contract's types to the
 * use cases' and back, and decides nothing.
 *
 * <p>Registering passes the form's name, phone, address, note and default window to the use case as
 * plain values: each is a value only the domain can refuse, so the use case builds it inside its
 * recorded attempt, where a bad one — an invalid phone, a blank or over-long text, or an inverted
 * window — is refused with its code and leaves an audit record (FR-377, ADR-160 decision 8). The
 * default service time goes plain beside them, though the contract's bounds have already refused a
 * bad one with a 400. The window's two wall-clock times the contract has already checked, so this
 * parses them here.
 *
 * <p>A customer's version travels as a strong entity tag, {@code "<version>"}: a register's 201 and
 * a place's 204 send the new one, and the next change sends it back as {@code If-Match} (ADR-057,
 * ADR-157). The generated interface's pattern has already refused any {@code If-Match} but one such
 * tag, so this reads it without checking it again. A new customer is stored at version 0, which the
 * use case answers. The flagged list carries each customer's version as the same tag, in its
 * {@code etag} field, so the screen that places the location sends it back unchanged.
 *
 * <p>Finding customers is a {@code POST} that only reads, marked {@code @ReadsOnly} so that its
 * refusals leave no audit record (NFR-23): what the dispatcher types is personal data, so it comes
 * in the body and never in the URL (ADR-223). So is finding the likely duplicates, whose
 * phone and address go plain to the use case, which builds them as registering does, so a bad one is
 * refused on its field (ADR-215), and it carries {@code @ReadsOnly} by hand too (ADR-236). A new
 * customer is never its own duplicate, so this passes an empty {@code except}, the customer the use
 * case leaves out.
 *
 * <p>Placing a location: the contract bounds the latitude to -90 to 90 and the longitude to -180 to
 * 180, the kernel's own ranges, so the {@code GeoPoint} built here is never refused: only the
 * service area refuses a point, inside the use case's recorded attempt (ADR-160 decision 8).
 *
 * <p>Listing the flagged: a location's point goes out only if it has one, so a customer geocoding
 * found nothing for carries no {@code location}. Each flag maps through an exhaustive switch, so
 * a flag the domain gains fails the build until the contract names it.
 *
 * <p>Every operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class CustomerController implements OrdersCustomersApi {

    private static final String CUSTOMER_PATH = ClientApi.BASE_PATH + "/customers/{customerId}";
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
    public ResponseEntity<FlaggedCustomersDto> listFlaggedCustomers(
            @Nullable String xApp, @Nullable String xAppVersion) {
        return ResponseEntity.ok(
                new FlaggedCustomersDto(customerQueries.listFlaggedAddresses(CurrentActor.get()).customers().stream()
                        .map(CustomerController::toDto)
                        .toList()));
    }

    @Override
    public ResponseEntity<GeocodingBacklogDto> getGeocodingBacklog(
            @Nullable String xApp, @Nullable String xAppVersion) {
        GeocodingBacklog backlog = customerQueries.getGeocodingBacklog(CurrentActor.get());
        return ResponseEntity.ok(new GeocodingBacklogDto(backlog.waiting(), backlog.isCapReached()));
    }

    @Override
    public ResponseEntity<RegisteredCustomerDto> registerCustomer(
            RegisterCustomerRequestDto registerCustomerRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        RegisterCustomer.Command command = new RegisterCustomer.Command(
                registerCustomerRequestDto.name(),
                registerCustomerRequestDto.phone(),
                registerCustomerRequestDto.address(),
                Optional.ofNullable(registerCustomerRequestDto.note()),
                Optional.ofNullable(registerCustomerRequestDto.defaults()).map(CustomerController::toProposedDefaults));
        RegisteredCustomer registered = registerCustomer.register(CurrentActor.get(), command);
        UUID customer = registered.customer().value();
        return ResponseEntity.created(toCustomerUri(customer))
                .eTag(toEntityTag(registered.version()))
                .body(new RegisteredCustomerDto(customer));
    }

    @Override
    public ResponseEntity<CustomerPageDto> listCustomers(
            Integer offset, Integer limit, @Nullable String xApp, @Nullable String xAppVersion) {
        CustomerList page = customerQueries.list(CurrentActor.get(), offset, limit);
        List<CustomerSummaryDto> customers =
                page.customers().stream().map(CustomerController::toDto).toList();
        return ResponseEntity.ok(new CustomerPageDto(customers, page.hasMore()));
    }

    @Override
    @ReadsOnly
    public ResponseEntity<CustomerSearchResultDto> searchCustomers(
            SearchCustomersRequestDto searchCustomersRequestDto, @Nullable String xApp, @Nullable String xAppVersion) {
        CustomerList found = customerQueries.search(
                CurrentActor.get(), searchCustomersRequestDto.text(), searchCustomersRequestDto.limit());
        List<CustomerSummaryDto> customers =
                found.customers().stream().map(CustomerController::toDto).toList();
        return ResponseEntity.ok(new CustomerSearchResultDto(customers, found.hasMore()));
    }

    @Override
    @ReadsOnly
    public ResponseEntity<LikelyDuplicateCustomersDto> findLikelyDuplicateCustomers(
            FindLikelyDuplicateCustomersRequestDto findLikelyDuplicateCustomersRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        List<LikelyDuplicate> found = customerQueries.listLikelyDuplicates(
                CurrentActor.get(),
                findLikelyDuplicateCustomersRequestDto.phone(),
                findLikelyDuplicateCustomersRequestDto.address(),
                Optional.empty());
        return ResponseEntity.ok(new LikelyDuplicateCustomersDto(found.stream()
                .map(duplicate -> new LikelyDuplicateDto(
                        toDto(duplicate.customer()), duplicate.hasSamePhone(), duplicate.hasSameAddress()))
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
        Version placed = placeCustomerLocation.place(
                CurrentActor.get(), CustomerId.of(customerId), point, parseVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(placed)).build();
    }

    private static FlaggedCustomerDto toDto(FlaggedCustomer flagged) {
        return new FlaggedCustomerDto(
                flagged.customer().value(),
                flagged.name().text(),
                flagged.address().text(),
                CustomerLocationMapper.toDto(flagged.location().point()),
                CustomerLocationMapper.toDtos(flagged.flags()),
                toEntityTag(flagged.version()));
    }

    /**
     * The form's default window and service time, as plain values the use case builds; the window's
     * two wall-clock times the contract's {@code HH:mm} pattern has already checked.
     */
    private static RegisterCustomer.ProposedDefaults toProposedDefaults(CustomerDefaultsDto defaults) {
        DailyWindowDto window = defaults.window();
        return new RegisterCustomer.ProposedDefaults(
                LocalTime.parse(window.start()),
                LocalTime.parse(window.end()),
                Optional.ofNullable(defaults.serviceTimeMinutes()));
    }

    /** One found customer as the contract carries it; an anonymized one is never in the list. */
    private static CustomerSummaryDto toDto(CustomerSummary summary) {
        return new CustomerSummaryDto(
                summary.customer().value(),
                summary.name().text(),
                summary.phone().e164(),
                summary.address().text(),
                summary.state() instanceof Customer.State.Retired);
    }

    /** A customer's path under the client API, as a relative reference, never with a host. */
    private static URI toCustomerUri(UUID customer) {
        return UriComponentsBuilder.fromPath(CUSTOMER_PATH)
                .buildAndExpand(customer)
                .toUri();
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version parseVersion(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
