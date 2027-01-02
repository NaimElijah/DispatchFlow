package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.architecture.ProductionClasses;
import com.dispatchflow.audit.application.api.AuditedKind;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.shared.AggregateRoot;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import jakarta.persistence.Entity;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The table from an aggregate's name to the record a race's refused record names (NFR-93, ADR-162).
 * Its completeness check enumerates the aggregate roots themselves, the concrete {@code @Entity}
 * subclasses of {@code AggregateRoot}, and spells each name as the JPA metamodel does: that is the
 * kind {@code VersionedSave} puts in the {@code StaleVersion} it throws for a root, and each
 * hand-written check spells the class's simple name, which is the same name.
 */
class AggregateRecordsTest {

    private static final UUID KEY = UUID.fromString("0190a5e2-7c3b-7def-8a12-3456789abcde");
    private static final String UNLISTED = "NoSuchAggregate";

    /** Every aggregate root's entity name: the {@code @Entity} name, or the class's simple name. */
    private static List<String> aggregateRoots() {
        return ProductionClasses.ALL.stream()
                .filter(type -> type.isAssignableTo(AggregateRoot.class))
                .filter(type -> !type.getModifiers().contains(JavaModifier.ABSTRACT))
                .filter(type -> type.isAnnotatedWith(Entity.class))
                .map(AggregateRecordsTest::entityName)
                .toList();
    }

    private static String entityName(JavaClass root) {
        String declared = root.getAnnotationOfType(Entity.class).name();
        return declared.isEmpty() ? root.getSimpleName() : declared;
    }

    /** Lists, not sets, so a name listed twice, or both mapped and naming nothing, fails too. */
    @Test
    void GivenEveryAggregateRoot_WhenTheTableIsRead_ThenEachIsListedOnceAndNothingElse() {
        assertThat(aggregateRoots()).isNotEmpty();

        assertThat(AggregateRecords.aggregates()).containsExactlyInAnyOrderElementsOf(aggregateRoots());
    }

    @ParameterizedTest
    @CsvSource({
        "UserAccount, ACCOUNT",
        "Driver, ACCOUNT",
        "Session, SESSION",
        "Customer, CUSTOMER",
        "Order, ORDER",
        "ImportBatch, IMPORT_BATCH",
        "Plan, PLAN",
        "Baseline, PLAN",
        "SolveJob, JOB",
        "ReoptimizationProposal, PROPOSAL",
        "RouteRun, ROUTE",
        "Delivery, STOP",
        "StopMessages, STOP",
        "Alert, ALERT",
        "RatingRequest, RATING_REQUEST",
        "DayRoster, DAY_ROSTER"
    })
    void GivenAnAggregateKeyedByARecordOfTheAuditTrail_WhenItsRecordIsAsked_ThenItNamesThatRecord(
            String aggregate, AuditedKind kind) {
        assertThat(AggregateRecords.listsAggregateName(aggregate)).isTrue();
        assertThat(AggregateRecords.findRecordToAudit(aggregate, KEY)).contains(new AuditedRecord(kind, KEY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CompanyProfile", "PlanningSettings", "MessagingSettings", "FleetRegister"})
    void GivenAnAggregateKeyedByNoRecordOfTheAuditTrail_WhenItsRecordIsAsked_ThenItNamesNothingAndIsListed(
            String aggregate) {
        assertThat(AggregateRecords.listsAggregateName(aggregate)).isTrue();
        assertThat(AggregateRecords.findRecordToAudit(aggregate, KEY)).isEmpty();
    }

    @Test
    void GivenAnAggregateTheTableDoesNotList_WhenItsRecordIsAsked_ThenItNamesNothingAndIsUnlisted() {
        assertThat(AggregateRecords.listsAggregateName(UNLISTED)).isFalse();
        assertThat(AggregateRecords.findRecordToAudit(UNLISTED, KEY)).isEmpty();
    }
}
