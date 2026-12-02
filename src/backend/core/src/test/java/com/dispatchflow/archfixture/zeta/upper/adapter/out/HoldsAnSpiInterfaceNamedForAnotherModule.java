package com.dispatchflow.archfixture.zeta.upper.adapter.out;

import com.dispatchflow.archfixture.zeta.lower.application.spi.PeerUsage;

/**
 * Rule 23: rule 1's case, from an adapter. {@code upper} implements interfaces of {@code lower}'s
 * spi, but the arrow of {@code PeerUsage} names {@code peer}, so no class of {@code upper} may
 * depend on it, though Spring Modulith's {@code "lower :: spi"} would let it.
 */
public record HoldsAnSpiInterfaceNamedForAnotherModule(PeerUsage usage) {}
