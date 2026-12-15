package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/** Rule: a stored form's fields are private, so no class writes its columns directly (ADR-178). */
@Embeddable
public class StoredFormWithAnOpenField {

    String code = "";

    protected StoredFormWithAnOpenField() {}

    /**
     * The value it stores.
     *
     * @return the stored code
     */
    public String code() {
        return code;
    }
}
