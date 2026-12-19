package com.dispatchflow.planning.adapter.in.listen;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Runs a listener's use case as a server step, again at once while it loses a race for its aggregate
 * (DL §11, ADR-057, ADR-121 decision 4). It sits outside the use case's transaction, so each try
 * gets a fresh one: the conflict leaves the one it lost rollback-only (ADR-126, ADR-129 decision 7).
 *
 * <p>Once the tries are spent, the last conflict leaves the listener, so the event's publication
 * fails and the registry delivers it again (ADR-064, ADR-166). Any other failure leaves at once, for
 * a second try would meet it too. Neither writes an audit record: a server step's lost race is
 * nobody's refused call (ADR-150 decision 3).
 */
final class ListenerRetry {

    /** The tries after the first: four in all, as a web call gets. */
    static final int MORE_TRIES = 3;

    /** The log line's field for the server step that tries again. */
    static final String STEP = "step";

    /** The log line's field for which try comes next. */
    static final String NEXT_TRY = "nextTry";

    private static final Logger log = LoggerFactory.getLogger(ListenerRetry.class);

    private ListenerRetry() {}

    /**
     * Runs the use case until it doesn't lose a race, at most four times.
     *
     * @param step the server step's name, which the audit record keeps as its operation (ADR-110)
     * @param useCase the use case, given the server step's context
     * @throws StaleVersion when the last try lost its race too
     */
    static void run(String step, Consumer<CallContext> useCase) {
        CallContext call = CallContext.serverStep(step, traceId());
        for (int tries = 1; ; tries++) {
            try {
                useCase.accept(call);
                return;
            } catch (StaleVersion lost) {
                if (tries > MORE_TRIES) {
                    throw lost;
                }
                log.atInfo()
                        .addKeyValue(STEP, step)
                        .addKeyValue(NEXT_TRY, tries + 1)
                        .log("Retrying a listener that lost a race");
            }
        }
    }

    /**
     * The trace ID of the step that raised the event, or a fresh one when the registry delivers the
     * event again: its every-minute job and a restart run outside any trace. A fresh one stays in the
     * MDC after this returns, so the line that logs the listener's failure carries it too; {@code
     * MdcTaskDecorator} puts the pooled thread's own MDC back (ADR-140 decision 8).
     */
    private static String traceId() {
        String carried = MDC.get(Problems.TRACE_ID);
        if (carried != null) {
            return carried;
        }
        String fresh = TraceIds.fresh();
        MDC.put(Problems.TRACE_ID, fresh);
        return fresh;
    }
}
