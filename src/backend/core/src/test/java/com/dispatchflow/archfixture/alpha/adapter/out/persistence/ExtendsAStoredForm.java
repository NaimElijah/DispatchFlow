package com.dispatchflow.archfixture.alpha.adapter.out.persistence;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;

/**
 * Rule: no class extends a stored form, even in its module's persistence adapter, because a subclass
 * reaches the protected constructor Hibernate needs (ADR-178).
 */
public class ExtendsAStoredForm extends StoredAlphaLine {}
