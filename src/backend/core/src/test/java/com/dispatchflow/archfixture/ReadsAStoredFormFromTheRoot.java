package com.dispatchflow.archfixture;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/** Rule: a class in the root package belongs to no module, so it reads no stored form (ADR-178). */
public final class ReadsAStoredFormFromTheRoot {

    private ReadsAStoredFormFromTheRoot() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
