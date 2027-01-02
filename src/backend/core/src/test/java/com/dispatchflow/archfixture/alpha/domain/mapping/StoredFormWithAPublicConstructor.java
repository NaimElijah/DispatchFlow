package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Rule: a stored form has no public constructor, so no class outside its package can build one
 * (ADR-178).
 */
@Embeddable
public class StoredFormWithAPublicConstructor {

    private String code = "";

    protected StoredFormWithAPublicConstructor() {}

    /**
     * Builds one from outside its aggregate, which the rule refuses.
     *
     * @param code the value to store
     */
    public StoredFormWithAPublicConstructor(String code) {
        this.code = code;
    }

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }
}
