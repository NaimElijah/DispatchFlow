package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Rule: a stored form's only protected constructor is Hibernate's, with no parameters, since a
 * subclass anywhere reaches a protected one (ADR-178).
 */
@Embeddable
public class StoredFormWithAProtectedConstructorTakingAValue {

    private String code = "";

    protected StoredFormWithAProtectedConstructorTakingAValue() {}

    protected StoredFormWithAProtectedConstructorTakingAValue(String code) {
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
