package com.dispatchflow.archfixture.beta.domain;

import com.dispatchflow.shared.DomainError;

/**
 * DATE_FULL repeats AlphaError's with no allow-list entry; DATE_IN_PAST is allow-listed. SlotHeld's
 * refusal test sits in a subpackage, and SlotMissed's in a sibling package whose name extends this
 * one's.
 */
public sealed interface BetaError extends DomainError {

    /** DATE_FULL, which {@code AlphaError} declares too, with no allow-list entry. */
    record DateFull() implements BetaError {}

    /** DATE_IN_PAST, which {@code AlphaError} declares too and the allow-list admits. */
    record DateInPast() implements BetaError {}

    /** Has no refusal test: the helper named after it runs nothing. */
    record BetaOnly() implements BetaError {}

    /**
     * A nested sealed group, whose errors the tests must find too: they take every class that is a
     * {@code DomainError}, however deeply nested.
     */
    sealed interface Scheduling extends BetaError {

        /** Has its refusal test in this package, in {@code BetaErrorRefusals}. */
        record SlotTaken() implements Scheduling {}

        /** Has no refusal test. */
        record SlotGone() implements Scheduling {}

        /** Has its refusal test in a subpackage, which counts. */
        record SlotHeld() implements Scheduling {}

        /** Has its refusal test only in a sibling package, which doesn't count. */
        record SlotMissed() implements Scheduling {}
    }
}
