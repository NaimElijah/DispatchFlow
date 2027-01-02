/**
 * The ports and errors every module's application layer shares (DL §2.3 rule 5, TS §2.1 rule 3,
 * TS §6.4): the {@link com.dispatchflow.shared.application.Clock}, the {@link
 * com.dispatchflow.shared.application.IdGenerator}, the listeners' idempotency record {@link
 * com.dispatchflow.shared.application.ProcessedEvents} (DL §7.3), and the two errors every module
 * shares, {@link com.dispatchflow.shared.application.NotFound} (404) and {@link
 * com.dispatchflow.shared.application.StaleVersion} (412 to {@code If-Match} or {@code
 * If-None-Match}, 409 to a version sent in the body, or 503 after three retries for a call that
 * sent none, ADR-121, ADR-140). {@link com.dispatchflow.shared.application.ApplicationRefusal}
 * marks the application's refusals that the audit records.
 *
 * <p>It sits under the kernel, so the ArchUnit purity rules check it with the kernel: it imports
 * only the JDK, JSpecify and the kernel, with Spring Modulith's annotation on this file alone. A
 * change here needs the agreement of every module's owner (DL §2.3 rule 5). It is the kernel's
 * named interface {@code application}, through which Spring Modulith lets the modules reach it
 * (ADR-120 decision 2, ADR-166).
 */
@NullMarked
@NamedInterface("application")
package com.dispatchflow.shared.application;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
