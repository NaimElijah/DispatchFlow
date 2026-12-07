package com.dispatchflow.archfixture.alpha.application;

import com.dispatchflow.archfixture.alpha.domain.mapping.AlphaPoint;

/** Allowed: any layer reads a record embeddable, which is a public value, not a stored form (ADR-178). */
public final class ReadsARecordEmbeddable {

    private ReadsARecordEmbeddable() {}

    static int read(AlphaPoint point) {
        return point.x();
    }
}
