/**
 * DispatchFlow's core backend: the REST API and the system of record. Each business context is a
 * module package below this one: {@code access}, {@code audit}, {@code fleet}, {@code liveops},
 * {@code messaging}, {@code orders}, {@code planning} and {@code reporting} (DL §2.1). {@code
 * shared} holds the kernel and what every module shares beside it, and {@code web} the web concerns
 * of the whole application (ADR-140).
 *
 * <p>This package itself holds what starts and configures the core: the application class, the
 * {@code migrate} and {@code schema-draft} commands, the startup check of the database session, the
 * configuration of the asynchronous listeners and scheduled jobs, and the condition that keeps the
 * stand-ins to the {@code dev} and {@code test} profiles. No production class here uses a class of
 * a module, of {@code shared} or of {@code web} ({@code ApplicationRules} rule 19).
 */
@NullMarked
package com.dispatchflow;

import org.jspecify.annotations.NullMarked;
