package com.dispatchflow.orders.application.port.out.geocoding;

import com.dispatchflow.shared.PersonalData;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A provider's answer for one address, as the cache keeps it (FR-13, ADR-173 decision 3): our match,
 * with the provider's own answer type and score beside it, so a cached answer can be mapped again
 * without paying for it again (#175). The point is a customer's location, so it prints redacted.
 *
 * @param match the point and our match quality
 * @param answerType the provider's own kind of answer, such as Esri's {@code PointAddress}
 * @param answerScore the provider's score of the answer, or null when the provider gives none
 */
public record ProviderAnswer(
        GeocodeMatch match, String answerType, @Nullable Double answerScore) implements PersonalData {

    /** Checks the match and the answer type are present. */
    public ProviderAnswer {
        Objects.requireNonNull(match, "match");
        Objects.requireNonNull(answerType, "answerType");
    }

    /**
     * A form that hides the point.
     *
     * @return {@code ProviderAnswer[redacted]}
     */
    @Override
    public String toString() {
        return "ProviderAnswer[redacted]";
    }
}
