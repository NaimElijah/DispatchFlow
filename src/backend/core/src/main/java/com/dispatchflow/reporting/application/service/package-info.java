/**
 * Reporting's use cases (DL §4.7, §13; TS §6.2): the listeners that compute and recompute a
 * published plan's baseline ({@code ComputeBaseline}, {@code RecomputeBaseline}), and the query
 * class of the daily summary and the baseline comparison ({@code SummaryQueries}). Reporting has no
 * API of its own and raises no event (DL §7.2). It reads other modules only through its own read
 * port, {@code ReportingViews}, over the views they publish, and calls none of their Java APIs to
 * read them (ADR-041, ADR-109).
 *
 * <p>A listener reads the baseline's inputs in one transaction, solves with none open, and stores
 * the answer in another (DL §6.3, ADR-129). Each use case and query method throws until it is
 * built.
 */
@NullMarked
package com.dispatchflow.reporting.application.service;

import org.jspecify.annotations.NullMarked;
