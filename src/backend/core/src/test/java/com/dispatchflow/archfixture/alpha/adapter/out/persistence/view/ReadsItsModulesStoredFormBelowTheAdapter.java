package com.dispatchflow.archfixture.alpha.adapter.out.persistence.view;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Allowed: a package below a module's persistence adapter reads its own module's stored form, as a
 * view adapter in its own package would (ADR-178).
 */
public final class ReadsItsModulesStoredFormBelowTheAdapter {

    private ReadsItsModulesStoredFormBelowTheAdapter() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
