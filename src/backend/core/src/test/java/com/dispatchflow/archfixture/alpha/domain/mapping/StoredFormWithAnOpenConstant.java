package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/** Rule: every field of a stored form is private, a static one too (ADR-178). */
@Embeddable
public class StoredFormWithAnOpenConstant {

    static final String DEFAULT_CODE = "";

    private String code = DEFAULT_CODE;

    protected StoredFormWithAnOpenConstant() {}

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }
}
