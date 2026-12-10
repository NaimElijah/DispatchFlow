package com.dispatchflow.planning.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * Under the {@code test} profile the solve lanes have no worker, so none claims the jobs a test
 * queued in the shared database, while the step a test calls itself is wired (ADR-187 decision 2).
 * The bean is checked, not the threads: a virtual thread is in no thread list.
 */
@IntegrationTest
class SolveLaneWorkersIT {

    @Autowired
    private ApplicationContext context;

    @Test
    void GivenTheTestProfile_WhenTheContextStarts_ThenNoLaneWorkerRuns() {
        assertThat(context.getBeansOfType(SolveLaneWorkers.class)).isEmpty();
        assertThat(context.getBeansOfType(RunSolveJob.class)).hasSize(1);
    }
}
