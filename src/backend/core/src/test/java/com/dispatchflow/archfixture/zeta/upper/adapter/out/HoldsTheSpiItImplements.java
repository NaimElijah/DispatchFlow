package com.dispatchflow.archfixture.zeta.upper.adapter.out;

import com.dispatchflow.archfixture.zeta.lower.application.spi.LowerUsage;
import com.dispatchflow.archfixture.zeta.lower.application.spi.UsageQuestion;

/**
 * Rule 23: an adapter of {@code upper} may use the interface the arrow names {@code upper} to
 * implement, and the records beside it.
 */
public record HoldsTheSpiItImplements(LowerUsage usage, UsageQuestion question) {}
