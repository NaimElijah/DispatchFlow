package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.shared.OrderId;
import java.util.Objects;

/**
 * An order fixed to a vehicle or a driver. A daily solve serves the order there or drops it
 * (FR-91). The pin is the drop's reason when no vehicle that can drive a route honours it, or when
 * none that does can serve the order even alone (FR-228), unless a reason tested before it applies,
 * such as a missing location (ADR-053). Otherwise the drop has another reason, such as
 * <em>displaced</em>. A plan holds at most one pin per order.
 *
 * @param order the order
 * @param target what it is pinned to
 */
public record Pin(OrderId order, PinTarget target) {

    /** Checks both parts are present. */
    public Pin {
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(target, "target");
    }
}
