package com.dispatchflow.planning.adapter.out.random;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.domain.plan.Seed;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The seeds a solve job is given. Each draw is random, but whether it lies in the range is not: a
 * correct generator never leaves it, and one that draws from the whole {@code long} leaves it on
 * all but about one draw in eight billion, so the test can't pass by luck.
 */
class RandomSeedsTest {

    private static final int DRAWS = 10_000;

    @Test
    void GivenManyDraws_WhenSeedsAreDrawn_ThenEachIsFromZeroToTheLargestInt() {
        RandomSeeds seeds = new RandomSeeds();

        assertThat(IntStream.range(0, DRAWS).mapToObj(draw -> seeds.next().value()))
                .allSatisfy(value -> assertThat(value).isBetween(0L, Seed.LARGEST));
    }
}
