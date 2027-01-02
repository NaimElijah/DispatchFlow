/**
 * The outbound port and view records that, among Customers &amp; Orders' use cases, only the
 * customer ones use: the customer list, the flagged addresses and the likely duplicates, and the
 * road network's {@code RoadSnap} port, which an adapter implements, with the error it raises. A
 * record that holds a name, a phone, an address or a point is personal data and prints redacted
 * (NFR-19, ADR-106).
 */
@NullMarked
package com.dispatchflow.orders.application.port.out.customer;

import org.jspecify.annotations.NullMarked;
