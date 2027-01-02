package com.dispatchflow.archfixture.alpha.domain;

import com.dispatchflow.shared.DomainError;

/** Errors whose codes another fixture module repeats. */
public sealed interface AlphaError extends DomainError {

    /** DATE_FULL, a code that {@code BetaError} declares too. */
    record DateFull() implements AlphaError {}

    /** DATE_IN_PAST, a code that {@code BetaError} declares too and the allow-list admits. */
    record DateInPast() implements AlphaError {}
}
