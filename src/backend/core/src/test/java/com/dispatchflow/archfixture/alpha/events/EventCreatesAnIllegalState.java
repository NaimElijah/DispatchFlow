package com.dispatchflow.archfixture.alpha.events;

/** Rule 5 covers events too. */
public record EventCreatesAnIllegalState(int amount) {

    /**
     * Creates the event.
     *
     * @throws IllegalStateException when the amount is negative, which rule 5 refuses in an events
     *     package
     */
    public EventCreatesAnIllegalState {
        if (amount < 0) {
            throw new IllegalStateException("negative");
        }
    }
}
