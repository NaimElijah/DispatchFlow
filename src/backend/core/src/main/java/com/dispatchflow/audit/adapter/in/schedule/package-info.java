/**
 * Audit's timed trigger (ADR-130), once the nightly retention run is built: the nightly retention
 * step {@code PurgeExpiredAuditRecords}, at 03:00.
 */
@NullMarked
package com.dispatchflow.audit.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
