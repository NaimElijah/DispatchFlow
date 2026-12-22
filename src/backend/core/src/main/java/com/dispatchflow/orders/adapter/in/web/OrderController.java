package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.orders.application.service.order.PlacedOrder;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.api.OrdersOrdersApi;
import com.dispatchflow.shared.adapter.in.web.model.OrderWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.PlaceOrderRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.PlacedOrderDto;
import java.net.URI;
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
 * It places an order (FR-09). It maps the contract's types to the use case's and back, and decides
 * nothing.
 *
 * <p>Placing passes the form's date, quantities and texts to the use case as plain values: each is
 * a value only the domain can refuse, so the use case builds it inside its recorded attempt, where
 * a bad one — a year outside 1 to 9999, a window in the skipped hour, a weight with three decimals,
 * an over-long text or an invalid phone — is refused with its code and leaves an audit record
 * (FR-377, ADR-150 decision 4, ADR-160 decision 8). The service time and the priority go plain
 * beside them, though the contract's bounds have already refused a bad one with a 400. The window's two wall-clock times the contract's {@code
 * HH:mm} pattern has already checked, so this parses them here; the use case places them on the
 * date.
 *
 * <p>An order's version travels as a strong entity tag, {@code "<version>"}: the 201 sends the
 * new order's, version 0, which its next change sends back as {@code If-Match} (ADR-057, ADR-157).
 *
 * <p>The operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class OrderController implements OrdersOrdersApi {

    private static final String ORDER_PATH = ClientApi.BASE_PATH + "/orders/{orderId}";
    private static final String QUOTE = "\"";

    private final PlaceOrder placeOrder;

    OrderController(PlaceOrder placeOrder) {
        this.placeOrder = placeOrder;
    }

    @Override
    public ResponseEntity<PlacedOrderDto> placeOrder(
            PlaceOrderRequestDto form, @Nullable String xApp, @Nullable String xAppVersion) {
        PlaceOrder.Command command = new PlaceOrder.Command(
                CustomerId.of(form.customerId()),
                form.date(),
                Optional.ofNullable(form.window()).map(OrderController::proposedWindowOf),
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
        return ResponseEntity.created(path(order))
                .eTag(entityTag(placed.version()))
                .body(new PlacedOrderDto(order));
    }

    /** The order's own window, its two wall-clock times already checked by the contract's pattern. */
    private static PlaceOrder.ProposedWindow proposedWindowOf(OrderWindowDto window) {
        return new PlaceOrder.ProposedWindow(LocalTime.parse(window.start()), LocalTime.parse(window.end()));
    }

    /** An order's path under the client API, as a relative reference, never with a host. */
    private static URI path(UUID order) {
        return UriComponentsBuilder.fromPath(ORDER_PATH).buildAndExpand(order).toUri();
    }

    private static String entityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }
}
