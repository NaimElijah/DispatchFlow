package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.ServiceArea;

/**
 * Gives the company's service area (FR-320): the company's area within the OpenStreetMap road data,
 * or the whole extract until a company is known. In the Alpha it is a boundary file read at
 * startup; later the monthly road-data build produces it.
 *
 * <p>A hand-placed location must lie inside the area, and a geocoded one outside it is flagged
 * (FR-63). Once re-optimization is built, Planning also asks whether a vehicle's position lies
 * inside it (ADR-050).
 */
public interface ServiceAreas {

    /**
     * The service area now.
     *
     * @return the area in force now
     */
    ServiceArea getCurrent();
}
