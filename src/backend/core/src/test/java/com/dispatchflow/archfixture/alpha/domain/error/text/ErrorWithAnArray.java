package com.dispatchflow.archfixture.alpha.domain.error.text;

import com.dispatchflow.shared.DomainError;

/** ADR-106: no arrays in params. */
public record ErrorWithAnArray(int[] rows) implements DomainError {}
