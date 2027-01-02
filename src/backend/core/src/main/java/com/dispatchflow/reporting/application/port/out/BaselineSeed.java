package com.dispatchflow.reporting.application.port.out;

/**
 * The seed a baseline is solved with, Reporting's own, so the same orders, fleet, seed and budget give
 * the same baseline (FR-39, NFR-13). Reporting can't use Planning's seed, a domain type of another
 * module (DL §2.3 rule 1).
 *
 * <p>To Be Implemented.
 *
 * @param value the seed; the optimizer takes only 0 to 2,147,483,647
 */
public record BaselineSeed(long value) {}
