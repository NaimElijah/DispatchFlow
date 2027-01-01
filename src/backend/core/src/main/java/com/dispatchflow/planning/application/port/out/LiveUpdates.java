package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;

/**
 * Tells the dispatchers' open screens that something changed, over the event stream, so they see it
 * without reloading (FR-16, FR-65, FR-222, TS §6.4). Each call says only what changed; the screen
 * then reads it through Planning's queries. A use case calls it after its transaction commits, so a
 * screen never reads a change that rolled back.
 *
 * <p>An adapter never throws: by the time it sends, the change is stored, so a failure of its own,
 * such as a stream that closed, is caught and logged in the adapter (ADR-140 decision 6). Thrown,
 * it would answer 500 for a change that took, and the client's retry would be refused.
 *
 * <p>Nothing is sent yet: the event stream is not built (#193).
 */
public interface LiveUpdates {

    /**
     * Tells the screens that a solve job was queued, claimed, started its search, succeeded or
     * failed (FR-16, FR-142, FR-222).
     *
     * @param job the job
     * @param plan the plan it solves
     */
    void sendJobChanged(JobId job, PlanId plan);

    /**
     * Tells the screens that a plan changed: its state, routes, locks, journal or revision.
     *
     * @param plan the plan
     */
    void sendPlanChanged(PlanId plan);

    /**
     * Tells the screens that a re-optimization finished, and its proposal waits for a dispatcher
     * (FR-36, FR-255).
     *
     * <p>To Be Implemented.
     *
     * @param proposal the proposal
     * @param plan the plan it would change
     */
    void sendProposalReady(ProposalId proposal, PlanId plan);
}
