package com.dispatchflow.archfixture.alpha.domain.error.text;

import com.dispatchflow.shared.DomainError;

/** ADR-106: an error parameter carries no free text. */
public record ErrorWithAText(String reason) implements DomainError {}
