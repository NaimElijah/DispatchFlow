/**
 * Reporting's configuration adapter (ADR-121 decision 1, ADR-131), once the baseline's travel
 * inputs are built: it implements a port of Reporting's own that reads the scoring rates its
 * baseline needs, bound to the same configuration as Planning's {@code SolveConfiguration}. That
 * port is not declared yet.
 */
@NullMarked
package com.dispatchflow.reporting.adapter.out.config;

import org.jspecify.annotations.NullMarked;
