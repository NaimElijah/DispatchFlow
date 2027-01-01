package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.domain.PlanningError.InvalidSolveStats;
import com.dispatchflow.shared.RuleViolation;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * How the optimizer's search ran, from its answer's stats, so the solve is recorded with its solver
 * version and timings and can be replayed under the budget it reached (NFR-11, NFR-13, ADR-044). The
 * solver's name, the limit and the seed are the job's own, so they are not repeated here.
 *
 * <p>A search that returned nothing has no count to replay it by, so a failed answer's stats come
 * without one; a solved or rejected answer's always carry it (ADR-198). The constructors check that
 * the count and the search time are not negative, as the job's columns do, so the optimizer's
 * adapter refuses a bad answer where it maps it rather than the save failing later; the job stores
 * the stats in its own columns and says which phase keeps them (ADR-126, ADR-187).
 *
 * @param solverVersion the solver's version, as the optimizer reports it
 * @param reachedCount the budget that replays the search, the iterations or the solutions it
 *     reached; empty for a search that returned nothing
 * @param searchTime how long the search ran, by the optimizer's stopwatch
 */
public record SolveStats(String solverVersion, Optional<Reached> reachedCount, Duration searchTime) {

    /**
     * Checks every part is present, the count possibly empty, and the search time not negative.
     *
     * @throws RuleViolation with {@link InvalidSolveStats} when the search time is negative
     */
    public SolveStats {
        Objects.requireNonNull(solverVersion, "solverVersion");
        Objects.requireNonNull(reachedCount, "reachedCount");
        Objects.requireNonNull(searchTime, "searchTime");
        if (searchTime.isNegative()) {
            throw new RuleViolation(new InvalidSolveStats());
        }
    }

    /** What a replay budget counts, as the solver counts it (ADR-044). */
    public enum Counted {
        /** The search's iterations. */
        ITERATIONS,
        /** The solutions the search found. */
        SOLUTIONS
    }

    /**
     * The budget a search reached, which replays it (NFR-13, NFR-115).
     *
     * @param counted what the count counts
     * @param count how many it reached
     */
    public record Reached(Counted counted, long count) {

        /**
         * Checks what is counted is present, and the count not negative.
         *
         * @throws RuleViolation with {@link InvalidSolveStats} when the count is negative
         */
        public Reached {
            Objects.requireNonNull(counted, "counted");
            if (count < 0) {
                throw new RuleViolation(new InvalidSolveStats());
            }
        }
    }
}
