/**
 * The facts the Customers &amp; Orders context publishes to other modules (DL §7.2, §7.3): an order
 * cancelled, an order moved to another date, and an order put back onto another date (ADR-115).
 * Once their listeners are built, Planning takes the order's stop or drop off its plan, and
 * Messaging tells the recipient of a cancellation or a reschedule. The events carry only IDs,
 * times, dates and numbers, never an address, a name, a phone or a note.
 */
@NullMarked
@NamedInterface("events")
package com.dispatchflow.orders.events;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
