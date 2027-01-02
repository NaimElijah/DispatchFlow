package com.dispatchflow.archfixture.alpha.domain.personal;

import com.dispatchflow.shared.PersonalData;

/**
 * A personal value that {@link Recipient} holds behind a sealed interface and {@link Recipients}
 * in an array.
 */
public record Name(String value) implements PersonalData {

    @Override
    public String toString() {
        return "Name[redacted]";
    }
}
