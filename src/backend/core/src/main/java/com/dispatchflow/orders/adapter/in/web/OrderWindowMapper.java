package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.adapter.in.web.model.OrderWindowViewDto;
import java.time.format.DateTimeFormatter;

/**
 * Writes an order's window as the contract's type, for every answer of this module that carries
 * one: a date's orders, the search of every order and an import's preview.
 */
final class OrderWindowMapper {

    /** The contract's form of a time of day in a window (ADR-155). */
    private static final DateTimeFormatter HOUR_AND_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    private OrderWindowMapper() {}

    /** The window's start and end, as local times of day on its date in Israel (ADR-088). */
    static OrderWindowViewDto windowOf(TimeWindow window) {
        return new OrderWindowViewDto(
                window.start().time().format(HOUR_AND_MINUTE),
                window.end().time().format(HOUR_AND_MINUTE));
    }
}
