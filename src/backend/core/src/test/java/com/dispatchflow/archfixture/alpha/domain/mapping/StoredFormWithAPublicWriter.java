package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Rule: a stored form has no public method that takes a value, so no class outside its package can
 * change one (ADR-178).
 */
@Embeddable
public class StoredFormWithAPublicWriter {

    private String code = "";

    protected StoredFormWithAPublicWriter() {}

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }

    /**
     * Changes the stored value from outside its aggregate, which the rule refuses.
     *
     * @param newCode the value to store instead
     */
    public void changeCode(String newCode) {
        this.code = newCode;
    }
}
