package com.dispatchflow.liveops.domain;

/** Why a route keeps no position from a sender at a time (FR-328, NFR-30). */
public enum TrackingRefusal {
    /** The sender isn't the route's current driver, as after a hand-over (NFR-30). */
    NOT_THE_CURRENT_DRIVER,
    /** The driver was marked unavailable (NFR-30). */
    DRIVER_UNAVAILABLE,
    /**
     * The time is before the run's start, after its finish, or at least an hour past the end of the
     * driver's day: their shift end, or a later confirmed return time (FR-328, FR-394).
     */
    OUTSIDE_WINDOW
}
