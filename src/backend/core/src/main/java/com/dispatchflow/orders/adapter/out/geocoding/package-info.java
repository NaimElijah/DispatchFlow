/**
 * Customers &amp; Orders' geocoding adapter (ADR-085, ADR-130, ADR-173): implements
 * {@code Geocoder}. This package holds {@code GeocodingAdapter}, which cuts an address's door
 * details and asks the cache of geocoded addresses (FR-13), then Esri alone; once the Nominatim
 * fallback is built, a composite asks Nominatim too. The cache is a table, so it is reached through
 * a port that the module's {@code persistence} adapter implements, never through a class of that
 * package. Each provider sits in a subpackage of its own, so that the composite can call both
 * within one adapter (ADR-130 decision 7).
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.geocoding;

import org.jspecify.annotations.NullMarked;
