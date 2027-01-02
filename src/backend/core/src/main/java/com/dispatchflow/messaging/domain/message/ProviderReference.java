package com.dispatchflow.messaging.domain.message;

import java.util.Objects;

/**
 * The SMS provider's identifier for a message it accepted, by which its delivery reports name the
 * message (NFR-199). It is opaque here: the provider adapter, once built, checks the identifier's
 * form.
 *
 * @param value the provider's identifier
 */
public record ProviderReference(String value) {

    /** Checks the identifier is present. */
    public ProviderReference {
        Objects.requireNonNull(value, "value");
    }
}
