package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Rule: a stored form has no public static factory, which would build one anywhere, even one that
 * takes no value (ADR-178).
 */
@Embeddable
public class StoredFormWithAPublicFactory {

    private String code = "";

    protected StoredFormWithAPublicFactory() {}

    /**
     * Builds an empty one from outside its aggregate, which the rule refuses.
     *
     * @return a stored form no aggregate made
     */
    public static StoredFormWithAPublicFactory none() {
        return new StoredFormWithAPublicFactory();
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
