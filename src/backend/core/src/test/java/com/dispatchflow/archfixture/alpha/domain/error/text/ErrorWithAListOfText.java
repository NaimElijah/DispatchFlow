package com.dispatchflow.archfixture.alpha.domain.error.text;

import com.dispatchflow.shared.DomainError;
import java.util.List;

/** ADR-106: an error parameter carries no free text. */
public record ErrorWithAListOfText(List<String> reasons) implements DomainError {}
