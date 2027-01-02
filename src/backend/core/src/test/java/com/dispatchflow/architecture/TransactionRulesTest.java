package com.dispatchflow.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.archfixture.theta.adapter.in.listen.AuditsASuccess;
import com.dispatchflow.archfixture.theta.adapter.in.listen.AuditsThroughTheService;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ConcreteListenerUnderAnId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ExtendsTheConcreteListener;
import com.dispatchflow.archfixture.theta.adapter.in.listen.HandsOnASuccess;
import com.dispatchflow.archfixture.theta.adapter.in.listen.InheritedListenerUnderAnId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListenerInATransaction;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListenerOnAnInterface;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListensAsync;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListensUnderAnId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListensUnderNoId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ListensWithoutAsync;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ModuleListenerUnderAnId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.ModuleListenerUnderNoId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.OpensATransaction;
import com.dispatchflow.archfixture.theta.adapter.in.listen.PlainListener;
import com.dispatchflow.archfixture.theta.adapter.in.listen.SharesAnId;
import com.dispatchflow.archfixture.theta.adapter.in.listen.SharesAnIdToo;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.JakartaTransactionalLedgers;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.LedgersWithATransactionalMethod;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.LocksARowWithoutTheCheck;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.LocksAfterTheCheck;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.LocksBeforeTheCheck;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.LocksWithoutTheCheck;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.PlainLedgers;
import com.dispatchflow.archfixture.theta.adapter.out.persistence.TransactionalLedgers;
import com.dispatchflow.archfixture.theta.application.api.AuditLog;
import com.dispatchflow.archfixture.theta.application.api.Refusals;
import com.dispatchflow.archfixture.theta.application.api.Solve;
import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import com.dispatchflow.archfixture.theta.application.port.out.RouteOptimizer;
import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import com.dispatchflow.archfixture.theta.application.service.CallsASplitApi;
import com.dispatchflow.archfixture.theta.application.service.CallsASplitUseCase;
import com.dispatchflow.archfixture.theta.application.service.CountsLedgers;
import com.dispatchflow.archfixture.theta.application.service.DelegatesToASplitApi;
import com.dispatchflow.archfixture.theta.application.service.FinalMethodService;
import com.dispatchflow.archfixture.theta.application.service.FinalService;
import com.dispatchflow.archfixture.theta.application.service.ForgetsItsTransaction;
import com.dispatchflow.archfixture.theta.application.service.LedgerCount;
import com.dispatchflow.archfixture.theta.application.service.ReadsLedgers;
import com.dispatchflow.archfixture.theta.application.service.SolvesLedgers;
import com.dispatchflow.archfixture.theta.application.service.SolvesLedgersChange;
import com.dispatchflow.archfixture.theta.application.service.SplitButHoldsLedgers;
import com.dispatchflow.archfixture.theta.application.service.SplitButHoldsLedgersChange;
import com.dispatchflow.archfixture.theta.application.service.SplitButTransactional;
import com.dispatchflow.archfixture.theta.application.service.SplitButTransactionalChange;
import com.dispatchflow.archfixture.theta.application.service.SplitWithATransactionalMethod;
import com.dispatchflow.archfixture.theta.application.service.SplitWithATransactionalMethodChange;
import com.dispatchflow.archfixture.theta.application.service.TransactionalOnAMethodOnly;
import com.dispatchflow.archfixture.theta.application.service.TransactionalRecord;
import com.dispatchflow.archfixture.theta.application.service.WaitsOnTheOptimizer;
import com.dispatchflow.archfixture.theta.application.service.audit.AnswersAlikeChange;
import com.dispatchflow.archfixture.theta.application.service.audit.AnswersAlikeThroughTheHelperChange;
import com.dispatchflow.archfixture.theta.application.service.audit.AuditLogService;
import com.dispatchflow.archfixture.theta.application.service.audit.DelegatesAndAudits;
import com.dispatchflow.archfixture.theta.application.service.audit.DelegatesAndRecordsItsRefusal;
import com.dispatchflow.archfixture.theta.application.service.audit.DelegatesAndRecordsItsRefusalThroughTheHelper;
import com.dispatchflow.archfixture.theta.application.service.audit.NestsASuccessWithNoTransaction;
import com.dispatchflow.archfixture.theta.application.service.audit.ReadOnlyButAuditing;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsASuccessInALambdaOfAReadOnlyRead;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsASuccessInAReadOnlyRead;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsASuccessWithoutATransaction;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsInANestedClass;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsItsRefusalInANestedClass;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsItsRefusalInATransactionalMethod;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsItsRefusalInsideItsTransaction;
import com.dispatchflow.archfixture.theta.application.service.audit.RecordsItsRefusalThroughTheHelperInsideItsTransaction;
import com.dispatchflow.archfixture.theta.application.service.audit.ReferencesTheRefusalHelperInsideItsTransaction;
import com.dispatchflow.archfixture.theta.application.service.view.ChangesAtRepeatableRead;
import com.dispatchflow.archfixture.theta.application.service.view.ChangesAtSerializable;
import com.dispatchflow.archfixture.theta.application.service.view.ChangesBesideAView;
import com.dispatchflow.archfixture.theta.application.service.view.HoldsAViewsNamedTypeOutsideThePorts;
import com.dispatchflow.archfixture.theta.application.service.view.LedgerViews;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsAViewAtReadCommitted;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsAViewAtRepeatableRead;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsAViewAtSerializable;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsAViewAtTheDefaultLevel;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsAViewInAMethodBelowRepeatableRead;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsLedgersInAMethodAtSerializable;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsWithoutAViewAtReadCommitted;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsWithoutAViewAtReadUncommitted;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsWithoutAViewAtRepeatableRead;
import com.dispatchflow.archfixture.theta.application.service.view.ReadsWithoutAViewAtSerializable;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.AopConfigException;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Each rule of {@link TransactionRules} flags its deliberately wrong fixture under {@code
 * archfixture.theta} and passes the clean ones.
 */
class TransactionRulesTest {

    private static final String FIXTURE_ROOT = FixtureClasses.ROOT;

    /** The package-private queries the theta adapters call, named so the rule can read their SQL. */
    private static final Class<?> LEDGER_ROWS = loadLedgerRowsClass();

    /**
     * Types that several fixtures hold or call, added to every check so a rule sees what they are,
     * and {@link LedgerCount}, a record that no rule may take for a service.
     */
    private static final Class<?>[] PORTS = {
        Ledgers.class,
        RouteOptimizer.class,
        AuditLog.class,
        Refusals.class,
        Solve.class,
        LedgerCount.class,
        SolvesLedgers.class
    };

    private static Class<?> loadLedgerRowsClass() {
        try {
            return Class.forName("com.dispatchflow.archfixture.theta.adapter.out.persistence.LedgerRows");
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("the theta fixtures lost LedgerRows", missing);
        }
    }

    private static boolean reportsViolation(ArchRule rule, Class<?>... fixtures) {
        Class<?>[] all = new Class<?>[fixtures.length + PORTS.length];
        System.arraycopy(fixtures, 0, all, 0, fixtures.length);
        System.arraycopy(PORTS, 0, all, fixtures.length, PORTS.length);
        return rule.evaluate(FixtureClasses.only(all)).hasViolation();
    }

    private static final Class<?>[] CLEAN = {
        CountsLedgers.class,
        ReadsLedgers.class,
        SolvesLedgers.class,
        SolvesLedgersChange.class,
        PlainLedgers.class,
        PlainListener.class
    };

    @ParameterizedTest
    @ValueSource(
            classes = {
                TransactionalLedgers.class,
                JakartaTransactionalLedgers.class,
                LedgersWithATransactionalMethod.class,
                ListenerInATransaction.class,
                OpensATransaction.class
            })
    void GivenATransactionOutsideTheServices_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(TransactionRules.transactionsStartOnlyInServices(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenTransactionsOnlyInTheServices_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.transactionsStartOnlyInServices(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @Test
    void GivenAServiceWithNoTransaction_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT), ForgetsItsTransaction.class))
                .isTrue();
    }

    @Test
    void GivenASplitUseCaseWithATransactionalMethod_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT),
                        SplitWithATransactionalMethod.class,
                        SplitWithATransactionalMethodChange.class))
                .isTrue();
    }

    @Test
    void GivenAServiceTransactionalOnAMethodOnly_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT), TransactionalOnAMethodOnly.class))
                .isTrue();
    }

    @Test
    void GivenASplitUseCaseThatOpensATransactionToo_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT),
                        SplitButTransactional.class,
                        SplitButTransactionalChange.class))
                .isTrue();
    }

    @Test
    void GivenTransactionalServicesASplitUseCaseAndAValue_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {CallsASplitUseCase.class, CallsASplitApi.class})
    void GivenATransactionalServiceCallingASplitUseCase_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenADelegateCallingASplitUseCaseWithNoTransaction_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT), DelegatesToASplitApi.class))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.aServiceWithoutATransactionTouchesNoData(FIXTURE_ROOT),
                        DelegatesToASplitApi.class))
                .isFalse();
    }

    @Test
    void GivenAServiceWithoutATransactionThatTouchesData_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aServiceWithoutATransactionTouchesNoData(FIXTURE_ROOT),
                        SplitButHoldsLedgers.class,
                        SplitButHoldsLedgersChange.class))
                .isTrue();
    }

    @Test
    void GivenAUseCaseWithoutATransactionThatRecordsItsRefusal_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyServiceIsTransactional(FIXTURE_ROOT),
                        DelegatesAndRecordsItsRefusal.class))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.aServiceWithoutATransactionTouchesNoData(FIXTURE_ROOT),
                        DelegatesAndRecordsItsRefusal.class))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.successIsRecordedOnlyInATransactionalService(FIXTURE_ROOT),
                        DelegatesAndRecordsItsRefusal.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                DelegatesAndAudits.class,
                AuditsASuccess.class,
                HandsOnASuccess.class,
                AuditsThroughTheService.class,
                RecordsASuccessInAReadOnlyRead.class,
                RecordsASuccessInALambdaOfAReadOnlyRead.class,
                RecordsASuccessWithoutATransaction.class
            })
    void GivenASuccessRecordedOutsideAReadWriteTransactionOfAService_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(
                        TransactionRules.successIsRecordedOnlyInATransactionalService(FIXTURE_ROOT),
                        fixture,
                        AuditLogService.class))
                .isTrue();
    }

    @Test
    void GivenSuccessesRecordedOnlyInTransactionalServices_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.successIsRecordedOnlyInATransactionalService(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @Test
    void GivenASuccessRecordedInANestedClass_WhenChecked_ThenItCountsAsTheClassItSitsIn() {
        assertThat(reportsViolation(
                        TransactionRules.successIsRecordedOnlyInATransactionalService(FIXTURE_ROOT),
                        RecordsInANestedClass.class,
                        RecordsInANestedClass.Step.class))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.successIsRecordedOnlyInATransactionalService(FIXTURE_ROOT),
                        NestsASuccessWithNoTransaction.class,
                        NestsASuccessWithNoTransaction.Step.class))
                .isTrue();
    }

    @Test
    void GivenATransactionalServiceThatRecordsItsRefusal_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        RecordsItsRefusalInsideItsTransaction.class))
                .isTrue();
    }

    @Test
    void GivenATransactionalServiceThatRunsItsWorkThroughTheRefusalHelper_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        RecordsItsRefusalThroughTheHelperInsideItsTransaction.class))
                .isTrue();
    }

    @Test
    void GivenATransactionalServiceThatReferencesTheRefusalHelper_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        ReferencesTheRefusalHelperInsideItsTransaction.class))
                .isTrue();
    }

    @Test
    void GivenARefusalRecordedInATransactionalMethodOfAClassWithNoTransaction_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        RecordsItsRefusalInATransactionalMethod.class))
                .isTrue();
    }

    @Test
    void GivenAListedChangeThatRunsItsWorkThroughTheRefusalHelper_WhenChecked_ThenTheListDoesNotExcuseIt() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(
                                FIXTURE_ROOT, Set.of(AnswersAlikeThroughTheHelperChange.class.getSimpleName())),
                        AnswersAlikeThroughTheHelperChange.class))
                .isTrue();
    }

    @Test
    void GivenARefusalRecordedInANestedClassOfATransactionalService_WhenChecked_ThenItCountsAsTheService() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        RecordsItsRefusalInANestedClass.class,
                        RecordsItsRefusalInANestedClass.Step.class))
                .isTrue();
    }

    @Test
    void GivenAChangeThatAnswersARefusalAlike_WhenChecked_ThenItIsFlaggedUnlessListed() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        AnswersAlikeChange.class))
                .isTrue();
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(
                                FIXTURE_ROOT, Set.of(AnswersAlikeChange.class.getSimpleName())),
                        AnswersAlikeChange.class))
                .isFalse();
    }

    @Test
    void GivenRefusalsRecordedOnlyOutsideATransaction_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()), CLEAN))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        DelegatesAndRecordsItsRefusal.class))
                .isFalse();
        assertThat(reportsViolation(
                        TransactionRules.refusalIsNeverRecordedInsideATransaction(FIXTURE_ROOT, Set.of()),
                        DelegatesAndRecordsItsRefusalThroughTheHelper.class))
                .isFalse();
    }

    @Test
    void GivenSplitUseCasesThatTouchNoData_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.aServiceWithoutATransactionTouchesNoData(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {FinalService.class, FinalMethodService.class, TransactionalRecord.class})
    void GivenAFinalTransactionalClassOrMethod_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(TransactionRules.transactionalClassesCanBeProxied(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenTransactionalClassesSpringCanSubclass_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.transactionalClassesCanBeProxied(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @Test
    void GivenAFinalTransactionalClass_WhenSpringBuildsItsProxyClass_ThenItCannot() {
        ProxyFactory factory = new ProxyFactory();
        factory.setTargetClass(FinalService.class);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor());

        assertThatThrownBy(() -> factory.getProxyClass(FinalService.class.getClassLoader()))
                .isInstanceOf(AopConfigException.class);
    }

    @Test
    void GivenATransactionalServiceHoldingAnOutsideCallPort_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.noTransactionWaitsOnAnOutsideCall(
                                FIXTURE_ROOT, TransactionRules.OUTSIDE_CALL_PORTS),
                        WaitsOnTheOptimizer.class))
                .isTrue();
    }

    @Test
    void GivenOutsideCallsOnlyBeforeTheTransaction_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.noTransactionWaitsOnAnOutsideCall(
                                FIXTURE_ROOT, TransactionRules.OUTSIDE_CALL_PORTS),
                        CLEAN))
                .isFalse();
    }

    @Test
    void GivenAReadOnlyServiceThatAudits_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.anAuditingServiceIsNeverReadOnly(FIXTURE_ROOT), ReadOnlyButAuditing.class))
                .isTrue();
    }

    @Test
    void GivenAnAdapterTakingALockWithoutTheCheck_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.lockTakingMethodsRequireATransaction(FIXTURE_ROOT),
                        LocksWithoutTheCheck.class,
                        LEDGER_ROWS))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(classes = {LocksBeforeTheCheck.class, LocksARowWithoutTheCheck.class})
    void GivenAnAdapterLockingBeforeOrWithoutTheCheck_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(
                        TransactionRules.lockTakingMethodsRequireATransaction(FIXTURE_ROOT), fixture, LEDGER_ROWS))
                .isTrue();
    }

    @Test
    void GivenAnAdapterCheckingBeforeItsLock_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.lockTakingMethodsRequireATransaction(FIXTURE_ROOT),
                        LocksAfterTheCheck.class,
                        LEDGER_ROWS))
                .isFalse();
    }

    @Test
    void GivenAListenerThatRunsSynchronouslyAfterTheCommit_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(TransactionRules.everyListenerIsAsync(FIXTURE_ROOT), ListensWithoutAsync.class))
                .isTrue();
    }

    @ParameterizedTest
    @ValueSource(classes = {ListensUnderNoId.class, ModuleListenerUnderNoId.class})
    void GivenAListenerUnderNoIdOfItsOwn_WhenChecked_ThenItIsFlagged(Class<?> fixture) {
        assertThat(reportsViolation(TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT), fixture))
                .isTrue();
    }

    @Test
    void GivenAListenerDeclaredOnAnAbstractClass_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT),
                        InheritedListenerUnderAnId.class))
                .isTrue();
    }

    @Test
    void GivenAListenerOnAConcreteClassAnotherExtends_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT),
                        ConcreteListenerUnderAnId.class,
                        ExtendsTheConcreteListener.class))
                .isTrue();
    }

    @Test
    void GivenAListenerDeclaredOnAnInterface_WhenChecked_ThenItIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT), ListenerOnAnInterface.class))
                .isTrue();
    }

    @Test
    void GivenTwoListenersUnderOneId_WhenChecked_ThenTheyAreFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT),
                        SharesAnId.class,
                        SharesAnIdToo.class))
                .isTrue();
    }

    @Test
    void GivenListenersThatNameTheirIds_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerNamesAUniqueStableId(FIXTURE_ROOT),
                        ListensUnderAnId.class,
                        ModuleListenerUnderAnId.class,
                        PlainListener.class))
                .isFalse();
    }

    @Test
    void GivenAnAsyncListener_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.everyListenerIsAsync(FIXTURE_ROOT), ListensAsync.class, PlainListener.class))
                .isFalse();
    }

    @Test
    void GivenReadOnlyServicesThatDoNotAudit_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(TransactionRules.anAuditingServiceIsNeverReadOnly(FIXTURE_ROOT), CLEAN))
                .isFalse();
    }

    @Test
    void GivenAReadOnlyServiceReadingItsModulesViewsAtTheDefaultLevel_WhenChecked_ThenItIsFlaggedWithItsLevel() {
        assertThat(TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(ReadsAViewAtTheDefaultLevel.class, ThetaViews.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(ReadsAViewAtTheDefaultLevel.class.getName())
                .contains("reads a view at DEFAULT, not REPEATABLE_READ");
    }

    @Test
    void GivenAReadOnlyMethodReadingItsModulesViewsAtTheDefaultLevel_WhenChecked_ThenThatMethodIsFlagged() {
        assertThat(TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(ReadsAViewInAMethodBelowRepeatableRead.class, ThetaViews.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(ReadsAViewInAMethodBelowRepeatableRead.class.getName() + ".count()")
                .contains("reads a view at DEFAULT, not REPEATABLE_READ");
    }

    @Test
    void GivenAReadOnlyServiceReadingItsModulesViewsAtReadCommitted_WhenChecked_ThenItIsFlaggedWithItsLevel() {
        assertThat(TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(ReadsAViewAtReadCommitted.class, ThetaViews.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(ReadsAViewAtReadCommitted.class.getName())
                .contains("reads a view at READ_COMMITTED, not REPEATABLE_READ");
    }

    @Test
    void GivenAReadWriteServiceAtRepeatableRead_WhenChecked_ThenItIsFlaggedForLeavingTheLoginsLevel() {
        assertThat(TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(ChangesAtRepeatableRead.class, ThetaViews.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(ChangesAtRepeatableRead.class.getName())
                .contains("writes at REPEATABLE_READ, not the login's level (DEFAULT)");
    }

    @Test
    void GivenAReadOnlyServiceWithoutAViewsPortAtRepeatableRead_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT),
                        ReadsWithoutAViewAtRepeatableRead.class))
                .isFalse();
    }

    @Test
    void GivenAReadOnlyServiceWithoutAViewsPortAtTheDefaultLevel_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT),
                        ReadsLedgers.class))
                .isFalse();
    }

    static Stream<Arguments> transactionsAtALevelTheirReadsDoNotNeed() {
        String notForAView = ", not REPEATABLE_READ or the login's level (DEFAULT)";
        return Stream.of(
                Arguments.of(ReadsWithoutAViewAtReadCommitted.class, "", "reads at READ_COMMITTED" + notForAView),
                Arguments.of(ReadsWithoutAViewAtReadUncommitted.class, "", "reads at READ_UNCOMMITTED" + notForAView),
                Arguments.of(ReadsWithoutAViewAtSerializable.class, "", "reads at SERIALIZABLE" + notForAView),
                Arguments.of(
                        ReadsLedgersInAMethodAtSerializable.class, ".count()", "reads at SERIALIZABLE" + notForAView),
                Arguments.of(ReadsAViewAtSerializable.class, "", "reads a view at SERIALIZABLE, not REPEATABLE_READ"),
                Arguments.of(
                        ChangesAtSerializable.class, "", "writes at SERIALIZABLE, not the login's level (DEFAULT)"));
    }

    @ParameterizedTest
    @MethodSource("transactionsAtALevelTheirReadsDoNotNeed")
    void GivenATransactionAtALevelItsReadsDoNotNeed_WhenChecked_ThenThatClassOrMethodIsFlaggedWithItsLevel(
            Class<?> fixture, String flaggedMethod, String message) {
        assertThat(TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT)
                        .evaluate(FixtureClasses.only(fixture, ThetaViews.class, Ledgers.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains(fixture.getName() + flaggedMethod + " ")
                .contains(message);
    }

    @Test
    void GivenAReadOnlyServiceReadingItsModulesViewsAtRepeatableRead_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT),
                        ReadsAViewAtRepeatableRead.class,
                        ThetaViews.class))
                .isFalse();
    }

    @Test
    void GivenAReadWriteServiceWithARepeatableReadMethodReadingItsModulesViews_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT),
                        ChangesBesideAView.class,
                        ThetaViews.class))
                .isFalse();
    }

    @Test
    void GivenAReadOnlyServiceHoldingAViewsNamedTypeOutsideThePorts_WhenChecked_ThenNothingIsFlagged() {
        assertThat(reportsViolation(
                        TransactionRules.aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel(FIXTURE_ROOT),
                        HoldsAViewsNamedTypeOutsideThePorts.class,
                        LedgerViews.class))
                .isFalse();
    }
}
