package com.dispatchflow.archfixture.alpha.domain.enumstorage;

import com.dispatchflow.archfixture.alpha.domain.entity.EntityKind;
import jakarta.persistence.Embeddable;

/**
 * Rule: an embeddable's enum is stored by name too.
 *
 * @param kind the enum, with no {@code @Enumerated}
 */
@Embeddable
public record EmbedsAnEnumByPosition(EntityKind kind) {}
