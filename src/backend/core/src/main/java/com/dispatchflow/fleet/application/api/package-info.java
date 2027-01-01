/**
 * Fleet's published API (DL §2.2, §2.3 rule 4): {@link
 * com.dispatchflow.fleet.application.api.FleetFacts}, the register, the roster and the hand-over
 * check as Planning and Live Operations read them, and {@link
 * com.dispatchflow.fleet.application.api.MoveVehicleWithRoute}, which Planning calls after a
 * hand-over, once hand-overs are built.
 *
 * <p>Its types use only kernel types, JDK types, their own records, enums and sealed interfaces,
 * and Audit's {@code CallContext}, never a domain type (DL §2.3 rule 1). The caller translates each
 * answer into its own values.
 */
@NullMarked
@NamedInterface("api")
package com.dispatchflow.fleet.application.api;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
