package com.dispatchflow.planning.adapter.in.listen;

import com.dispatchflow.planning.application.service.plan.reaction.ApplySolveResult;
import com.dispatchflow.planning.events.SolveSucceeded;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hears a solve job's success once its transaction has committed, and has {@link ApplySolveResult}
 * give a daily job's result to its plan (BR-15, FR-18, DL §7.2). A re-optimization's success
 * changes no plan (FR-255), and neither does a success the plan no longer waits for (ADR-101). The
 * listener opens no transaction of its own, so each of {@link ListenerRetry}'s tries gets a fresh
 * one (ADR-129 decision 7).
 */
@Component
class ApplySolveResultListener {

    /**
     * The listener's name in the event registry, stored with each publication. Changing it needs a
     * migration of the incomplete ones, or they are never delivered (ADR-166).
     */
    static final String ID = "planning.apply-solve-result";

    /** The server step's name in the audit trail (ADR-110). */
    static final String STEP = "applySolveResult";

    private final ApplySolveResult applySolveResult;

    ApplySolveResultListener(ApplySolveResult applySolveResult) {
        this.applySolveResult = applySolveResult;
    }

    /**
     * Applies the job's result to its plan.
     *
     * @param event the job's success
     */
    @Async
    @TransactionalEventListener(id = ID)
    public void on(SolveSucceeded event) {
        ListenerRetry.run(STEP, event, call -> applySolveResult.on(event, call));
    }
}
