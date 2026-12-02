/**
 * Planning's published language (DL §7.2, §7.3): the facts other modules hear about solves and
 * plans, and the small enums those facts and Planning's domain share. Events carry IDs, kernel
 * values, these enums, instants, numbers and lists of these, never free text or personal data.
 */
@NullMarked
@NamedInterface("events")
package com.dispatchflow.planning.events;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
