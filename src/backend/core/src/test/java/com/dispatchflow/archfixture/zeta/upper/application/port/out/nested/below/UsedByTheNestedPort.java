package com.dispatchflow.archfixture.zeta.upper.application.port.out.nested.below;

/**
 * Rule 7: a type of a concept package that the port package above it uses, and that uses nothing of
 * that port package.
 */
public record UsedByTheNestedPort(int count) {}
