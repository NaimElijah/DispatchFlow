/**
 * The fixtures of {@code PersistenceRules} (ADR-126): an aggregate and its child mapped as the
 * rules ask, and one entity for each way to break a rule. The entities that break the schema, enum
 * and relationship rules sit in {@code schema}, {@code enumstorage} and {@code relationship}
 * (ADR-125).
 */
@NullMarked
package com.dispatchflow.archfixture.alpha.domain.entity;

import org.jspecify.annotations.NullMarked;
