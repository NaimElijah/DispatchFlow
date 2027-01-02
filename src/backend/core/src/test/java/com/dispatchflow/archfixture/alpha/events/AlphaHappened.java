package com.dispatchflow.archfixture.alpha.events;

import com.dispatchflow.archfixture.shared.KernelValue;
import java.time.Instant;

/**
 * A clean record of an events package for rule 1: it depends only on the JDK, the kernel and its
 * own package.
 */
public record AlphaHappened(KernelValue value, AlphaEventKind kind, Instant at) {}
