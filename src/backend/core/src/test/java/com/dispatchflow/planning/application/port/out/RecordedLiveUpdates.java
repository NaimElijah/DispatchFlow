package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** {@link LiveUpdates} that sends nothing and keeps each send, in order, for a test to read. */
public final class RecordedLiveUpdates implements LiveUpdates {

    private final List<Sent> sent = new ArrayList<>();
    private @Nullable RuntimeException nextJobChangeFails;

    /**
     * Makes the next job change fail, as a broken event stream's would, and the sends after it go.
     *
     * @param failure what the next job change throws
     */
    public void failTheNextJobChange(RuntimeException failure) {
        nextJobChangeFails = failure;
    }

    /**
     * What was sent.
     *
     * @return the sends, in the order made
     */
    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    @Override
    public void sendJobChanged(JobId job, PlanId plan) {
        RuntimeException failure = nextJobChangeFails;
        if (failure != null) {
            nextJobChangeFails = null;
            throw failure;
        }
        sent.add(new JobChanged(job, plan));
    }

    @Override
    public void sendPlanChanged(PlanId plan) {
        sent.add(new PlanChanged(plan));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void sendProposalReady(ProposalId proposal, PlanId plan) {
        throw new UnsupportedOperationException("no test records a proposal's send yet");
    }

    /** One send. */
    public sealed interface Sent {}

    /**
     * A {@link LiveUpdates#sendJobChanged} send.
     *
     * @param job the job
     * @param plan the plan it solves
     */
    public record JobChanged(JobId job, PlanId plan) implements Sent {}

    /**
     * A {@link LiveUpdates#sendPlanChanged} send.
     *
     * @param plan the plan
     */
    public record PlanChanged(PlanId plan) implements Sent {}
}
