package com.dispatchflow.orders.domain;

/** How well the geocoder matched an address, as FR-63 distinguishes it. */
public enum MatchQuality {
    /**
     * The geocoder placed the house with confidence, at the house's own point or interpolated along
     * its street (ADR-173).
     */
    EXACT,
    /**
     * The geocoder placed the address only roughly: it is unsure of the house, or found only the
     * street or the town (FR-63, ADR-173).
     */
    PARTIAL,
    /**
     * The geocoder found two or more places that fit about equally well, and returned the
     * best-scored one (FR-63, ADR-173).
     */
    AMBIGUOUS
}
