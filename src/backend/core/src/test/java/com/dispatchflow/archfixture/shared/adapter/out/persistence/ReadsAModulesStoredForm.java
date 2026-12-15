package com.dispatchflow.archfixture.shared.adapter.out.persistence;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: the kernel's persistence adapter is no module's, so it reads no module's stored forms
 * (ADR-178).
 */
public final class ReadsAModulesStoredForm {

    private ReadsAModulesStoredForm() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
