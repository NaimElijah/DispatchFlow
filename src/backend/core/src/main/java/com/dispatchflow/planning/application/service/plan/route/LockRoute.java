package com.dispatchflow.planning.application.service.plan.route;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.planning.application.port.out.LiveUpdates;
import com.dispatchflow.planning.domain.plan.RouteLock;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;

/**
 * Locks a route of a ready plan, or the sequence of its stops, against edits and daily solves
 * (FR-147, FR-238, FR-239). The lock holds until a dispatcher removes it or the plan is published,
 * which clears every lock (ADR-112). A lock moves no stop, so it needs no evaluation.
 *
 * <p>FR-147 has priority Could. Such a requirement normally gets no class until it is planned
 * (ADR-120), but this one is kept because the domain already holds locks (ADR-112, ADR-121). Until
 * the optimizer has a lock rule, a solve isn't sent the locks, and {@code Plan.locksBrokenBy}
 * checks its result.
 *
 * <p>{@link LockRouteChange} holds the transaction, which locks the route and writes the audit
 * record; after it commits, the dispatchers' open screens are told (ADR-129).
 *
 * <p>Like every changing call it writes its audit record, a refused attempt's in its own
 * transaction (NFR-23, ADR-110). The web layer's call wrapper records a stale version instead
 * (ADR-140).
 *
 * <p>To Be Implemented.
 */
public final class LockRoute {

    private final LiveUpdates liveUpdates;
    private final LockRouteChange change;

    /**
     * Creates the use case.
     *
     * @param liveUpdates the dispatchers' open screens
     * @param change the lock's transaction
     */
    public LockRoute(LiveUpdates liveUpdates, LockRouteChange change) {
        this.liveUpdates = liveUpdates;
        this.change = change;
    }

    /**
     * Locks the route, replacing any lock it had. Asking for the lock it already has changes
     * nothing in the plan (ADR-112).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param plan the plan
     * @param route the route
     * @param lock the kind of lock
     * @param expected the plan's version the dispatcher saw (BR-76)
     * @throws NotFound when no plan has the ID
     * @throws StaleVersion when the plan changed since {@code expected}
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code PlanNotReady}, {@code
     *     DateInPast}, or {@code RouteNotInPlan}
     */
    public void lock(Actor actor, PlanId plan, RouteId route, RouteLock lock, Version expected) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
