/**
 * Orders' persistence adapter (ADR-126, ADR-127): the JPA implementations of the repositories of
 * {@code Customer}, {@code Order} and {@code ImportBatch}, over the tables of the {@code orders}
 * schema; its auto-applied converters of Orders' single-column values and of an import row's errors
 * live in the {@code converter} subpackage (ADR-125, ADR-127 decision 7).
 *
 * <p>It also holds {@code JpaOrdersViews}, which implements the reads of {@code OrdersViews} built
 * so far (ADR-178): the customer search, list and likely duplicates, the flagged customers, the
 * geocoding backlog, a date's orders, a page of every order, and an import's preview and rejected
 * rows. The geocode cache and the geocoding outbox live in the {@code geocoding} subpackage
 * (ADR-125).
 *
 * <p>Hibernate reads the registration below when it scans this package, so a customer's {@code
 * DailyWindow}, whose constructor checks a rule, is rebuilt through {@code
 * StoredStateInvalid.restoreOrThrow}: a stored window a since-tightened rule refuses is an
 * incident, not a user's refusal.
 */
@NullMarked
@EmbeddableInstantiatorRegistration(embeddableClass = DailyWindow.class, instantiator = DailyWindowInstantiator.class)
package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.DailyWindow;
import org.hibernate.annotations.EmbeddableInstantiatorRegistration;
import org.jspecify.annotations.NullMarked;
