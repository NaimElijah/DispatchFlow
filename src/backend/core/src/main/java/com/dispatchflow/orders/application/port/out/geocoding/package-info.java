/**
 * Customers &amp; Orders' outbound ports for geocoding (FR-12, FR-64, ADR-085, ADR-173): the {@link
 * com.dispatchflow.orders.application.port.out.geocoding.Geocoder} with its answer and the refusal
 * it raises, the {@link com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache} of
 * answers by {@link com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery} with each
 * {@link com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer} (FR-13, ADR-204),
 * and the outbox {@link com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests}
 * that queues its lookups. Adapters implement them. A record that holds an address or a point is personal data and
 * prints redacted (NFR-19, ADR-106).
 */
@NullMarked
package com.dispatchflow.orders.application.port.out.geocoding;

import org.jspecify.annotations.NullMarked;
