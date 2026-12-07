package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Allowed: a stored form opened to a view as ADR-178 opens one, a public type with a public getter.
 * Its protected constructor is Hibernate's, with no parameters; the package-private one is the shape
 * its aggregate builds it through; its field is private; and its public {@code equals(Object)}
 * compares, so it opens no way to change it.
 */
@Embeddable
public class StoredAlphaLine {

    private String code = "";

    protected StoredAlphaLine() {}

    StoredAlphaLine(String code) {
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

    @Override
    public boolean equals(Object other) {
        return other instanceof StoredAlphaLine line && line.code.equals(code);
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }
}
