package com.dispatchflow.planning.domain.solution;

import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.domain.PlanningError.InvalidSolveStats;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link SolveStats}: a negative count or search time, which the job's columns refuse, is refused
 * where the optimizer's answer is mapped, as the named error {@link InvalidSolveStats} (ADR-187
 * decision 10).
 */
class SolveStatsTest {

    private static final Optional<SolveStats.Reached> NONE_REACHED =
            Optional.of(new SolveStats.Reached(SolveStats.Counted.ITERATIONS, 0));

    @Test
    void GivenANegativeCount_WhenTheBudgetIsBuilt_ThenInvalidSolveStats() {
        assertRefused(() -> new SolveStats.Reached(SolveStats.Counted.SOLUTIONS, -1), new InvalidSolveStats());
    }

    @Test
    void GivenANegativeSearchTime_WhenTheStatsAreBuilt_ThenInvalidSolveStats() {
        assertRefused(() -> new SolveStats("9.15", NONE_REACHED, Duration.ofNanos(-1)), new InvalidSolveStats());
    }

    @Test
    void GivenAZeroCountAndSearchTime_WhenTheStatsAreBuilt_ThenTheyAreKept() {
        assertThat(new SolveStats("9.15", NONE_REACHED, Duration.ZERO).searchTime())
                .isZero();
    }

    @Test
    void GivenAFailedSearchWithNoCountToReplay_WhenTheStatsAreBuilt_ThenTheyHaveNoReachedCount() {
        assertThat(new SolveStats("9.15", Optional.empty(), Duration.ofSeconds(3)).reachedCount())
                .isEmpty();
    }
}
