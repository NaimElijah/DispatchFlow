package com.dispatchflow.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.archfixture.ReadsAStoredFormFromTheRoot;
import com.dispatchflow.archfixture.alpha.adapter.in.web.ReadsAStoredFormFromTheWeb;
import com.dispatchflow.archfixture.alpha.adapter.out.geocoding.ReadsAStoredFormFromAnotherAdapter;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.ExtendsAStoredForm;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.ListCrudRepositoryOfRoots;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.NarrowRepository;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.ReadsAnotherModulesEntity;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.ReadsItsModulesStoredForm;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.SpecifiesItsWayAround;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.WideRepository;
import com.dispatchflow.archfixture.alpha.adapter.out.persistence.view.ReadsItsModulesStoredFormBelowTheAdapter;
import com.dispatchflow.archfixture.alpha.application.ListsStoredFormsInASignature;
import com.dispatchflow.archfixture.alpha.application.ReadsARecordEmbeddable;
import com.dispatchflow.archfixture.alpha.application.ReadsAStoredFormOutsidePersistence;
import com.dispatchflow.archfixture.alpha.domain.entity.GeneratesItsKey;
import com.dispatchflow.archfixture.alpha.domain.entity.MappedChild;
import com.dispatchflow.archfixture.alpha.domain.entity.MappedRoot;
import com.dispatchflow.archfixture.alpha.domain.entity.RootWithoutALoadCheck;
import com.dispatchflow.archfixture.alpha.domain.entity.UnmappedRoot;
import com.dispatchflow.archfixture.alpha.domain.entity.VersionedChild;
import com.dispatchflow.archfixture.alpha.domain.entity.VersionsThroughAGetter;
import com.dispatchflow.archfixture.alpha.domain.enumstorage.EmbedsAnEnumByPosition;
import com.dispatchflow.archfixture.alpha.domain.enumstorage.KeysAMapByPosition;
import com.dispatchflow.archfixture.alpha.domain.enumstorage.StoresAnEnumAsAnOrdinal;
import com.dispatchflow.archfixture.alpha.domain.enumstorage.StoresAnEnumByPosition;
import com.dispatchflow.archfixture.alpha.domain.enumstorage.StoresEnumsByPositionInAList;
import com.dispatchflow.archfixture.alpha.domain.mapping.AlphaPoint;
import com.dispatchflow.archfixture.alpha.domain.mapping.HoldsItsModulesStoredForm;
import com.dispatchflow.archfixture.alpha.domain.mapping.MappedWithJakartaPersistence;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAProtectedConstructorTakingAValue;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAPublicConstructor;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAPublicFactory;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAPublicReset;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAPublicWriter;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAnOpenConstant;
import com.dispatchflow.archfixture.alpha.domain.mapping.StoredFormWithAnOpenField;
import com.dispatchflow.archfixture.alpha.domain.relationship.RelatesToAnotherAggregate;
import com.dispatchflow.archfixture.alpha.domain.relationship.RelatesToAnotherModule;
import com.dispatchflow.archfixture.alpha.domain.relationship.RootsRelatingToEachOtherFirst;
import com.dispatchflow.archfixture.alpha.domain.relationship.RootsRelatingToEachOtherSecond;
import com.dispatchflow.archfixture.alpha.domain.relationship.SharesAnotherAggregatesChild;
import com.dispatchflow.archfixture.alpha.domain.schema.CollectsWithoutASchema;
import com.dispatchflow.archfixture.alpha.domain.schema.JoinsThroughADefaultTable;
import com.dispatchflow.archfixture.alpha.domain.schema.MappedInAnotherSchema;
import com.dispatchflow.archfixture.alpha.domain.schema.MappedWithoutASchema;
import com.dispatchflow.archfixture.beta.adapter.out.persistence.ReadsAnotherModulesStoredFormInPersistence;
import com.dispatchflow.archfixture.beta.application.ReadsAnEmbeddableOutsideADomain;
import com.dispatchflow.archfixture.beta.domain.ReadsAnotherModulesStoredForm;
import com.dispatchflow.archfixture.beta.domainsibling.SiblingLine;
import com.dispatchflow.archfixture.shared.adapter.out.persistence.ReadsAModulesStoredForm;
import com.tngtech.archunit.lang.ArchRule;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Each rule of {@link PersistenceRules} flags its deliberately wrong fixture and passes the clean ones. */
class PersistenceRulesTest {

    private static final String FIXTURE_ROOT = FixtureClasses.ROOT;

    private static boolean reportsViolation(ArchRule rule, Class<?>... fixtures) {
        return rule.evaluate(FixtureClasses.only(fixtures)).hasViolation();
    }

    @ParameterizedTest
    @ValueSource(classes = {RelatesToAnotherAggregate.class, RelatesToAnotherModule.class})
    void GivenARelationshipOutsideItsAggregate_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(PersistenceRules.relationshipsStayInsideTheAggregate(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenTwoRootsThatMapEachOther_WhenChecked_ThenBothSidesAreFlagged() {
        assertThat(PersistenceRules.relationshipsStayInsideTheAggregate(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(
                                RootsRelatingToEachOtherFirst.class, RootsRelatingToEachOtherSecond.class))
                        .getFailureReport()
                        .getDetails())
                .hasSize(2);
    }

    @Test
    void GivenARootThatRelatesToAnotherAggregatesChild_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.relationshipsStayInsideTheAggregate(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedChild.class,
                        SharesAnotherAggregatesChild.class))
                .isTrue();
    }

    @Test
    void GivenARootWithItsChildrenAndAChildReferringBackToIt_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.relationshipsStayInsideTheAggregate(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedChild.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {VersionedChild.class, VersionsThroughAGetter.class})
    void GivenAVersionOutsideAggregateRoot_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(PersistenceRules.onlyTheAggregateRootIsVersioned(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenARootThatInheritsAggregateRootsVersion_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.onlyTheAggregateRootIsVersioned(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedChild.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                StoresAnEnumByPosition.class,
                StoresAnEnumAsAnOrdinal.class,
                StoresEnumsByPositionInAList.class,
                EmbedsAnEnumByPosition.class,
                KeysAMapByPosition.class
            })
    void GivenAnEnumStoredByPosition_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(PersistenceRules.enumsAreStoredByName(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenEnumsStoredByNameAloneAndInAList_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.enumsAreStoredByName(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedWithJakartaPersistence.class))
                .isFalse();
    }

    @Test
    void GivenAnAggregateRootThatIsNotAnEntity_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(PersistenceRules.everyAggregateIsAnEntity(FIXTURE_ROOT), UnmappedRoot.class))
                .isTrue();
    }

    @Test
    void GivenAnEntityRootAndAChild_WhenEveryAggregateIsCheckedForItsMapping_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.everyAggregateIsAnEntity(FIXTURE_ROOT), MappedRoot.class, MappedChild.class))
                .isFalse();
    }

    @Test
    void GivenAnEntityRootWithNoLoadCheck_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.everyEntityRootChecksWhatItLoads(FIXTURE_ROOT), RootWithoutALoadCheck.class))
                .isTrue();
    }

    @Test
    void GivenAnEntityRootWithItsLoadCheckAndAChildWithout_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.everyEntityRootChecksWhatItLoads(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedChild.class))
                .isFalse();
    }

    @Test
    void GivenAGeneratedKey_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(PersistenceRules.noKeyIsGenerated(FIXTURE_ROOT), GeneratesItsKey.class))
                .isTrue();
    }

    @Test
    void GivenKeysTheFactoriesAssign_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.noKeyIsGenerated(FIXTURE_ROOT), MappedRoot.class, MappedChild.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {WideRepository.class, ListCrudRepositoryOfRoots.class, SpecifiesItsWayAround.class})
    void GivenARepositoryThatOffersCrud_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(PersistenceRules.noRepositoryOffersMoreThanItsPortNeeds(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenAPlainRepository_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.noRepositoryOffersMoreThanItsPortNeeds(FIXTURE_ROOT), NarrowRepository.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                MappedInAnotherSchema.class,
                MappedWithoutASchema.class,
                CollectsWithoutASchema.class,
                JoinsThroughADefaultTable.class
            })
    void GivenAnEntityOutsideItsModulesSchema_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(PersistenceRules.everyEntityLivesInItsModulesSchema(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenAnAdapterThatReadsAnotherModulesEntity_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.adaptersUseOnlyTheirModulesEntities(FIXTURE_ROOT),
                        ReadsAnotherModulesEntity.class))
                .isTrue();
    }

    @Test
    void GivenAnAdapterOverItsOwnModulesEntity_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.adaptersUseOnlyTheirModulesEntities(FIXTURE_ROOT), NarrowRepository.class))
                .isFalse();
    }

    @Test
    void GivenEntitiesInTheirModulesSchema_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.everyEntityLivesInItsModulesSchema(FIXTURE_ROOT),
                        MappedRoot.class,
                        MappedChild.class,
                        MappedWithJakartaPersistence.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                ReadsAStoredFormOutsidePersistence.class,
                ListsStoredFormsInASignature.class,
                ReadsAStoredFormFromTheWeb.class,
                ReadsAStoredFormFromAnotherAdapter.class
            })
    void GivenItsModulesLayerOtherThanDomainOrPersistenceReadingAStoredForm_WhenChecked_ThenItIsFlagged(
            Class<?> fixture) {
        assertThat(PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(StoredAlphaLine.class, fixture))
                        .getFailureReport()
                        .getDetails())
                .isNotEmpty()
                .allSatisfy(detail ->
                        assertThat(detail).contains(fixture.getName()).contains(StoredAlphaLine.class.getName()));
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                ReadsAnotherModulesStoredForm.class,
                ReadsAnotherModulesStoredFormInPersistence.class,
                ReadsAModulesStoredForm.class,
                ReadsAStoredFormFromTheRoot.class
            })
    void GivenAnotherModuleTheKernelOrTheRootReadingAStoredForm_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(StoredAlphaLine.class, fixture))
                        .getFailureReport()
                        .getDetails())
                .isNotEmpty()
                .allSatisfy(detail ->
                        assertThat(detail).contains(fixture.getName()).contains(StoredAlphaLine.class.getName()));
    }

    @Test
    void GivenAClassThatExtendsAStoredForm_WhenChecked_ThenItIsFlaggedForExtendingIt() {
        assertThat(PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(StoredAlphaLine.class, ExtendsAStoredForm.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains("extends the stored form");
    }

    @Test
    void GivenItsModulesDomainHoldingAStoredForm_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT),
                        StoredAlphaLine.class,
                        HoldsItsModulesStoredForm.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {ReadsItsModulesStoredForm.class, ReadsItsModulesStoredFormBelowTheAdapter.class})
    void GivenItsModulesPersistenceAdapterOrAPackageBelowItReadingAStoredForm_WhenChecked_ThenNothingIsFlagged(
            Class<?> fixture) {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT),
                        StoredAlphaLine.class,
                        fixture))
                .isFalse();
    }

    @Test
    void GivenARecordEmbeddableReadByTheApplicationLayer_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT),
                        AlphaPoint.class,
                        ReadsARecordEmbeddable.class))
                .isFalse();
    }

    @Test
    void GivenAnEmbeddableClassDeclaredOutsideAModulesDomain_WhenReadByTheApplicationLayer_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsStayInsideTheirModule(FIXTURE_ROOT),
                        SiblingLine.class,
                        ReadsAnEmbeddableOutsideADomain.class))
                .isFalse();
    }

    static Stream<Arguments> storedFormsThatOpenAWayToBuildOrChangeThem() {
        return Stream.of(
                Arguments.of(
                        StoredFormWithAPublicConstructor.class, ".<init>(java.lang.String) opens a way to build it"),
                Arguments.of(
                        StoredFormWithAProtectedConstructorTakingAValue.class,
                        ".<init>(java.lang.String) opens a way to build it"),
                Arguments.of(StoredFormWithAnOpenField.class, ".code is not private"),
                Arguments.of(StoredFormWithAnOpenConstant.class, ".DEFAULT_CODE is not private"),
                Arguments.of(
                        StoredFormWithAPublicWriter.class, ".changeCode(java.lang.String) opens a way to change it"),
                Arguments.of(StoredFormWithAPublicFactory.class, ".none() opens a way to build it"),
                Arguments.of(StoredFormWithAPublicReset.class, ".clear() opens a way to change it"));
    }

    @ParameterizedTest
    @MethodSource("storedFormsThatOpenAWayToBuildOrChangeThem")
    void GivenAStoredFormThatOpensAWayToBuildOrChangeIt_WhenChecked_ThenThatMemberIsFlagged(
            Class<?> fixture, String flaggedMember) {
        assertThat(PersistenceRules.storedFormsOpenNoWayToBuildOrChangeThem(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(fixture))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(fixture.getName())
                .contains(flaggedMember);
    }

    @Test
    void GivenAStoredFormWithHibernatesConstructorAGetterAndEqualsOpen_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsOpenNoWayToBuildOrChangeThem(FIXTURE_ROOT), StoredAlphaLine.class))
                .isFalse();
    }

    @Test
    void GivenARecordEmbeddableWithItsPublicConstructor_WhenItsMembersAreChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        PersistenceRules.storedFormsOpenNoWayToBuildOrChangeThem(FIXTURE_ROOT), AlphaPoint.class))
                .isFalse();
    }
}
