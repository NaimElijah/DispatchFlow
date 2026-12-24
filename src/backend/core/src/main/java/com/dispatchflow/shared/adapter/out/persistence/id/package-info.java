/**
 * The converters of 14 of the kernel's 15 typed IDs, each stored as a {@code uuid} column where it
 * points to another aggregate (ADR-126). {@code DayRosterId} has none, because no table points to a
 * roster by it: a roster's own key is a plain {@code UUID}.
 */
@NullMarked
package com.dispatchflow.shared.adapter.out.persistence.id;

import org.jspecify.annotations.NullMarked;
