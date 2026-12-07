package com.dispatchflow.archfixture.alpha.adapter.out.persistence;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/** Allowed: a module's persistence adapter reads its own module's stored form (ADR-178). */
public final class ReadsItsModulesStoredForm {

    private ReadsItsModulesStoredForm() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
