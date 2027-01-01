package com.dispatchflow.planning.application.service.solvejob;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a solve job's progress, which the dispatcher's screen reads at a set interval until the
 * job ends (FR-16, FR-65, FR-142, FR-222, ADR-202). Only an Admin and a Dispatcher may read it: a
 * job belongs to a plan that a driver never sees before it is published (BR-41), so any other
 * account gets the answer a job that doesn't exist gets. This class checks that itself, so the rule
 * holds before the handler's role check is built (#171, ADR-068).
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SolveQueries {

    private static final String KIND = SolveJob.class.getSimpleName();

    private final PlanningViews views;
    private final Clock clock;

    /**
     * Creates the queries.
     *
     * @param views Planning's read side
     * @param clock the server's time, which the answer carries
     */
    public SolveQueries(PlanningViews views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    /**
     * Where a job is now.
     *
     * @param actor the dispatcher
     * @param job the job
     * @return its plan, lane, solver, limit, the time of its request, its phase with the phase's
     *     times, and the server's time
     * @throws NotFound when no job has the ID, or the account is neither an Admin's nor a
     *     Dispatcher's
     */
    public SolveProgressView getProgress(Actor actor, JobId job) {
        if (!actor.isAdminOrDispatcher()) {
            throw new NotFound(KIND, job.value());
        }
        return views.findProgress(job, clock).orElseThrow(() -> new NotFound(KIND, job.value()));
    }
}
