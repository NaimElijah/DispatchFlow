package com.dispatchflow.web;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import com.dispatchflow.web.security.Caller;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Re-runs a call that lost a race, and writes the one refused audit record of each race it answers
 * for a call that may change something ({@link Caller#canRequestChangeData}): a read's leaves none
 * (NFR-23, ADR-140 decision 6, ADR-121 decision 4, ADR-136, ADR-142, ADR-223).
 *
 * <p>Two races are run again: a {@code StaleVersion} that {@code requireCurrent} didn't throw, such
 * as a save's, on a call that sent no precondition header, and, on any call, a failed lock wait
 * that arrives as a lock exception. Each is run up to {@link #MORE_TRIES} more times, every try in
 * new transactions, and only while no read-write transaction of the try has committed ({@link
 * CommitWatch}). Every other race answers at once. The last try's exception is rethrown, and the
 * kernel's handler answers a race with the status {@link Race} gives.
 *
 * <p>Any race that comes after a read-write commit of the same try is no longer answered as a race:
 * the change is stored, and a 503 would invite the client to send it again, as a 412 or a 409 would
 * after a reload. It is rethrown wrapped in {@link RaceAfterCommit}, which the kernel's handler
 * answers 500 {@code UNEXPECTED_ERROR} and logs at ERROR, with no refused audit record (decided on
 * 25 November 2026, ADR-142).
 *
 * <p>A use case doesn't audit a race it lets through: this writes the one record, after the answer
 * is chosen and before it is thrown. A use case that answers a conflict itself records it, and that
 * race never reaches here (ADR-150 decision 3). The record names the call's caller, as {@code
 * web.security} built it for a call under {@code /api} (NFR-93); any other handler is a server
 * step's, with no user, session or client. A {@code StaleVersion}'s record names the record whose
 * version moved, as {@link AggregateRecords} maps its aggregate, or nothing for an aggregate keyed
 * by no record the audit trail names, or one the table misses, which it logs at ERROR; a failed
 * lock wait carries no record, so its record names none (ADR-162).
 */
@Component
class CallRetry {

    /** The tries after the first: four in all, then 503 (ADR-121 decision 4). */
    static final int MORE_TRIES = 3;

    private static final Logger log = LoggerFactory.getLogger(CallRetry.class);
    private static final String OPERATION = "operation";
    private static final String NEXT_TRY = "nextTry";
    private static final String AGGREGATE = "aggregate";

    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the retry.
     *
     * @param auditLog where each race's refused record is written
     * @param clock the time each record carries
     */
    CallRetry(AuditLog auditLog, Clock clock) {
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Runs a call, again while it loses a race it may retry.
     *
     * @param request the request, which says whether the call sent a precondition header, and
     *     holds its caller under {@code /api}
     * @param operation the call's operation, for the log, and for the audit record of a handler
     *     outside {@code /api}
     * @param call the handler, invoked with the arguments already read
     * @return what the call returned
     * @throws Exception the last try's exception, checked ones included; an {@link Error} passes
     *     through untouched
     * @throws RaceAfterCommit when any race follows a read-write commit of the same try
     * @throws IllegalStateException when a race is to be audited for a call with no kept caller and
     *     the MDC holds no trace ID, which means {@code TraceIdFilter} didn't run
     * @throws RuntimeException what the audit log throws when a race's record can't be written,
     *     with the race suppressed in it
     */
    @Nullable
    Object run(HttpServletRequest request, String operation, Call call) throws Exception {
        boolean preconditionSent = Race.hasPreconditionHeader(request);
        for (int tries = 1; ; tries++) {
            CommitWatch.Try attempt = new CommitWatch.Try();
            try {
                return ScopedValue.where(CommitWatch.CURRENT, attempt).call(call::call);
            } catch (Exception thrown) {
                Race race = Race.of(thrown, preconditionSent);
                if (race != Race.NONE && attempt.mayHaveCommitted()) {
                    throw new RaceAfterCommit(thrown);
                }
                if (race == Race.RETRY && tries <= MORE_TRIES) {
                    log.atInfo()
                            .addKeyValue(OPERATION, operation)
                            .addKeyValue(NEXT_TRY, tries + 1)
                            .log("Retrying a call that lost a race");
                    continue;
                }
                if (race != Race.NONE && Caller.canRequestChangeData(request)) {
                    audit(request, operation, race, thrown);
                }
                throw thrown;
            }
        }
    }

    private void audit(HttpServletRequest request, String operation, Race race, Exception answered) {
        try {
            CallContext call = Caller.of(request)
                    .map(Caller::call)
                    .orElseGet(() -> CallContext.serverStep(operation, TraceIds.ofTheRunningRequest()));
            auditLog.recordRefusal(call, clock.now(), toRecordsToAudit(answered), race.code());
        } catch (RuntimeException failed) {
            failed.addSuppressed(answered);
            throw failed;
        }
    }

    /**
     * The record a race names: a {@code StaleVersion}'s, if the table maps its aggregate. An
     * aggregate the table doesn't list is a bug, logged at ERROR, but the race keeps its answer and
     * its record, which then names nothing (NFR-93, ADR-162): an aggregate's name is no personal data.
     */
    private static List<AuditedRecord> toRecordsToAudit(Exception answered) {
        if (!(answered instanceof StaleVersion stale)) {
            return List.of();
        }
        if (!AggregateRecords.listsAggregateName(stale.kind())) {
            log.atError()
                    .addKeyValue(AGGREGATE, stale.kind())
                    .log("A race's aggregate is missing from the table of audited records, so its record names none");
        }
        return AggregateRecords.findRecordToAudit(stale.kind(), stale.id()).stream()
                .toList();
    }

    /**
     * A race lost after the try stored its change: no race any more, so {@link Race#of} reads it
     * as none and the call answers 500. Its message names no value; the race is its cause.
     */
    static final class RaceAfterCommit extends IllegalStateException {

        private static final String MESSAGE = "A call lost a race after one of its transactions committed";

        RaceAfterCommit(Exception race) {
            super(MESSAGE, race);
        }
    }

    /** A handler's invocation, which may throw any exception the handler declares. */
    @FunctionalInterface
    interface Call {

        /**
         * Invokes the handler once.
         *
         * @return what the handler returned
         * @throws Exception what the handler threw
         */
        @Nullable
        Object call() throws Exception;
    }
}
