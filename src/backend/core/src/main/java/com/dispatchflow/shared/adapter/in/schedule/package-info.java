/**
 * The kernel's timed triggers (ADR-130, ADR-166). {@code EventPublicationRetries} sends a failed
 * event to its listener again and deletes the old records of delivered events (ADR-064). Both run
 * behind {@code SchedulingConfiguration}'s gate, as every module's scheduled jobs do.
 */
@NullMarked
package com.dispatchflow.shared.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
