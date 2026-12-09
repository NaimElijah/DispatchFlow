package com.dispatchflow.archfixture.alpha.domain.mapping;

/**
 * Allowed: a module's domain holds its own module's stored form, as an aggregate does (ADR-178).
 *
 * @param line its module's stored form
 */
public record HoldsItsModulesStoredForm(StoredAlphaLine line) {}
