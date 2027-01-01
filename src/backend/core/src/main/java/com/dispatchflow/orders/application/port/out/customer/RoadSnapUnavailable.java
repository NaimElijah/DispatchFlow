package com.dispatchflow.orders.application.port.out.customer;

import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import java.util.Objects;

/**
 * The road network, OSRM, couldn't be reached, refused a snap (finding the road nearest a point)
 * or gave an answer that can't be read (FR-63). It is not a domain refusal: the geocoding job
 * catches it as it catches {@link GeocoderUnavailable}, leaves the request in the outbox and tries
 * it again 15 minutes or more later, for 24 hours (FR-64, DL §12). Its message never holds the
 * point (NFR-19), and it carries no cause, since an I/O or parsing error's message can quote what
 * was sent or answered.
 */
public final class RoadSnapUnavailable extends RuntimeException {

    /**
     * Creates the error.
     *
     * @param reason what failed, such as a timeout or OSRM's status code; never the point
     */
    public RoadSnapUnavailable(String reason) {
        super(Objects.requireNonNull(reason, "reason"));
    }
}
