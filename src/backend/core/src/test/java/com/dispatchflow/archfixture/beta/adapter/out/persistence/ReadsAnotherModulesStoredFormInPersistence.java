package com.dispatchflow.archfixture.beta.adapter.out.persistence;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: a persistence adapter reads only its own module's stored forms; another module's data comes
 * through that module's api or spi (ADR-178, ADR-041).
 */
public final class ReadsAnotherModulesStoredFormInPersistence {

    private ReadsAnotherModulesStoredFormInPersistence() {}

    static String read(StoredAlphaLine line) {
        return line.code();
    }
}
