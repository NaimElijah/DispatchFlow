package com.dispatchflow.planning.application.port.out;

import java.util.Objects;

/**
 * The road network, OSRM, gave no usable answer: it couldn't be reached, refused the call, or
 * answered what can't be read (FR-65, TS §6.4). It is not a domain refusal: a solve job's worker
 * fails the job as <em>road network unavailable</em>, an evaluation's caller asks {@code
 * FeasibilityChecker.createUnavailableEvaluation} instead, and a query lets it fail the call, which
 * the web adapter answers as 503 with {@link #CODE}. Its message never holds a point (NFR-19), and
 * it has no cause: the adapter logs the failure's types and frames alone.
 */
public final class RoadNetworkUnavailable extends RuntimeException {

    /** The stable code a client acts on, in the answer to a call that needed the road network. */
    public static final String CODE = "ROAD_NETWORK_UNAVAILABLE";

    /**
     * Creates the error.
     *
     * @param reason what failed, such as a timeout or OSRM's status code; never a point
     */
    public RoadNetworkUnavailable(String reason) {
        super(Objects.requireNonNull(reason, "reason"));
    }

    /**
     * The error's stable code (ADR-120 decision 7).
     *
     * @return {@link #CODE}
     */
    public String code() {
        return CODE;
    }
}
