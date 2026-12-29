package com.dispatchflow.planning.adapter.out.random;

import com.dispatchflow.planning.application.port.out.Seeds;
import com.dispatchflow.planning.domain.plan.Seed;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Draws each solve job's seed from the thread's own random generator, uniformly over the seeds the
 * optimizer takes: 0 to {@link Seed#LARGEST}.
 *
 * <p>A seed needs no secrecy: it only fixes the solver's search, and the job stores the seed it ran
 * with, so the same input, seed and budget give the same solution when a solve is run again
 * (NFR-13). Reproducing a solve takes its stored seed, never this generator's state, so the seed
 * need not be predictable, and {@code SecureRandom} would add nothing.
 */
@Component
final class RandomSeeds implements Seeds {

    @Override
    public Seed next() {
        // nextLong's bound is exclusive, so the largest seed is drawn too.
        return Seed.of(ThreadLocalRandom.current().nextLong(Seed.LARGEST + 1));
    }
}
