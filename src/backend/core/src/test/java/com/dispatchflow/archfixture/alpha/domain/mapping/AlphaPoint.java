package com.dispatchflow.archfixture.alpha.domain.mapping;

import jakarta.persistence.Embeddable;

/**
 * Allowed: a record stored as an embeddable is a public value anyone may build, not a stored form.
 *
 * @param x the first coordinate
 * @param y the second coordinate
 */
@Embeddable
public record AlphaPoint(int x, int y) {}
