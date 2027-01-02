package com.dispatchflow.archfixture.zeta.lower.events;

import com.dispatchflow.archfixture.zeta.shared.ZetaKernelValue;

/**
 * An event of the module {@code lower}, which the application layer of a module with an arrow to
 * {@code lower} may hear.
 */
public record LowerHappened(ZetaKernelValue value) {}
