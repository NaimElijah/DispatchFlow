/**
 * The shared kernel: the typed IDs of the aggregates and entities that another context names, the
 * ten values that mean the same everywhere, {@link Attempt} among them (ADR-111), the one rule for
 * free text ({@link PlainText}, ADR-106), and the building blocks every module's domain is made of
 * (DL §2.3 rule 5, §3). The
 * ports and errors every module's application layer shares live in their own package, {@code
 * shared.application}, which no domain type may import (ADR-120).
 *
 * <p>It is pure: it imports only the JDK, JSpecify and libphonenumber, and carries only the
 * persistence annotations ADR-126 allows, with Spring Modulith's on this file alone (ADR-166), and
 * the ArchUnit purity rules check it with every module's domain (DL §3.9). The persistence adapter
 * beside it, {@code shared.adapter.out.persistence}, is no part of it, and it uses none of that
 * adapter's classes. A change here needs the agreement of every module's owner (DL §2.3 rule 5).
 *
 * <p>To Spring Modulith it is a module that uses no other (ADR-166). Its root carries no named
 * interface, so the root's public types are the interface every module uses; each package beside
 * it that a module or {@code web} touches is a named interface of its own, since one covers no
 * subpackage. So the kernel's types stay in this one package.
 */
@NullMarked
@ApplicationModule(allowedDependencies = {})
package com.dispatchflow.shared;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
