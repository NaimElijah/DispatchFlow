package com.dispatchflow.liveops.events;

/**
 * What a stop's outcome is (DL §17, BR-87). A driver can't change it once recorded; a dispatcher
 * can correct it (BR-18).
 */
public enum OutcomeKind {
    /** The goods reached the recipient, or were left at the door (FR-29, FR-366). */
    DELIVERED,
    /** The stop could not be served, with a reason (FR-29, FR-242, BR-109). */
    FAILED
}
