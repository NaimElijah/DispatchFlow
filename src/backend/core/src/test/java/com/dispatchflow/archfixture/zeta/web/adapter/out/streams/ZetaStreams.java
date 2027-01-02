package com.dispatchflow.archfixture.zeta.web.adapter.out.streams;

/**
 * An adapter of {@code web}, which is no module: rule 10 lets other adapters use it, while rules 2
 * and 11 still keep modules and shared adapters from it.
 */
public record ZetaStreams(int open) {}
