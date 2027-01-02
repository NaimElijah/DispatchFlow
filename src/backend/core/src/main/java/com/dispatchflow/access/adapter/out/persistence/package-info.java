/**
 * Access's persistence adapter (ADR-126, ADR-127): the JPA implementations of the repositories of
 * {@code UserAccount}, {@code Session} and {@code CompanyProfile}, over the tables of the {@code
 * access} schema, and the auto-applied converters of Access's single-column values.
 *
 * <p>ADR-130 decision 4 also gives it ports that no class implements yet: {@code AccessViews},
 * {@code PushTokens}, {@code RevocationCache} and {@code RecoveryEmailCap}. The cache belongs here
 * because, once it is built, the repositories answer the token check through its loader, and its
 * evictions reach every other core process through PostgreSQL (ADR-131). The cap counts the Israel
 * day's recovery links under a lock keyed by the day (ADR-131).
 *
 * <p>Hibernate reads the registration below when it scans this package, so a stored {@code
 * DefaultWindow} is rebuilt through {@code StoredStateInvalid.restoreOrThrow}. {@code
 * EmailSetByAnother} can't refuse a stored value, and the migration's {@code CHECK} keeps its
 * columns whole, so Hibernate builds it through its canonical constructor and needs none.
 */
@NullMarked
@EmbeddableInstantiatorRegistration(
        embeddableClass = DefaultWindow.class,
        instantiator = DefaultWindowInstantiator.class)
package com.dispatchflow.access.adapter.out.persistence;

import com.dispatchflow.access.domain.companyprofile.DefaultWindow;
import org.hibernate.annotations.EmbeddableInstantiatorRegistration;
import org.jspecify.annotations.NullMarked;
