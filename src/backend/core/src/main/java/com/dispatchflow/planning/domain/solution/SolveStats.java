package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.domain.PlanningError.InvalidSolveStats;
import com.dispatchflow.shared.RuleViolation;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Duration;
import java.util.Objects;

/**
 * How the optimizer's search ran, from its answer's stats, so the solve is recorded with its solver
 * version and timings and can be replayed under the budget it reached (NFR-11, NFR-13, ADR-044). The
 * solver's name, the limit and the seed are the job's own, so they are not repeated here.
 *
 * <p>A solve job stores it in four columns of its own, through these canonical constructors, which
 * check that every part is present and that the count and the search time are not negative, as the
 * columns' CHECKs do, so the optimizer's adapter refuses a bad answer where it maps it rather than
 * the save failing later; the job says which phase keeps it (ADR-126, ADR-187).
 *
 * @param solverVersion the solver's version, as the optimizer reports it
 * @param reached the budget that replays the search: the iterations or the solutions it reached
 * @param searchTime how long the search ran, by the optimizer's stopwatch
 */
@Embeddable
public record SolveStats(String solverVersion, Reached reached, Duration searchTime) {

    /**
     * Checks every part is present, and the search time not negative.
     *
     * @throws RuleViolation with {@link InvalidSolveStats} when the search time is negative
     */
    public SolveStats {
        Objects.requireNonNull(solverVersion, "solverVersion");
        Objects.requireNonNull(reached, "reached");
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
    @Embeddable
    public record Reached(@Enumerated(EnumType.STRING) Counted counted, long count) {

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
