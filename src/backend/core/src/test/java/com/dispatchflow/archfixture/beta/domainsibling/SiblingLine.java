package com.dispatchflow.archfixture.beta.domainsibling;

import jakarta.persistence.Embeddable;

/**
 * Allowed: an embeddable class in a package whose name only begins like {@code domain} is no module's
 * domain, so it is not a stored form (ADR-178).
 */
@Embeddable
public class SiblingLine {

    private String code = "";

    protected SiblingLine() {}

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }
}
