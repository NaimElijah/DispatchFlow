package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.solution.StopPlan;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.util.Objects;
import java.util.Optional;

/**
 * One manual edit of a plan. A ready plan records it in its journal, so it can be undone and redone
 * one at a time (FR-145); a draft's pin or unpin isn't recorded. The journal covers moves,
 * removals, placements, pins and locks, and a new edit clears redo. Applying a solve, publishing,
 * abandoning, and taking an order off with {@link Plan#removeStopOf} or {@link
 * Plan#removePutBackOrder} each clear the whole journal (ADR-101). An entry holds only what its own
 * undo and redo need, so edits must be undone newest first and redone in reverse order.
 */
public sealed interface Edit {

    /**
     * A stop moved within its route or to another (FR-22). Positions count from 0: {@code
     * fromPosition} in {@code fromRoute} before the move, {@code toPosition} in {@code toRoute}
     * after it.
     *
     * @param stop the stop, which keeps its ID
     * @param fromRoute the route it left
     * @param fromPosition its position there
     * @param toRoute the route it joined
     * @param toPosition its position there
     */
    record MovedStop(StopId stop, RouteId fromRoute, int fromPosition, RouteId toRoute, int toPosition)
            implements Edit {

        /** Checks the IDs are present. */
        public MovedStop {
            Objects.requireNonNull(stop, "stop");
            Objects.requireNonNull(fromRoute, "fromRoute");
            Objects.requireNonNull(toRoute, "toRoute");
        }
    }

    /**
     * A dispatcher took a stop off its route into the drops (FR-146).
     *
     * @param stop the stop, whose ID undo restores
     * @param order its order
     * @param attempt its attempt
     * @param route the route it left
     * @param position its position there
     * @param stopPlan its planned times, if it had them
     */
    record TookOff(
            StopId stop, OrderId order, Attempt attempt, RouteId route, int position, Optional<StopPlan> stopPlan)
            implements Edit {

        /** Checks every part is present, possibly empty. */
        public TookOff {
            Objects.requireNonNull(stop, "stop");
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(attempt, "attempt");
            Objects.requireNonNull(route, "route");
            Objects.requireNonNull(stopPlan, "stopPlan");
        }
    }

    /**
     * A dispatcher put a dropped order on a route (FR-235).
     *
     * @param order the order
     * @param attempt its attempt
     * @param stop the new stop's ID
     * @param route the route it joined
     * @param position its position there
     * @param dropReason the reason it was dropped for, which undo restores
     */
    record Placed(OrderId order, Attempt attempt, StopId stop, RouteId route, int position, DropReason dropReason)
            implements Edit {

        /** Checks every part is present. */
        public Placed {
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(attempt, "attempt");
            Objects.requireNonNull(stop, "stop");
            Objects.requireNonNull(route, "route");
            Objects.requireNonNull(dropReason, "dropReason");
        }
    }

    /**
     * An order was pinned (FR-91).
     *
     * @param order the order
     * @param before its pin before, if it had one
     * @param after its pin now
     */
    record Pinned(OrderId order, Optional<PinTarget> before, PinTarget after) implements Edit {

        /** Checks every part is present, possibly empty. */
        public Pinned {
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(before, "before");
            Objects.requireNonNull(after, "after");
        }
    }

    /**
     * An order's pin was removed.
     *
     * @param order the order
     * @param before the pin it had
     */
    record Unpinned(OrderId order, PinTarget before) implements Edit {

        /** Checks both parts are present. */
        public Unpinned {
            Objects.requireNonNull(order, "order");
            Objects.requireNonNull(before, "before");
        }
    }

    /**
     * A route was locked (FR-147).
     *
     * @param route the route
     * @param before its lock before, if it had one
     * @param after its lock now
     */
    record Locked(RouteId route, Optional<RouteLock> before, RouteLock after) implements Edit {

        /** Checks every part is present, possibly empty. */
        public Locked {
            Objects.requireNonNull(route, "route");
            Objects.requireNonNull(before, "before");
            Objects.requireNonNull(after, "after");
        }
    }

    /**
     * A route's lock was removed.
     *
     * @param route the route
     * @param before the lock it had
     */
    record Unlocked(RouteId route, RouteLock before) implements Edit {

        /** Checks both parts are present. */
        public Unlocked {
            Objects.requireNonNull(route, "route");
            Objects.requireNonNull(before, "before");
        }
    }
}
