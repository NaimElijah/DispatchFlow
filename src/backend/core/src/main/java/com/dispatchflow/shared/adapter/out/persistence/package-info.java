/**
 * The persistence adapter every module shares (ADR-126). It holds:
 *
 * <ul>
 *   <li>the auto-applied converters that store a kernel value, such as {@code Weight}, or a {@code
 *       Duration} in one column; those of the typed IDs are in the {@code id} package;
 *   <li>the instantiators that rebuild the kernel's multi-column {@code @Embeddable} values;
 *   <li>{@code VersionedSave}, through which a save moves a root's version;
 *   <li>{@code OpenTransaction}, the check that a read-write transaction is open.
 * </ul>
 *
 * <p>It is an adapter, not part of the kernel, so the kernel's purity rules leave it out, and the
 * kernel never names one of its classes. The class that implements {@code ProcessedEvents} goes
 * here once a listener that records its deliveries there is built (ADR-130 decision 5).
 *
 * <p>Hibernate reads the registrations below when it scans this package, so {@code TimeWindow},
 * {@code GeoPoint} and {@code DaySeconds} are rebuilt through {@code
 * StoredStateInvalid.restoreOrThrow}: a stored value a since-tightened rule refuses is an incident,
 * not a user's refusal.
 */
@NullMarked
@EmbeddableInstantiatorRegistration(embeddableClass = TimeWindow.class, instantiator = TimeWindowInstantiator.class)
@EmbeddableInstantiatorRegistration(embeddableClass = GeoPoint.class, instantiator = GeoPointInstantiator.class)
@EmbeddableInstantiatorRegistration(embeddableClass = DaySeconds.class, instantiator = DaySecondsInstantiator.class)
@NamedInterface("adapter.out.persistence")
package com.dispatchflow.shared.adapter.out.persistence;

import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.TimeWindow;
import org.hibernate.annotations.EmbeddableInstantiatorRegistration;
import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
