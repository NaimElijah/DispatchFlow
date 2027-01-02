package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Rule: a stored form has no public method that itself writes one of its fields, even one that
 * takes no value, since a class outside its package could then change one (ADR-178).
 */
@Embeddable
public class StoredFormWithAPublicReset {

    private String code = "";

    protected StoredFormWithAPublicReset() {}

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }

    /** Empties the stored value from outside its aggregate, which the rule refuses. */
    public void clear() {
        this.code = "";
    }
}
