package com.dispatchflow.liveops.domain.delivery;

/** Customers &amp; Orders' answer on whether an order may be left at the door (FR-364, FR-366). */
public enum LeaveAtDoor {
    /** The order is marked as one that may be left at the door (FR-364). */
    ALLOWED,
    /** The order is not so marked, so it is never recorded as left at the door (FR-366). */
    NOT_ALLOWED
}
