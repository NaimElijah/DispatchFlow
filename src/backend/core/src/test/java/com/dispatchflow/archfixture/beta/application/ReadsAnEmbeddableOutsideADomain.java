package com.dispatchflow.archfixture.beta.application;

import com.dispatchflow.archfixture.beta.domainsibling.SiblingLine;

/** Allowed: any layer reads an embeddable declared outside a module's domain (ADR-178). */
public final class ReadsAnEmbeddableOutsideADomain {

    private ReadsAnEmbeddableOutsideADomain() {}

    static String read(SiblingLine line) {
        return line.code();
    }
}
