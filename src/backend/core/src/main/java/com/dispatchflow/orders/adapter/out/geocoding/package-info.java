/**
 * Customers & Orders' geocoding adapter (ADR-085, ADR-130, ADR-173): implements {@code Geocoder}.
 * This package holds the composite that asks Esri first and, from the pilot, Nominatim, and the
 * client of the cache of geocoded addresses (FR-13). The cache is a table, so it is reached through
 * a port that the module's {@code persistence} adapter implements, never through a class of that
 * package. Each provider sits in a subpackage of its own, so that the composite can call both
 * within one adapter (ADR-130 decision 7).
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.geocoding;

import org.jspecify.annotations.NullMarked;
