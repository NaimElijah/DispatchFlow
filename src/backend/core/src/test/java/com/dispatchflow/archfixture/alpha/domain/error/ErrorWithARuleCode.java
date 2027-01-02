package com.dispatchflow.archfixture.alpha.domain.error;

import com.dispatchflow.shared.DomainError;

/**
 * Allowed: inside a DispatchFlow value, such as {@link RuleCode}, only a value marked as personal
 * data is refused, so the String it wraps passes.
 */
public record ErrorWithARuleCode(RuleCode rule) implements DomainError {}
