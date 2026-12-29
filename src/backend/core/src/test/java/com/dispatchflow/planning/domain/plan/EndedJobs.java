package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.plan.Plan.Status;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.JobId;
import java.time.Instant;

/**
 * Daily solve jobs that have just ended, through the job's own commands, for tests of what their end
 * does to a plan. Each is never saved, so a repository's {@code add} stores it and publishes its end.
 */
public final class EndedJobs {

    private EndedJobs() {}

    /**
     * The job a solving plan waits for.
     *
     * @param solving the plan, which must be solving
     * @return the job's ID
     */
    public static JobId jobOf(Plan solving) {
        return ((Status.Solving) solving.status()).pending().job();
    }

    /**
     * The job a solving plan waits for, ended with a solution.
     *
     * @param solving the plan, which must be solving
     * @param solution the solution
     * @param at when each of the job's phases began and it ended
     * @return the job
     */
    public static SolveJob succeededFor(Plan solving, ValidatedSolution solution, Instant at) {
        SolveJob job = QueuedJobs.queue(jobOf(solving), solving.id(), Lane.DAILY, at);
        job.claim(at);
        job.searchStarted(at);
        job.succeed(solution, PlanningFixtures.anObjective(), PlanningFixtures.someStats(), at);
        return job;
    }

    /**
     * The job a solving plan waits for, ended once its search had started.
     *
     * @param solving the plan, which must be solving
     * @param failure why it failed
     * @param at when each of the job's phases began and it ended
     * @return the job
     */
    public static SolveJob failedFor(Plan solving, SolveFailure failure, Instant at) {
        SolveJob job = QueuedJobs.queue(jobOf(solving), solving.id(), Lane.DAILY, at);
        job.claim(at);
        job.searchStarted(at);
        job.fail(failure, at);
        return job;
    }
}
