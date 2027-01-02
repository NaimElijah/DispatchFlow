/**
 * Live Operations' timed triggers (ADR-130), once the minute alerts and the nightly retention run
 * are built: the minute jobs {@code AlertRoutesNotStarted}, {@code AlertStopsAtRisk} and {@code
 * AlertUnconfirmedChanges}, and {@code EraseExpiredExecutionData} at 03:00.
 */
@NullMarked
package com.dispatchflow.liveops.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
