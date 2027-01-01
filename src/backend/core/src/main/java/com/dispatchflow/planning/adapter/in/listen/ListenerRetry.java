package com.dispatchflow.planning.adapter.in.listen;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.DomainEvent;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.application.StaleVersion;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.PessimisticLockingFailureException;

/**
 * Runs a listener's use case as a server step, again at once while it loses a race: a save's
 * conflict, or a lock it waited for and didn't get (DL §11, ADR-057, ADR-121 decision 4, ADR-136
 * decision 5). It sits outside the use case's transaction, so each try gets a fresh one: the race
 * leaves the one it lost rollback-only (ADR-126, ADR-129 decision 7).
 *
 * <p>Once the tries are spent, the last race leaves the listener, so the event's publication fails
 * and the registry delivers it again (ADR-064, ADR-166). Any other failure leaves at once, for a
 * second try at once would most likely meet it too. Neither writes an audit record: a server step's
 * failure is nobody's refused call (ADR-150 decision 3).
 *
 * <p>The trace ID and the event's ID stay in the MDC after it returns, so the line Spring logs for a
 * listener that failed carries both: its own text names neither the event nor its aggregate, and only
 * some exceptions' messages do. So it runs only where {@code MdcTaskDecorator} puts the pooled
 * thread's own MDC back, as it does for every {@code @Async} listener (ADR-140 decision 8).
 */
final class ListenerRetry {

    /** The tries after the first: four in all, as a web call gets. */
    static final int MORE_TRIES = 3;

    /** The log field for the event being handled, whose text form holds its aggregate's ID. */
    static final String EVENT_ID_FIELD = "eventId";

    /** The log field for the server step that tries again. */
    static final String STEP_FIELD = "step";

    /** The log field for which try comes next. */
    static final String NEXT_TRY_FIELD = "nextTry";

    private static final Logger log = LoggerFactory.getLogger(ListenerRetry.class);

    private ListenerRetry() {}

    /**
     * Runs the use case until it doesn't lose a race, at most four times.
     *
     * @param step the server step's name, which the audit record keeps as its operation (ADR-110)
     * @param event the event the listener heard
     * @param useCase the use case, given the server step's context
     * @throws StaleVersion when the last try lost a save's race too
     * @throws PessimisticLockingFailureException when the last try didn't get a lock either, as a
     *     Spring Data query reports it
     * @throws PessimisticLockException the same, as the entity manager reports it
     * @throws LockTimeoutException the same, when only the statement was rolled back
     */
    static void run(String step, DomainEvent event, Consumer<CallContext> useCase) {
        MDC.put(EVENT_ID_FIELD, event.eventId().toText());
        CallContext call = CallContext.serverStep(step, keepOrStartTrace());
        for (int tries = 1; ; tries++) {
            try {
                useCase.accept(call);
                return;
            } catch (StaleVersion
                    | PessimisticLockingFailureException
                    | PessimisticLockException
                    | LockTimeoutException lost) {
                if (tries > MORE_TRIES) {
                    throw lost;
                }
                log.atInfo()
                        .addKeyValue(STEP_FIELD, step)
                        .addKeyValue(NEXT_TRY_FIELD, tries + 1)
                        .log("Retrying a listener that lost a race");
            }
        }
    }

    /**
     * The trace ID of the step that raised the event, or a fresh one put in the MDC when the registry
     * delivers the event again: its every-minute job and a restart run outside any trace.
     */
    private static String keepOrStartTrace() {
        String carried = MDC.get(Problems.TRACE_ID);
        if (carried != null) {
            return carried;
        }
        String fresh = TraceIds.generate();
        MDC.put(Problems.TRACE_ID, fresh);
        return fresh;
    }
}
