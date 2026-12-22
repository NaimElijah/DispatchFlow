/**
 * Orders' geocoding tables (ADR-125, ADR-204): {@code JpaGeocodeCache} keeps the geocode cache, an
 * adapter table mapped by an entity with its natural key, and {@code JpaGeocodeRequests} the
 * geocoding outbox, an adapter table keyed the same way and mapped with no version, beside its
 * day's count of tries in native SQL (ADR-204 decision 8). Their Spring Data interfaces stay
 * package-private here.
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import org.jspecify.annotations.NullMarked;
