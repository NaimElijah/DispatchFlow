/**
 * The Live Operations context's published events (DL §7.3): past-tense records that carry only
 * kernel types, {@code Instant}s, numbers, yes/no flags and this package's own enums, never a
 * reason's text, a proof or a note: {@link com.dispatchflow.liveops.events.RouteStarted}, {@link
 * com.dispatchflow.liveops.events.OutcomeRecorded} and {@link
 * com.dispatchflow.liveops.events.PutBackSuperseded} (ADR-107). A correction raises no {@code
 * OutcomeRecorded}, since it sends no message (FR-374); the one event it can raise is {@code
 * PutBackSuperseded}, for a failed stop corrected to delivered after its order was put back
 * (FR-404).
 */
@NullMarked
@NamedInterface("events")
package com.dispatchflow.liveops.events;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
