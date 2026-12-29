package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.PlanningError.SeedOutOfRange;
import com.dispatchflow.shared.RuleViolation;

/**
 * The seed a solve runs with, so the same input, seed and budget give the same solution (NFR-13).
 * The use case draws it from a seeded generator; the domain never makes one.
 *
 * <p>A seed is 0 to {@link #LARGEST}, the range the optimization API takes (ADR-112, which left it to
 * the contract): OR-Tools' {@code random_seed} is an {@code int32}, and numpy refuses a negative seed.
 * It stays a {@code long} because the job stores it in a {@code bigint}.
 *
 * @param value the seed, from 0 to {@link #LARGEST}
 */
public record Seed(long value) {

    /** The largest seed: {@link Integer#MAX_VALUE}, the largest {@code int32} (ADR-112). */
    public static final long LARGEST = Integer.MAX_VALUE;

    /**
     * Checks the seed is in the optimizer's range.
     *
     * @throws RuleViolation with {@link SeedOutOfRange} when it is below 0 or above {@link #LARGEST}
     */
    public Seed {
        if (value < 0 || value > LARGEST) {
            throw new RuleViolation(new SeedOutOfRange());
        }
    }

    /**
     * Creates the seed.
     *
     * @param value the seed
     * @return the seed
     * @throws RuleViolation with {@link SeedOutOfRange} when it is below 0 or above {@link #LARGEST}
     */
    public static Seed of(long value) {
        return new Seed(value);
    }
}
