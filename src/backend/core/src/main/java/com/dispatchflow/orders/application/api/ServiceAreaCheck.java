package com.dispatchflow.orders.application.api;

import com.dispatchflow.shared.GeoPoint;

/**
 * Whether a point lies inside the company's service area (FR-320). Customers &amp; Orders owns the
 * area: in the Alpha, the Be'er Sheva boundary read at startup, later what the monthly road-data
 * build produces. Once re-optimization is built, Planning asks it for each vehicle position it
 * sends: ADR-050 has the core compute each position's in-service-area flag, and the optimizer
 * treats a position outside the area as unusable.
 */
public interface ServiceAreaCheck {

    /**
     * Whether a point lies inside the current service area.
     *
     * @param point the point to place, such as a vehicle's last position
     * @return {@code true} when the area contains the point
     */
    boolean contains(GeoPoint point);
}
