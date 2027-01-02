package com.dispatchflow.archfixture.zeta;

import com.dispatchflow.archfixture.zeta.lower.application.service.LowerFactsService;
import com.dispatchflow.archfixture.zeta.upper.application.service.UpperUseCase;

/**
 * Rule 2: a class in the root's own package belongs to no module, so rule 2 lets it use any module.
 * Rule 19 flags it all the same: the root depends on nothing below it (ADR-147).
 */
public record ZetaApplication(UpperUseCase upper, LowerFactsService lower) {}
