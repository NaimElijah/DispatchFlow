package com.dispatchflow.planning.events;

/** One of the two job queues a solve waits in (DL §17, BR-112, ADR-051). */
public enum Lane {
    /** Daily solves, which plan all of a date's routes before the plan is published. */
    DAILY,
    /** Re-optimizations of a published plan (FR-35). */
    REOPTIMIZATION
}
