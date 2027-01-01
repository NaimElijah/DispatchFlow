package com.dispatchflow.planning.adapter.in.listen;

import com.dispatchflow.planning.application.service.plan.reaction.RecordSolveFailure;
import com.dispatchflow.planning.events.SolveFailed;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hears a solve job's failure once its transaction has committed, and has {@link
 * RecordSolveFailure} return a daily job's plan to ready if it was solved before, and otherwise to
 * draft (BR-57, BR-59, FR-65, DL §7.2). A failed re-optimization changes no plan (BR-26), and
 * neither does a failure the plan no longer waits for (ADR-053). The listener opens no transaction
 * of its own, so each of {@link ListenerRetry}'s tries gets a fresh one (ADR-129 decision 7).
 */
@Component
class RecordSolveFailureListener {

    /**
     * The listener's name in the event registry, stored with each publication. Changing it needs a
     * migration of the incomplete ones, or they are never delivered (ADR-166).
     */
    static final String ID = "planning.record-solve-failure";

    /** The server step's name in the audit trail (ADR-110). */
    static final String STEP = "recordSolveFailure";

    private final RecordSolveFailure recordSolveFailure;

    RecordSolveFailureListener(RecordSolveFailure recordSolveFailure) {
        this.recordSolveFailure = recordSolveFailure;
    }

    /**
     * Records the job's failure on its plan.
     *
     * @param event the job's failure
     */
    @Async
    @TransactionalEventListener(id = ID)
    public void on(SolveFailed event) {
        ListenerRetry.run(STEP, event, call -> recordSolveFailure.on(event, call));
    }
}
