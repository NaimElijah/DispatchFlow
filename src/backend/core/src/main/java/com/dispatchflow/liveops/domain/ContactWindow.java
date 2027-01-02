package com.dispatchflow.liveops.domain;

import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.Objects;

/**
 * The time span that decides whether a late report is held for the dispatcher: a report that would
 * move a stop off another route, or override a cancellation, is held when the reporting account
 * made contact inside the span (BR-132, BR-133). Both ends are included (ADR-107). {@link
 * CorrectedTime#contactWindow()} builds it. Once drivers' reports are built, {@code ReportStop}
 * asks Access's {@code SessionContacts} for the account's contacts in it.
 *
 * @param from the first instant of the window
 * @param to the last instant of the window, not before {@code from}
 */
public record ContactWindow(Instant from, Instant to) {

    /**
     * Checks the ends.
     *
     * @throws StoredStateInvalid when {@code to} is before {@code from}; {@link
     *     CorrectedTime#contactWindow()} never builds such a window
     */
    public ContactWindow {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (to.isBefore(from)) {
            throw new StoredStateInvalid(ContactWindow.class, "a contact window ends no earlier than it starts");
        }
    }

    /**
     * Whether an instant falls in the window, both ends included.
     *
     * @param instant the instant
     * @return {@code true} when it is at or after {@code from} and at or before {@code to}
     */
    public boolean contains(Instant instant) {
        return !instant.isBefore(from) && !instant.isAfter(to);
    }
}
