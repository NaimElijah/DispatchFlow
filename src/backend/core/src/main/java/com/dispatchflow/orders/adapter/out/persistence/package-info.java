/**
 * Orders' persistence adapter (ADR-126, ADR-127): the JPA implementations of the repositories of
 * {@code Customer}, {@code Order} and {@code ImportBatch}, over the tables of the {@code orders}
 * schema; its auto-applied converters of Orders' single-column values and of an import row's errors
 * live in the {@code converter} subpackage (ADR-125, ADR-127 decision 7).
 *
 * <p>It also holds {@code JpaOrdersViews}, which implements {@code OrdersViews}'s customer search,
 * flagged customers and a date's orders so far (ADR-178). {@code JpaGeocodeCache} keeps the geocode cache, an
 * adapter table mapped by an entity with its natural key (ADR-204), and {@code JpaGeocodeRequests}
 * the geocoding outbox, an adapter table mapped by an entity with no version, beside its day's
 * count in native SQL (ADR-204 decision 8).
 *
 * <p>Hibernate reads the registration below when it scans this package, so a customer's {@code
 * DailyWindow}, whose constructor checks a rule, is rebuilt through {@code
 * StoredStateInvalid.whileRestoring}: a stored window a since-tightened rule refuses is an incident,
 * not a user's refusal.
 */
@NullMarked
@EmbeddableInstantiatorRegistration(embeddableClass = DailyWindow.class, instantiator = DailyWindowInstantiator.class)
package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.DailyWindow;
import org.hibernate.annotations.EmbeddableInstantiatorRegistration;
import org.jspecify.annotations.NullMarked;
