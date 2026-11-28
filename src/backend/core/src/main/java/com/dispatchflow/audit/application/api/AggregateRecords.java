package com.dispatchflow.audit.application.api;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The record the audit trail names for an aggregate known only by its name and its key, as a
 * {@code StaleVersion} carries them: {@code web}'s call wrapper writes a race's one refused record
 * from them, and that record names what it changed, as every other record does (NFR-93, ADR-140
 * decision 6, ADR-162). The name is the aggregate root's entity name, which {@code VersionedSave}
 * reads from the JPA metamodel and each hand-written check spells as the class's simple name.
 *
 * <p>The table is closed: every aggregate root is either mapped to the kind its key names, or
 * listed as naming nothing. A root keyed by another record's ID names that record, since its key
 * is that ID: a {@code Baseline} its plan, a {@code Delivery} and the {@code StopMessages} their
 * stop, a {@code RouteRun} its route, a {@code Driver} its account. The singletons and a date's
 * roster are keyed by no record the audit trail names. {@code AggregateRecordsTest} fails when a
 * root is in neither list, so a new aggregate can't drop its record without a decision.
 */
public final class AggregateRecords {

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
            Map.entry("RatingRequest", AuditedKind.RATING_REQUEST));

    private static final Set<String> NAMING_NOTHING =
            Set.of("CompanyProfile", "PlanningSettings", "MessagingSettings", "FleetRegister", "DayRoster");

    private AggregateRecords() {}

    /**
     * The record an aggregate's key names.
     *
     * @param aggregate the aggregate root's entity name, such as {@code Plan}
     * @param key the aggregate's key
     * @return the record, or empty for an aggregate the table lists as naming nothing
     * @throws IllegalArgumentException when the table lists the aggregate neither way, a bug that
     *     {@code AggregateRecordsTest} catches first
     */
    public static Optional<AuditedRecord> of(String aggregate, UUID key) {
        Objects.requireNonNull(key, "key");
        AuditedKind kind = NAMED.get(Objects.requireNonNull(aggregate, "aggregate"));
        if (kind != null) {
            return Optional.of(new AuditedRecord(kind, key));
        }
        if (NAMING_NOTHING.contains(aggregate)) {
            return Optional.empty();
        }
        throw new IllegalArgumentException("The audit trail lists no record for the aggregate " + aggregate);
    }

    /**
     * Every aggregate the table lists, mapped or naming nothing.
     *
     * @return the aggregates' entity names
     */
    public static Set<String> aggregates() {
        return Stream.concat(NAMED.keySet().stream(), NAMING_NOTHING.stream()).collect(Collectors.toUnmodifiableSet());
    }
}
