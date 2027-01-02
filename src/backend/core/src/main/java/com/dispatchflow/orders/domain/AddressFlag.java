package com.dispatchflow.orders.domain;

/**
 * A doubt about a customer's location, which the dispatcher sees before a solve (FR-63, DL §17). A
 * flag never stops the solve (FR-216), and a hand-placed location clears every flag (FR-217).
 */
public enum AddressFlag {
    /**
     * The geocoder found no match, or the lookup was given up after failing for 24 hours (FR-63,
     * FR-64).
     */
    NO_MATCH,
    /**
     * The geocoder placed the address only roughly: it is unsure of the house, or found only the
     * street or the town (FR-63, ADR-173).
     */
    PARTIAL_MATCH,
    /** The geocoder found two or more places that fit about equally well (FR-63, ADR-173). */
    AMBIGUOUS_MATCH,
    /** The geocoded point lies outside the service area (FR-63, FR-320). */
    OUTSIDE_SERVICE_AREA,
    /** The geocoded point is more than 300 m, a starting value, from the nearest road (FR-63). */
    FAR_FROM_ROAD,
    /** An import created the customer, so its location is to be checked by hand (FR-311). */
    CREATED_BY_IMPORT
}
