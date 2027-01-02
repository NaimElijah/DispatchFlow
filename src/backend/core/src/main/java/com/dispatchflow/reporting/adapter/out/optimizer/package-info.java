/**
 * Reporting's optimizer adapter (ADR-130), once the baseline solve is built: implements {@code
 * BaselinePlanner} over the shared optimizer client. It is Reporting's own: no adapter uses another
 * module's, and Reporting uses no Planning class but its events.
 */
@NullMarked
package com.dispatchflow.reporting.adapter.out.optimizer;

import org.jspecify.annotations.NullMarked;
