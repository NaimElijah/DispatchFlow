package com.dispatchflow.planning.domain.solution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * {@link SolveStats}: a negative count or search time, which the job's columns refuse, is refused
 * where the optimizer's answer is mapped (ADR-187 decision 10).
 */
class SolveStatsTest {

    private static final SolveStats.Reached NONE_REACHED = new SolveStats.Reached(SolveStats.Counted.ITERATIONS, 0);

    @Test
    void GivenANegativeCount_WhenTheBudgetIsBuilt_ThenItIsRefused() {
        assertThatThrownBy(() -> new SolveStats.Reached(SolveStats.Counted.SOLUTIONS, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void GivenANegativeSearchTime_WhenTheStatsAreBuilt_ThenTheyAreRefused() {
        assertThatThrownBy(() -> new SolveStats("9.15", NONE_REACHED, Duration.ofNanos(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void GivenAZeroCountAndSearchTime_WhenTheStatsAreBuilt_ThenTheyAreKept() {
        assertThat(new SolveStats("9.15", NONE_REACHED, Duration.ZERO).searchTime())
                .isZero();
    }
}
