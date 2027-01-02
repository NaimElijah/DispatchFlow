package com.dispatchflow.web;

import com.dispatchflow.audit.application.api.AuditedKind;
import com.dispatchflow.audit.application.api.AuditedRecord;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Maps an aggregate's name and key, as a {@code StaleVersion} carries them, to the record the audit
 * trail names for it. The one refused record {@link CallRetry} writes for a race then names the
 * record the race was over (NFR-93, ADR-140 decision 6, ADR-162). It lives in {@code web}, the one
 * package that may know every module (ADR-140), beside the wrapper
 * that writes that record, and keeps Audit's API free of the other modules' names. The name is the
 * aggregate root's entity name, which {@code VersionedSave} reads from the JPA metamodel and each
 * hand-written check spells as the class's simple name.
 *
 * <p>The table is closed: every aggregate root is either mapped to the kind its key names, or
 * listed as naming nothing, and never both. The class checks as it loads that none is in both, and
 * {@code AggregateRecordsTest} that none is missing. A root keyed by
 * another record's ID names that record, since its key is that ID: a {@code Baseline} its plan, a
 * {@code Delivery} and the {@code StopMessages} their stop, a {@code RouteRun} its route, a {@code
 * Driver} its account. Only the singletons are keyed by no record the audit trail names. That test
 * fails when a root is in neither list, so a new aggregate can't drop its record without a
 * decision; a name in neither list at run time, such as a hand-written check's misspelling, is
 * {@link #listsAggregateName unlisted}.
 */
final class AggregateRecords {

    private static final Map<String, AuditedKind> NAMED = Map.ofEntries(
            Map.entry("UserAccount", AuditedKind.ACCOUNT),
            Map.entry("Driver", AuditedKind.ACCOUNT),
            Map.entry("Session", AuditedKind.SESSION),
            Map.entry("Customer", AuditedKind.CUSTOMER),
            Map.entry("Order", AuditedKind.ORDER),
            Map.entry("ImportBatch", AuditedKind.IMPORT_BATCH),
            Map.entry("Plan", AuditedKind.PLAN),
            Map.entry("Baseline", AuditedKind.PLAN),
            Map.entry("SolveJob", AuditedKind.JOB),
            Map.entry("ReoptimizationProposal", AuditedKind.PROPOSAL),
            Map.entry("RouteRun", AuditedKind.ROUTE),
            Map.entry("Delivery", AuditedKind.STOP),
            Map.entry("StopMessages", AuditedKind.STOP),
            Map.entry("Alert", AuditedKind.ALERT),
            Map.entry("RatingRequest", AuditedKind.RATING_REQUEST),
            Map.entry("DayRoster", AuditedKind.DAY_ROSTER));

    private static final Set<String> NAMING_NOTHING =
            Set.of("CompanyProfile", "PlanningSettings", "MessagingSettings", "FleetRegister");

    static {
        List<String> inBoth =
                NAMING_NOTHING.stream().filter(NAMED::containsKey).sorted().toList();
        if (!inBoth.isEmpty()) {
            throw new IllegalStateException("An aggregate is both mapped and listed as naming nothing: " + inBoth);
        }
    }

    private AggregateRecords() {}

    /**
     * The record an aggregate's key names.
     *
     * @param aggregate the aggregate root's entity name, such as {@code Plan}
     * @param key the aggregate's key
     * @return the record, or empty for an aggregate the table lists as naming nothing, or doesn't
     *     list at all, which {@link #listsAggregateName} tells apart
     */
    static Optional<AuditedRecord> findRecordToAudit(String aggregate, UUID key) {
        Objects.requireNonNull(key, "key");
        return Optional.ofNullable(NAMED.get(Objects.requireNonNull(aggregate, "aggregate")))
                .map(kind -> new AuditedRecord(kind, key));
    }

    /**
     * Whether the table lists an aggregate, mapped or naming nothing.
     *
     * @param aggregate the aggregate root's entity name
     * @return false for a name in neither list, a bug that {@code AggregateRecordsTest} catches for
     *     every entity root
     */
    static boolean listsAggregateName(String aggregate) {
        return NAMED.containsKey(aggregate) || NAMING_NOTHING.contains(aggregate);
    }

    /**
     * Every aggregate the table lists, the mapped ones first.
     *
     * @return the aggregates' entity names, each once
     */
    static List<String> aggregates() {
        return Stream.concat(NAMED.keySet().stream(), NAMING_NOTHING.stream()).toList();
    }
}
