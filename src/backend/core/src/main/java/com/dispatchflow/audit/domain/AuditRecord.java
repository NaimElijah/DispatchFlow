package com.dispatchflow.audit.domain;

import com.dispatchflow.audit.domain.AuditError.TooManyNamedRecords;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SessionId;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The record of one attempt, whether it succeeded or was refused: every API call that changes
 * something, and every sign-in, refresh and sign-out, leaves one (NFR-23), and a server step writes
 * them too (ADR-110). It holds exactly NFR-93's fields, each an ID, a code, an enum, a number or an
 * instant, so it never carries personal data or a secret (NFR-94).
 *
 * <p>It is a record, not an aggregate (DL §3.2): immutable, with no version and no event, and
 * appended through the {@code AuditLog} port: a success in the transaction of the change it
 * describes, a refusal once that transaction has rolled back, so the rollback doesn't lose it (DL
 * §4.8, ADR-110, ADR-149).
 *
 * @param at when the attempt was made
 * @param user the acting user's account, when known
 * @param session the acting session, when known; recorded whether or not the user is
 * @param app the app and its version as the client declared them; empty for a step no client made,
 *     and for a call whose headers can't be read (ADR-110)
 * @param operation the operation attempted
 * @param records the records the operation names, in the order given; possibly none, and at most
 *     {@link #MAX_RECORDS}
 * @param outcome whether it succeeded, or the code it was refused with
 * @param traceId the trace ID of the request or the server step
 */
public record AuditRecord(
        Instant at,
        Optional<AccountId> user,
        Optional<SessionId> session,
        Optional<DeclaredApp> app,
        OperationName operation,
        List<NamedRecord> records,
        AuditOutcome outcome,
        TraceId traceId) {

    /**
     * How long an audit record is kept, counted back on Israel's calendar from the time the
     * retention run asks: a year (NFR-258, ADR-075, ADR-110 point 2, ADR-149). The database
     * function that deletes audit records computes its own cutoff, {@code audit.retention_cutoff},
     * which must match {@link #retentionCutoff}.
     */
    public static final Period RETENTION = Period.ofYears(1);

    /**
     * The most records one audit record names. An operation on a whole plan names at most its plan,
     * its 15 routes and vehicles, and its 200 stops and their orders (NFR-04, NFR-05), 431 in all, so
     * the cap leaves room and still bounds what one call can write (ADR-114).
     */
    public static final int MAX_RECORDS = 500;

    /**
     * Checks every component is present, and copies the named records.
     *
     * @throws RuleViolation with {@link TooManyNamedRecords} when more than {@link #MAX_RECORDS}
     *     records are named
     */
    public AuditRecord {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(app, "app");
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(traceId, "traceId");
        if (records.size() > MAX_RECORDS) {
            throw new RuleViolation(new TooManyNamedRecords());
        }
        records = List.copyOf(records);
    }

    /**
     * Whether the record is older than its retention, so the nightly retention run may delete it
     * (NFR-258): whether it was made before {@link #retentionCutoff} of {@code now}. A record exactly
     * a year old is still kept, because only records older than a year are deleted (ADR-075).
     *
     * @param now when the retention run asks
     * @return true when {@link #at()} is before the retention cutoff of {@code now}
     */
    public boolean isPastRetention(Instant now) {
        return at.isBefore(retentionCutoff(now));
    }

    /**
     * The instant before which a record is past its retention at {@code now}: the same local time
     * in {@code Asia/Jerusalem}, {@link #RETENTION} earlier (ADR-149 decision 5). One cutoff serves
     * every record, so an older record is never kept longer than a newer one, and the database's
     * {@code audit.retention_cutoff} computes the same instant.
     *
     * <p>A year before 29 February is 28 February. A local time the clocks repeated a year earlier,
     * or skipped, could stand for two instants: the cutoff is the earlier one, the local time read
     * with the summer offset. So near a clock change a record is kept up to an hour longer, and never
     * deleted before its year is up. {@code java.time} would otherwise keep the offset of {@code now}
     * in a repeated hour and move a skipped time forward, and PostgreSQL reads both as standard time:
     * each picks the later instant at least once. So the cutoff steps back by up to an hour when
     * {@code now} reaches a year after a skipped hour: a record past its retention a moment before
     * is kept a little longer, and none is deleted early.
     *
     * @param now when the retention run asks
     * @return the cutoff instant
     * @throws NullPointerException when {@code now} is null
     */
    public static Instant retentionCutoff(Instant now) {
        Objects.requireNonNull(now, "now");
        LocalDateTime local = LocalDateTime.ofInstant(now, IsraelDateTime.ZONE).minus(RETENTION);
        ZoneOffsetTransition change = IsraelDateTime.ZONE.getRules().getTransition(local);
        if (change == null) {
            return local.atZone(IsraelDateTime.ZONE).toInstant();
        }
        // The larger offset puts the same local time at the earlier instant.
        int larger = Math.max(
                change.getOffsetBefore().getTotalSeconds(),
                change.getOffsetAfter().getTotalSeconds());
        return local.toInstant(ZoneOffset.ofTotalSeconds(larger));
    }
}
