/**
 * Access's timed triggers (ADR-130), once the nightly retention run is built: the nightly retention
 * steps {@code DropOldLinks}, {@code AnonymizeDeactivatedAccounts} and {@code PurgeSessions}.
 */
@NullMarked
package com.dispatchflow.access.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
