package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.orders.application.port.out.DateOrdersView;
import com.dispatchflow.orders.application.port.out.OrderList;
import com.dispatchflow.orders.application.port.out.OrderRow;
import com.dispatchflow.orders.application.service.order.OrderQueries;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.orders.application.service.order.PlacedOrder;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.ReadsOnly;
import com.dispatchflow.shared.adapter.in.web.api.OrdersOrdersApi;
import com.dispatchflow.shared.adapter.in.web.model.DateOrderDto;
import com.dispatchflow.shared.adapter.in.web.model.DateOrdersDto;
import com.dispatchflow.shared.adapter.in.web.model.ListedOrderDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderPageDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.PlaceOrderRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.PlacedOrderDto;
import com.dispatchflow.shared.adapter.in.web.model.SearchOrdersRequestDto;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's orders, the generated {@code OrdersOrdersApi}: its one controller
 * (ApplicationRules rule 22), so every order operation of the {@code orders-orders} tag lands here.
 * It places an order (FR-09), lists a date's orders (FR-76) and searches all orders, of every
 * delivery date, a page at a time (FR-421). It maps the contract's types to the use cases' and
 * back, and decides nothing.
 *
 * <p>Finding orders is a {@code POST} that only reads, since its text may be a name, a phone or an
 * address and no URL holds personal data (ADR-223), so it carries {@code @ReadsOnly}: its refusals
 * leave no audit record (NFR-23). It passes the dates plain, as listing does, and answers whether a
 * customer has a location, never the location itself: the list draws no map.
 *
 * <p>Listing passes the query's date plain, since only the domain can refuse its year (ADR-160
 * decision 8). Each order's window goes out as its two local times of day on its date, as a form
 * sends it (ADR-155): every way an order gets a window holds whole minutes, so {@code HH:mm} loses
 * nothing. The list leaves out the status the query derives, because Planning's placements and
 * Live Operations' stop facts it is derived from are not read yet (ADR-214).
 *
 * <p>Placing passes the form's date, quantities and texts to the use case as plain values: each is
 * a value only the domain can refuse, so the use case builds it inside its recorded attempt, where
 * a bad one — a year outside 1 to 9999, a window in the skipped hour, a weight with three decimals,
 * an over-long text or an invalid phone — is refused with its code and leaves an audit record
 * (FR-377, ADR-150 decision 1, ADR-160 decision 8). The service time and the priority go plain
 * beside them, though the contract's bounds have already refused a bad one with a 400. The window's two wall-clock times the contract's {@code
 * HH:mm} pattern has already checked, so this parses them here; the use case places them on the
 * date.
 *
 * <p>An order's version travels as a strong entity tag, {@code "<version>"}: the 201 sends the
 * new order's, version 0, which a change of the order sends back as {@code If-Match} once changing
 * an order is built (ADR-057, ADR-157).
 *
 * <p>Every operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class OrderController implements OrdersOrdersApi {

    private static final String ORDER_PATH = ClientApi.BASE_PATH + "/orders/{orderId}";
    private static final String QUOTE = "\"";

    private final PlaceOrder placeOrder;
    private final OrderQueries orderQueries;

    OrderController(PlaceOrder placeOrder, OrderQueries orderQueries) {
        this.placeOrder = placeOrder;
        this.orderQueries = orderQueries;
    }

    @Override
    public ResponseEntity<DateOrdersDto> listOrdersOnDate(
            LocalDate date, @Nullable String xApp, @Nullable String xAppVersion) {
        DateOrdersView view = orderQueries.listForDate(CurrentActor.get(), date);
        return ResponseEntity.ok(new DateOrdersDto(
                view.date().value(),
                view.orders().stream().map(line -> toDateOrderDto(line.order())).toList()));
    }

    private static DateOrderDto toDateOrderDto(OrderRow row) {
        return new DateOrderDto(
                row.order().value(),
                row.customer().value(),
                row.customerName().map(ContactName::text).orElse(null),
                row.address().map(Address::text).orElse(null),
                row.reference().map(ExternalReference::text).orElse(null),
                OrderWindowMapper.toDto(row.window()),
                row.weight().kilograms(),
                row.volume().litres(),
                row.priority().level(),
                row.leaveAtDoor(),
                row.isCancelled(),
                CustomerLocationMapper.toDto(row.location()),
                CustomerLocationMapper.toDtos(row.flags()));
    }

    @Override
    @ReadsOnly
    public ResponseEntity<OrderPageDto> searchOrders(
            SearchOrdersRequestDto searchOrdersRequestDto, @Nullable String xApp, @Nullable String xAppVersion) {
        OrderQueries.Search search = new OrderQueries.Search(
                Optional.ofNullable(searchOrdersRequestDto.text()),
                Optional.ofNullable(searchOrdersRequestDto.fromDate()),
                Optional.ofNullable(searchOrdersRequestDto.toDate()),
                Boolean.TRUE.equals(searchOrdersRequestDto.onlyAddressToCheck()));
        OrderList page = orderQueries.search(
                CurrentActor.get(), search, searchOrdersRequestDto.offset(), searchOrdersRequestDto.limit());
        return ResponseEntity.ok(new OrderPageDto(
                page.orders().stream().map(OrderController::toListedOrderDto).toList(), page.hasMore()));
    }

    private static ListedOrderDto toListedOrderDto(OrderRow row) {
        return new ListedOrderDto(
                row.order().value(),
                row.window().date().value(),
                row.customer().value(),
                row.customerName().map(ContactName::text).orElse(null),
                row.address().map(Address::text).orElse(null),
                row.reference().map(ExternalReference::text).orElse(null),
                OrderWindowMapper.toDto(row.window()),
                row.weight().kilograms(),
                row.volume().litres(),
                row.priority().level(),
                row.isCancelled(),
                row.location().isPresent(),
                CustomerLocationMapper.toDtos(row.flags()));
    }

    @Override
    public ResponseEntity<PlacedOrderDto> placeOrder(
            PlaceOrderRequestDto form, @Nullable String xApp, @Nullable String xAppVersion) {
        PlaceOrder.Command command = new PlaceOrder.Command(
                CustomerId.of(form.customerId()),
                form.date(),
                Optional.ofNullable(form.window()).map(OrderController::toProposedWindow),
                form.weight(),
                form.volume(),
                Optional.ofNullable(form.serviceTimeMinutes()),
                Optional.ofNullable(form.priority()),
                Optional.ofNullable(form.reference()),
                Optional.ofNullable(form.note()),
                Optional.ofNullable(form.recipientName()),
                Optional.ofNullable(form.recipientPhone()),
                Optional.ofNullable(form.floor()),
                Optional.ofNullable(form.apartment()),
                Optional.ofNullable(form.entranceCode()));
        PlacedOrder placed = placeOrder.place(CurrentActor.get(), command);
        UUID order = placed.order().value();
        return ResponseEntity.created(toOrderUri(order))
                .eTag(toEntityTag(placed.version()))
                .body(new PlacedOrderDto(order));
    }

    /** The order's own window, its two wall-clock times already checked by the contract's pattern. */
    private static PlaceOrder.ProposedWindow toProposedWindow(OrderWindowDto window) {
        return new PlaceOrder.ProposedWindow(LocalTime.parse(window.start()), LocalTime.parse(window.end()));
    }

    /** An order's path under the client API, as a relative reference, never with a host. */
    private static URI toOrderUri(UUID order) {
        return UriComponentsBuilder.fromPath(ORDER_PATH).buildAndExpand(order).toUri();
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }
}
