package com.dispatchflow.messaging.application.port.out;

import com.dispatchflow.messaging.domain.message.ProviderReference;
import java.util.Objects;

/**
 * What the SMS provider answered a send (DL §9.5): accepted with its reference, refused, or unknown
 * after a timeout or a broken call (NFR-198). The sender calls {@code
 * StopMessages.markAccepted}, {@code dropRefused} or {@code markOutcomeUnknown} to match.
 *
 * <p>To Be Implemented.
 */
public sealed interface SendAnswer {

    /**
     * The provider accepted the message.
     *
     * <p>To Be Implemented.
     *
     * @param reference the provider's identifier for it
     */
    record Accepted(ProviderReference reference) implements SendAnswer {

        /** Checks the reference is present. */
        public Accepted {
            Objects.requireNonNull(reference, "reference");
        }
    }

    /**
     * The provider refused the message.
     *
     * <p>To Be Implemented.
     */
    record Refused() implements SendAnswer {}

    /**
     * The call timed out or broke, so whether the message left is unknown (NFR-198).
     *
     * <p>To Be Implemented.
     */
    record Unknown() implements SendAnswer {}
}
