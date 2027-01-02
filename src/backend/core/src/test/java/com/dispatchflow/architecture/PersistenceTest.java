package com.dispatchflow.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import org.junit.jupiter.api.Test;

/**
 * The JPA mapping rules of ADR-126, and ADR-178's two rules that keep each stored form inside its
 * module and closed to every builder and writer outside its package, checked against the
 * production classes. Two guards keep the rules from passing on nothing. One fails if the kernel's
 * {@code AggregateRoot} and embeddable values, or a module's entity root, stop being picked as
 * mapped types. The other fails if a module's stored forms stop being picked as stored forms, or a
 * record or an adapter's own embeddable starts to be.
 */
class PersistenceTest {

    private static final String ROOT = ProductionClasses.ROOT;

    @Test
    void GivenTheProductionClasses_WhenTheMappedTypesArePicked_ThenTheKernelsTypesAndAModulesRootAreAmongThem() {
        assertThat(ProductionClasses.ALL.stream()
                        .filter(type -> type.isAnnotatedWith(Entity.class)
                                || type.isAnnotatedWith(MappedSuperclass.class)
                                || type.isAnnotatedWith(Embeddable.class))
                        .map(JavaClass::getName))
                .contains(
                        "com.dispatchflow.shared.AggregateRoot",
                        "com.dispatchflow.shared.TimeWindow",
                        "com.dispatchflow.shared.GeoPoint",
                        "com.dispatchflow.shared.DaySeconds",
                        "com.dispatchflow.planning.domain.plan.Plan");
    }

    @Test
    void GivenTheProductionClasses_WhenRelationshipsAreChecked_ThenEachStaysInsideItsAggregate() {
        PersistenceRules.relationshipsStayInsideTheAggregate(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenVersionsAreChecked_ThenOnlyAggregateRootDeclaresOne() {
        PersistenceRules.onlyTheAggregateRootIsVersioned(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenStoredEnumsAreChecked_ThenEachIsStoredByName() {
        PersistenceRules.enumsAreStoredByName(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenTheAggregatesAreChecked_ThenEachIsAnEntity() {
        PersistenceRules.everyAggregateIsAnEntity(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenEntityRootsAreChecked_ThenEachChecksWhatItLoads() {
        PersistenceRules.everyEntityRootChecksWhatItLoads(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenKeysAreChecked_ThenNoneIsGenerated() {
        PersistenceRules.noKeyIsGenerated(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenRepositoriesAreChecked_ThenNoneOffersMoreThanItsPortNeeds() {
        PersistenceRules.noRepositoryOffersMoreThanItsPortNeeds(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenAdaptersAreChecked_ThenEachUsesOnlyItsModulesEntities() {
        PersistenceRules.adaptersUseOnlyTheirModulesEntities(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenEntitiesAreChecked_ThenEachLivesInItsModulesSchema() {
        PersistenceRules.everyEntityLivesInItsModulesSchema(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void
            GivenTheProductionClasses_WhenStoredFormsArePicked_ThenEachModulesStoredFormIsAndNoRecordOrAdapterEmbeddableIs() {
        assertThat(ProductionClasses.ALL.stream()
                        .filter(type -> PersistenceRules.isStoredForm(ROOT, type))
                        .map(JavaClass::getName))
                .contains(
                        "com.dispatchflow.planning.domain.plan.StoredDroppedOrder",
                        "com.dispatchflow.planning.domain.plan.ReoptimizationProposal$StoredChangedOrder",
                        "com.dispatchflow.fleet.domain.roster.StoredRosterEntry",
                        "com.dispatchflow.liveops.domain.delivery.StoredOutcome",
                        "com.dispatchflow.orders.domain.StoredPreviewRow",
                        "com.dispatchflow.reporting.domain.baseline.Baseline$StoredPlannedOrder")
                .doesNotContain(
                        "com.dispatchflow.planning.domain.drop.ExcludedVehicle",
                        "com.dispatchflow.shared.DaySeconds",
                        "com.dispatchflow.planning.adapter.out.persistence.plan.StoredRevisionRoute",
                        "com.dispatchflow.planning.adapter.out.persistence.plan.StoredRevisionStop");
    }

    @Test
    void GivenTheProductionClasses_WhenStoredFormsAreChecked_ThenEachStaysInsideItsModule() {
        PersistenceRules.storedFormsStayInsideTheirModule(ROOT).check(ProductionClasses.ALL);
    }

    @Test
    void GivenTheProductionClasses_WhenStoredFormsMembersAreChecked_ThenNoneOpensAWayToBuildOrChangeOne() {
        PersistenceRules.storedFormsOpenNoWayToBuildOrChangeThem(ROOT).check(ProductionClasses.ALL);
    }
}
