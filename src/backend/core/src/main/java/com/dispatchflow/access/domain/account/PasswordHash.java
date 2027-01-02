package com.dispatchflow.access.domain.account;

import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * A password's hash, encoded by the hashing adapter once that adapter is built: salted, from a
 * function built for passwords, and opaque to the domain, which never hashes or compares a
 * password (NFR-36, DL §3.9).
 *
 * <p>{@link #toString()} hides it, so printing or logging this object never shows it (NFR-03).
 *
 * <p>It is a credential, not personal data, but it is marked {@link PersonalData} so the shape
 * rules keep it out of every error and event field, as they do personal values (ADR-106).
 *
 * @param value the encoded hash, in the adapter's own format
 */
public record PasswordHash(String value) implements PersonalData {

    /** Checks the hash is present. */
    public PasswordHash {
        Objects.requireNonNull(value, "value");
    }

    /**
     * A form that hides the hash.
     *
     * @return {@code PasswordHash[redacted]}
     */
    @Override
    public String toString() {
        return "PasswordHash[redacted]";
    }
}
