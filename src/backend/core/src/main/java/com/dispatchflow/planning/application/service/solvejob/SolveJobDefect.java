package com.dispatchflow.planning.application.service.solvejob;

import com.dispatchflow.shared.JobId;
import java.util.Objects;
import java.util.UUID;

/**
 * A claimed solve job stopped on something {@link RunSolveJob}'s step doesn't name: a defect, not an
 * outcome (ADR-187 decision 5). A request the optimizer refused is a defect too. The step has
 * already tried to fail the job, as <em>interrupted</em>, or as <em>request refused</em> for such a
 * request, so its plan leaves <em>solving</em>; a failure of that attempt is a suppressed exception
 * of this one.
 *
 * <p>The worker logs it with the job's ID, at ERROR, or at WARN when the core's shutdown cut the
 * step short. Its cause's message may quote what the request held, so a log line carries it
 * value-free (NFR-19); its own message names only the job.
 */
public final class SolveJobDefect extends RuntimeException {

    // The UUID, not the JobId, so the exception stays serializable as a Throwable is.
    private final UUID job;

    /**
     * Creates the defect.
     *
     * @param job the job it stopped
     * @param cause what stopped it
     */
    public SolveJobDefect(JobId job, Throwable cause) {
        super("solve job " + job.value() + " stopped on a defect", Objects.requireNonNull(cause, "cause"));
        this.job = job.value();
    }

    /**
     * The job it stopped.
     *
     * @return the job's ID
     */
    public JobId job() {
        return JobId.of(job);
    }
}
