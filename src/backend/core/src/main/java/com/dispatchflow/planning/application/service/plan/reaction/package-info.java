/**
 * The reactions of Planning's {@code Plan} aggregate (DL §4.4, §6.2, §8): the changes another
 * aggregate's or another module's event makes to a plan, which no dispatcher asks for. A solve job's
 * success or failure ends the plan's solve.
 *
 * <p>Once the order and Live Operations reactions are built, cancelling or rescheduling an order
 * takes its stop or drop off the plan of the date it was on, and putting one back onto another date
 * takes its drop off. Live Operations' listener then asks, through Planning's {@code api}, to
 * reconcile a late outcome or to remove a superseded put-back's stop or drop.
 *
 * <p>Each takes the listener's server step, is idempotent by nature, and is two classes, the use
 * case and its {@code Change}, because it tells the dispatchers' open screens after its transaction
 * (ADR-129). A plan's reactions sit beneath the plan's use cases (ADR-125).
 */
@NullMarked
package com.dispatchflow.planning.application.service.plan.reaction;

import org.jspecify.annotations.NullMarked;
