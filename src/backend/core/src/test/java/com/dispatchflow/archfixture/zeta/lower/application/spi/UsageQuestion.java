package com.dispatchflow.archfixture.zeta.lower.application.spi;

/**
 * Rule 1: a record beside the spi interfaces, open to each module that an arrow names to implement
 * one of them.
 */
public record UsageQuestion(int thing) {}
