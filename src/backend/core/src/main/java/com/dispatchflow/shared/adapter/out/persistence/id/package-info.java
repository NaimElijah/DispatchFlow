/**
 * The converters of 14 of the kernel's 15 typed IDs. Each stores an attribute of its type, which
 * refers to a record, as a {@code uuid} column; an entity's own key is a plain {@code UUID} field
 * (ADR-126). No stored attribute has the type {@code AlertId} or {@code ImportBatchId} today.
 * {@code DayRosterId} has no converter: a roster's own key is a plain {@code UUID}, and an audit
 * record names a roster by its kind and a plain {@code UUID} (ADR-220).
 */
@NullMarked
package com.dispatchflow.shared.adapter.out.persistence.id;

import org.jspecify.annotations.NullMarked;
