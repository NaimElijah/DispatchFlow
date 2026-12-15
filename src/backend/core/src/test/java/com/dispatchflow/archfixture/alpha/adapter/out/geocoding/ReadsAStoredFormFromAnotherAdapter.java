package com.dispatchflow.archfixture.alpha.adapter.out.geocoding;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: an outgoing adapter other than persistence never reads its module's stored forms (ADR-178).
 */
public final class ReadsAStoredFormFromAnotherAdapter {

    private ReadsAStoredFormFromAnotherAdapter() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
