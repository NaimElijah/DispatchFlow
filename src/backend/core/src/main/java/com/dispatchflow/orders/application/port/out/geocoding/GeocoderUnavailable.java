package com.dispatchflow.orders.application.port.out.geocoding;

import java.util.Objects;

/**
 * The geocoding provider couldn't be reached, refused the call or gave an answer that can't be read
 * (FR-64). It is not a domain refusal: the geocoding job catches it, leaves the request in the
 * outbox and tries it again 15 minutes or more later, for 24 hours (DL §12). Its message never
 * holds the address looked up (NFR-19).
 */
public final class GeocoderUnavailable extends RuntimeException {

    /**
     * Creates the error.
     *
     * @param reason what failed, such as a timeout or the provider's status code; never the address
     */
    public GeocoderUnavailable(String reason) {
        super(Objects.requireNonNull(reason, "reason"));
    }
}
