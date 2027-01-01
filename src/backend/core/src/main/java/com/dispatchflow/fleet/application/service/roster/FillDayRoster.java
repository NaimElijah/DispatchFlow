package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.LocalDate;
import java.util.List;

/**
 * Fills a date's roster from each driver's defaults and weekly shifts, setting only the values
 * nobody set (FR-54, FR-79, FR-189, ADR-103). A date with no roster yet is opened, and stored only
 * when the fill gave someone a value. A driver whose default can't be used is skipped and reported
 * with the reason, and every other driver is still filled. A retired or anonymized driver, one
 * whose day off keeps them off the roster, and one whose vehicle on the date is already set or set
 * to none are neither filled nor reported. Filling again changes nothing unless something else has
 * changed in the meantime.
 *
 * <p>It takes no version the caller read, unlike a dispatcher's other changes to the roster
 * (BR-76): a fill sets only values nobody set, so it overwrites no one's change. The save's own
 * version check still catches a change made between the fill's read and its save, and the web
 * adapter retries the call (ADR-121 decision 4).
 *
 * <p>{@link FillDayRosterChange} holds the transaction, which stores the roster and writes the audit
 * record of its success (ADR-129). A refused fill rolls back, and the use case then records the
 * refusal in a transaction of its own, through {@link Refusals} (NFR-23, ADR-110, ADR-149,
 * ADR-150). A rule's refusal names no record, because it comes before the fill knows whom it would
 * fill. A fill that loses every retry leaves the call wrapper's record, which names the roster
 * (ADR-220).
 */
public final class FillDayRoster {

    private final FillDayRosterChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the fill's transaction
     * @param auditLog the audit trail, which a refused fill is recorded in
     * @param clock the time a refused fill is recorded at
     */
    public FillDayRoster(FillDayRosterChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Fills the roster.
     *
     * @param actor the signed-in user acting
     * @param date the date to fill
     * @return the drivers filled and skipped, and the roster's version after the fill, which is
     *     empty when the date still has no stored roster
     * @throws RuleViolation with the kernel's {@code DateOutOfRange} for a date the calendar can't
     *     hold, or Fleet's {@code DateInPast} for a past date (BR-142), once its refused record is
     *     stored
     * @throws NotFound when the account of an active driver record no longer exists, once its refused
     *     record is stored
     * @throws StaleVersion when the roster changed between its read and its save (BR-76); the web
     *     adapter retries the call at once, up to three times, then answers 503 with {@code
     *     Retry-After} (ADR-121)
     */
    public FilledRoster fill(Actor actor, LocalDate date) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(),
                () -> change.apply(actor, DeliveryDate.of(date)));
    }
}
