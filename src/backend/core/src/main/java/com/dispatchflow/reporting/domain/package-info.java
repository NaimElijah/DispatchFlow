/**
 * The Reporting context's domain (DL §4.7): the baseline each published plan is compared with
 * (FR-39), and the on-time rates of the daily summary and the comparison (FR-264, FR-266), with
 * their values and named errors ({@link com.dispatchflow.reporting.domain.ReportingError}). ADR-109
 * records the readings no document settled.
 *
 * <p>The {@code Baseline} aggregate, with the figures it compares and the withdrawals, sits in
 * {@code baseline} (ADR-125). This package holds the named errors, the on-time rates, the cancelled
 * orders they leave out, and the planned orders and stop results they count. The baseline uses the
 * planned orders, the planned on-time rate and the cancelled orders; this package imports nothing
 * from {@code baseline}.
 *
 * <p>It is pure (DL §3.9): it imports only the JDK, JSpecify, the shared kernel and, in {@code
 * baseline}, the Jakarta Persistence annotations that map it (ADR-126). It takes {@code now} and
 * every fact from another context as its own values (DL §2.3, rule 1). Reporting raises no event
 * (DL §7.2), so it has no {@code events} package.
 */
@NullMarked
package com.dispatchflow.reporting.domain;

import org.jspecify.annotations.NullMarked;
