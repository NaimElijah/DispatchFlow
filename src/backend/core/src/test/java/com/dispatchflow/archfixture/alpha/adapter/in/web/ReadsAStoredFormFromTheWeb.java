package com.dispatchflow.archfixture.alpha.adapter.in.web;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: a module's web adapter never reads its stored forms, which only its domain and its
 * persistence adapter read (ADR-178).
 */
public final class ReadsAStoredFormFromTheWeb {

    private ReadsAStoredFormFromTheWeb() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
