package com.dispatchflow.archfixture.beta.domain;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: a stored form stays inside its own module, even from another module's domain (ADR-178).
 *
 * @param line another module's stored form, which it must not hold
 */
public record ReadsAnotherModulesStoredForm(StoredAlphaLine line) {}
