package com.dispatchflow.access.domain.session;

import java.time.Instant;
import java.util.Objects;

/** Where a session stands (DL §4.1, §9.7): live until it is revoked, and then for good. */
public sealed interface SessionState {

    /**
     * The session has not been revoked (NFR-22). Its refresh can still be refused, for an expired
     * token or because its account's sessions were revoked.
     */
    record Live() implements SessionState {}

    /**
     * The session was revoked: signed out (NFR-89), revoked by a reused refresh token (NFR-88,
     * NFR-178), ended with its account's sessions (NFR-90, NFR-177), or revoked by the server step
     * run after a restore (NFR-252).
     *
     * @param at when
     */
    record Revoked(Instant at) implements SessionState {

        /** Checks the time is present. */
        public Revoked {
            Objects.requireNonNull(at, "at");
        }
    }
}
