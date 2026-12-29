package com.dispatchflow.orders.adapter.out.geocoding.esri;

import java.util.Objects;

/**
 * One candidate of Esri's {@code findAddressCandidates} answer, as {@link EsriClient} reads it:
 * WGS 84 degrees, where Esri's {@code location.x} is the longitude and {@code location.y} the
 * latitude (ADR-200). It holds a point, so it prints redacted.
 *
 * @param longitude Esri's {@code location.x}
 * @param latitude Esri's {@code location.y}
 * @param score Esri's {@code score}, 0 to 100, possibly with decimals
 * @param addrType Esri's {@code Addr_type}, such as {@code PointAddress}
 */
record EsriCandidate(double longitude, double latitude, double score, String addrType) {

    /** Checks the answer type is present. */
    EsriCandidate {
        Objects.requireNonNull(addrType, "addrType");
    }

    /**
     * A form that hides the point.
     *
     * @return {@code EsriCandidate[redacted]}
     */
    @Override
    public String toString() {
        return "EsriCandidate[redacted]";
    }
}
