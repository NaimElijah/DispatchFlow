package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.planning.domain.plan.Seed;

/**
 * Where a new solve job's seed comes from. It is a port, so a test chooses the seeds (TS §2.1 rule
 * 3, ADR-044); the domain never makes one. The job stores its seed, which replaying its search
 * needs (NFR-13).
 */
public interface Seeds {

    /**
     * The next seed.
     *
     * @return a seed for a new solve job
     */
    Seed next();
}
