package com.dispatchflow.archfixture.alpha.application;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/** Rule: only a module's domain and persistence adapter read its stored forms (ADR-178). */
public final class ReadsAStoredFormOutsidePersistence {

    private ReadsAStoredFormOutsidePersistence() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
