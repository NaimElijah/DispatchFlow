/**
 * The Access context's events, its published language (DL §7.2, §7.3). They carry kernel IDs and
 * {@code Instant}s only: never an email address, a hash or a token.
 */
@NullMarked
@NamedInterface("events")
package com.dispatchflow.access.events;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
