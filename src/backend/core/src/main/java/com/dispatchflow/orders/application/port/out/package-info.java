/**
 * Customers &amp; Orders' outbound ports (DL §3.6, §13; TS §6.4): the repositories of its three
 * aggregates ({@link com.dispatchflow.orders.application.port.out.CustomerRepository}, {@link
 * com.dispatchflow.orders.application.port.out.OrderRepository} and {@link
 * com.dispatchflow.orders.application.port.out.ImportBatchRepository}), the {@link
 * com.dispatchflow.orders.application.port.out.ServiceAreas}, and the read port {@link
 * com.dispatchflow.orders.application.port.out.OrdersViews} with the view records the queries
 * answer with. The port and view records only the customer use cases use, the customer list, the
 * flagged addresses, the likely duplicates and the road network's {@code RoadSnap}, sit in {@code
 * customer} (ADR-125); this root imports none of them. The geocoder, its cache and its outbox sit
 * in {@code geocoding} (ADR-125); this root names only the outbox's daily cap there, in
 * documentation.
 *
 * <p>Adapters implement every port here. A record that holds a name, a phone, an address, a point
 * or a note is personal data and prints redacted (NFR-19, ADR-106).
 */
@NullMarked
package com.dispatchflow.orders.application.port.out;

import org.jspecify.annotations.NullMarked;
