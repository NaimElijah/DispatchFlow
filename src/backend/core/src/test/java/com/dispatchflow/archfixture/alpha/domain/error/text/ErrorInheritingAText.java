package com.dispatchflow.archfixture.alpha.domain.error.text;

import com.dispatchflow.shared.DomainError;

/** ADR-106: free text inherited from a supertype. */
public final class ErrorInheritingAText extends AbstractReasonedError implements DomainError {

    /**
     * Creates the error with the free text it inherits.
     *
     * @param reason the text its supertype keeps
     */
    public ErrorInheritingAText(String reason) {
        super(reason);
    }
}
