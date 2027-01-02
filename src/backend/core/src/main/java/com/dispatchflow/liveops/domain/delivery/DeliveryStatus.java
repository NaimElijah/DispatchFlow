package com.dispatchflow.liveops.domain.delivery;

/**
 * Where a stop's delivery stands, derived from its records (DL §9.3, BR-87): the effective outcome
 * first, then an open held report, then an arrival.
 */
public enum DeliveryStatus {
    /**
     * No outcome, open held report or arrival: nothing is recorded, or only held reports that a
     * dispatcher refused.
     */
    PENDING,
    /** The driver arrived, and there is no outcome and no report waiting. */
    ARRIVED,
    /** A report waits for a dispatcher's decision, and no outcome stands (BR-132). */
    HELD,
    /** The effective outcome is delivered. */
    DELIVERED,
    /** The effective outcome is failed. */
    FAILED
}
