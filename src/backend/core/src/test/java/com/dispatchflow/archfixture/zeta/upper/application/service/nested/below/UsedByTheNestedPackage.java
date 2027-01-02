package com.dispatchflow.archfixture.zeta.upper.application.service.nested.below;

/**
 * Rule 7: a type of a concept package that the package above it uses, and that uses nothing of the
 * package above.
 */
public record UsedByTheNestedPackage(int count) {}
