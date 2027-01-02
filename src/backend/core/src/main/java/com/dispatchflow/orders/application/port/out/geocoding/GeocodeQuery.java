package com.dispatchflow.orders.application.port.out.geocoding;

import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * The text a geocoding provider is asked about, and the key its answer is cached under: a
 * normalized address (FR-398) with its apartment, floor, entrance and code details cut, so one
 * building shares one cache entry (NFR-288, ADR-173 decision 1). The cut also keeps door codes in
 * Israel, but it finds a code by a marker word before it, so a code written without one can still
 * be in the text (ADR-205). The geocoding adapter makes it; the cache port takes it, so it is a
 * value of the port, not of the adapter. It is personal data, so it prints redacted.
 *
 * @param text the cut text, never blank
 */
public record GeocodeQuery(String text) implements PersonalData {

    /**
     * Checks the text is present and holds more than whitespace.
     *
     * @throws IllegalArgumentException if the text is blank
     */
    public GeocodeQuery {
        Objects.requireNonNull(text, "text");
        if (text.isBlank()) {
            throw new IllegalArgumentException("A geocode query needs text");
        }
    }

    /**
     * A form that hides the address.
     *
     * @return {@code GeocodeQuery[redacted]}
     */
    @Override
    public String toString() {
        return "GeocodeQuery[redacted]";
    }
}
