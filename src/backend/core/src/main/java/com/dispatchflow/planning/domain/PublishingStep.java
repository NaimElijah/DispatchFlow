package com.dispatchflow.planning.domain;

/** BR-72's four publishing checks, in the order they run; publishing stops at the first that refuses. */
public enum PublishingStep {
    /** Every route's vehicle is available and its driver is the vehicle's, with the Driver role (BR-20, BR-63). */
    STAFFING,
    /**
     * Every uncancelled order of the date is served or dropped, none was placed after the solve's
     * request or changed while the plan was solving, and none the plan holds has left the date
     * (BR-22, BR-71, FR-317).
     */
    ORDERS,
    /** No flagged violation is open (BR-17). */
    VIOLATIONS,
    /**
     * The optimizer's re-check of this version ran and found nothing broken; a plan with no route
     * passes without it (BR-21, BR-67, BR-70).
     */
    RECHECK
}
