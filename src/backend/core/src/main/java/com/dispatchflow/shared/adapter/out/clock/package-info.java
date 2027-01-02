/**
 * The clock adapter every module shares (ADR-130): implements {@code Clock} with the system clock.
 * A clock that the end-to-end tests can set goes here once the end-to-end profile is built
 * (NFR-175).
 */
@NullMarked
@NamedInterface("adapter.out.clock")
package com.dispatchflow.shared.adapter.out.clock;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
