package com.dispatchflow.archfixture.zeta.lower.application.service;

import com.dispatchflow.archfixture.zeta.upper.application.api.UpperFacts;

/**
 * Rule 2: {@code lower} has no arrow to {@code upper}, so {@code lower} must not depend on
 * {@code upper}, not even on its api, which rule 1 alone would allow.
 */
public record LowerReachesUp(UpperFacts upper) {}
