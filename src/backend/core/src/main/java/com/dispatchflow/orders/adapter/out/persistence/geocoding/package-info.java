/**
 * The persistence adapters of Orders' geocoding tables (ADR-125, ADR-204): {@code JpaGeocodeCache}
 * keeps the geocode cache, and {@code JpaGeocodeRequests} keeps the geocoding outbox, the addresses
 * waiting for a lookup. Both map their rows with entities that have a natural key and no version.
 * The outbox's count of tries per day is read and written in native SQL (ADR-204 decision 8). The
 * Spring Data interfaces stay package-private here.
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import org.jspecify.annotations.NullMarked;
