package com.dispatchflow.access.adapter.in.job;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.CapturedLogs;
import com.dispatchflow.StandInProfiles;
import com.dispatchflow.access.application.port.out.InMemoryUserAccountRepository;
import com.dispatchflow.access.application.service.account.SeedAccounts;
import com.dispatchflow.access.application.service.account.SeedAccountsChange;
import com.dispatchflow.access.domain.AccessError.InvalidEmail;
import com.dispatchflow.access.domain.AccessError.NoRoleGiven;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.architecture.ProductionClasses;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.web.security.ProcessEnvironment;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

/**
 * The startup trigger of the seed (ADR-133): it exists only under exactly {@code dev} or exactly
 * {@code test}, where it stores every entry of the shared list with one server step's trace, and a
 * list it can't read stops the start. "The core starts" here is a context refresh followed by its
 * runners, which is what Spring Boot does at startup.
 */
class SeedAccountsAtStartupTest {

    private static final String LIST = "/seeded-accounts.properties";
    private static final String PREFIX = StandInProfiles.SEEDED_ACCOUNTS + ".";
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final String LONE_ID = "0198c3a0-5d1e-7a01-8a00-00000000f001";

    /** Access's configuration, package-private in the module's root, which imports the seed's two beans. */
    private static final String ACCESS_CONFIGURATION = "com.dispatchflow.access.AccessConfiguration";

    private final InMemoryUserAccountRepository accounts = new InMemoryUserAccountRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(SeedAccountsAtStartup.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            // The real profile files, so each profile imports the list as it does at startup.
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withBean(SeedAccounts.class, this::seedAccountsUseCase)
            .withUserConfiguration(SeedAccountsAtStartup.class);

    @Test
    void GivenNoProfile_WhenTheCoreStarts_ThenNoAccountIsSeeded() {
        startWithProfiles("", context -> assertThat(context).doesNotHaveBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).isEmpty();
    }

    /** A deployment's own profile, and each mix of profiles that imports the list beside another. */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"prod", "dev,prod", "test,prod", "test,dev", "dev,e2e"})
    void GivenAnotherMixOfProfiles_WhenTheCoreStarts_ThenNoAccountIsSeeded(String profiles) {
        startWithProfiles(profiles, context -> assertThat(context).doesNotHaveBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).isEmpty();
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {StandInProfiles.DEV, StandInProfiles.TEST})
    void GivenExactlyDevOrExactlyTest_WhenTheCoreStarts_ThenEveryListedAccountIsSeeded(String profile) {
        startWithProfiles(profile, context -> assertThat(context).hasSingleBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).extracting(UserAccount::id).containsExactlyInAnyOrderElementsOf(listedIds());
    }

    @Test
    void GivenTheSharedList_WhenRun_ThenEveryEntryIsStoredUnderItsIdAsListed() throws IOException {
        Properties list = readSeededList();

        startupTrigger(environmentWithTheList()).run(new DefaultApplicationArguments());

        assertThat(accounts.all()).hasSameSizeAs(entryNames(list));
        for (String entry : entryNames(list)) {
            AccountId id = AccountId.of(UUID.fromString(list.getProperty(PREFIX + entry + ".id")));
            assertThat(accounts.find(id)).as(entry).hasValueSatisfying(account -> {
                assertThat(account.state()).isEqualTo(new AccountState.Active());
                assertThat(account.roles()).isEqualTo(parseRoles(list.getProperty(PREFIX + entry + ".roles")));
                assertThat(account.email()).contains(EmailAddress.parse(list.getProperty(PREFIX + entry + ".address")));
                assertThat(account.language())
                        .isEqualTo(Language.valueOf(list.getProperty(PREFIX + entry + ".language")));
            });
        }
    }

    @Test
    void GivenTheSharedList_WhenRun_ThenOneServerStepTraceCoversEveryRecord() throws IOException {
        startupTrigger(environmentWithTheList()).run(new DefaultApplicationArguments());

        assertThat(appended.records()).hasSize(listedIds().size()).allSatisfy(record -> {
            assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
            assertThat(record.user()).isEmpty();
            assertThat(record.session()).isEmpty();
            assertThat(record.operation()).isEqualTo(new OperationName(SeedAccountsAtStartup.STEP));
        });
        assertThat(appended.records())
                .extracting(AuditRecord::traceId)
                .containsOnly(appended.records().getFirst().traceId());
    }

    /** The log line and the audit records carry one trace ID, so a start's records can be found from its log. */
    @Test
    void GivenTheSharedList_WhenRun_ThenItsLogLineCarriesTheRecordsTraceAndTheCounts() throws IOException {
        startupTrigger(environmentWithTheList()).run(new DefaultApplicationArguments());

        String recordsTrace = appended.records().getFirst().traceId().value();
        assertThat(logs.events()).singleElement().satisfies(line -> {
            assertThat(line.getMDCPropertyMap()).containsEntry(Problems.TRACE_ID, recordsTrace);
            assertThat(CapturedLogs.keyValues(line))
                    .containsEntry(SeedAccountsAtStartup.STORED, listedIds().size())
                    .containsEntry(SeedAccountsAtStartup.LISTED, listedIds().size());
        });
        assertThat(MDC.get(Problems.TRACE_ID)).isNull();
    }

    /**
     * Spring Boot logs a failed start once the trigger's scope has closed, so the failure itself names
     * the trace ID its refused record holds, and the start's error line can be joined to the record.
     */
    @Test
    void GivenARolelessEntryOnTheList_WhenRun_ThenTheFailureNamesTheTraceOfItsRefusedRecord() {
        MockEnvironment environment =
                environmentWithOneEntry("lone@dispatchflow.test").withProperty(PREFIX + "lone.roles", "");

        Throwable stopped = catchThrowable(() -> startupTrigger(environment).run(new DefaultApplicationArguments()));

        AuditRecord refused = appended.onlyRecord();
        assertThat(refused.outcome()).isEqualTo(AuditOutcome.refused(new NoRoleGiven()));
        assertThat(stopped)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(refused.traceId().value())
                .cause()
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refusal -> assertThat(refusal.error()).isEqualTo(new NoRoleGiven()));
        assertThat(MDC.get(Problems.TRACE_ID)).isNull();
    }

    @Test
    void GivenTheSeedHasRun_WhenItRunsAgain_ThenItStoresNothingMore() throws IOException {
        SeedAccountsAtStartup trigger = startupTrigger(environmentWithTheList());
        trigger.run(new DefaultApplicationArguments());

        trigger.run(new DefaultApplicationArguments());

        assertThat(accounts.all()).hasSameSizeAs(listedIds());
        assertThat(appended.records()).hasSameSizeAs(listedIds());
    }

    /** A good entry sorts first, so the failure shows the whole list is read before any account is stored. */
    @Test
    void GivenAnInvalidAddressAfterAGoodEntry_WhenRun_ThenItFailsNamingTheEntryAndStoresNothing() {
        MockEnvironment environment = environmentWithOneEntry("not-an-address")
                .withProperty(PREFIX + "a-good.id", "0198c3a0-5d1e-7a01-8a00-00000000f002")
                .withProperty(PREFIX + "a-good.roles", "DISPATCHER")
                .withProperty(PREFIX + "a-good.address", "good@dispatchflow.test")
                .withProperty(PREFIX + "a-good.language", "HEBREW");

        assertThatIllegalStateException()
                .isThrownBy(() -> startupTrigger(environment).run(new DefaultApplicationArguments()))
                .withMessageNotContaining("not-an-address")
                .havingCause()
                .isInstanceOf(IllegalStateException.class)
                .withMessageContaining("lone")
                .withMessageContaining(LONE_ID)
                .withMessageNotContaining("not-an-address")
                .havingCause()
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refusal -> assertThat(refusal.error()).isInstanceOf(InvalidEmail.class));
        assertThat(accounts.all()).isEmpty();
    }

    @Test
    void GivenAnUnknownRoleOnTheList_WhenRun_ThenItFailsAndStoresNothing() {
        MockEnvironment environment =
                environmentWithOneEntry("lone@dispatchflow.test").withProperty(PREFIX + "lone.roles", "PILOT");

        assertThatIllegalStateException()
                .isThrownBy(() -> startupTrigger(environment).run(new DefaultApplicationArguments()))
                .havingCause()
                .isInstanceOf(BindException.class);
        assertThat(accounts.all()).isEmpty();
    }

    /** Both profiles that run the trigger import the list, so an empty one means the import was lost. */
    @Test
    void GivenNoListImported_WhenRun_ThenItFails() {
        assertThatIllegalStateException()
                .isThrownBy(() -> startupTrigger(new MockEnvironment()).run(new DefaultApplicationArguments()))
                .havingCause()
                .isInstanceOf(IllegalStateException.class)
                .withMessageContaining(StandInProfiles.SEEDED_ACCOUNTS);
        assertThat(accounts.all()).isEmpty();
    }

    /**
     * The seed is a bean under every profile, as the application layer holds no Spring condition, so
     * only the trigger, which exists under exactly {@code dev} or {@code test}, may reach it: a
     * second caller could seed a production database (ADR-133 guard 1).
     */
    @Test
    void GivenTheProductionCode_WhenItsDependenciesAreRead_ThenOnlyTheStartupTriggerReachesTheSeed() {
        assertThat(ProductionClasses.ALL.contain(ACCESS_CONFIGURATION))
                .as(ACCESS_CONFIGURATION)
                .isTrue();

        onlyTheStartupTriggerReachesTheSeed().check(ProductionClasses.ALL);
    }

    /** The rule's deliberately wrong fixture, so a rule that matches nothing can't pass unseen. */
    @Test
    void GivenAClassOutsideTheTriggerThatReachesTheSeed_WhenTheRuleIsChecked_ThenItIsFlagged() {
        JavaClasses outside = new ClassFileImporter().importClasses(OutsideCaller.class);

        assertThatThrownBy(() -> onlyTheStartupTriggerReachesTheSeed().check(outside))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(OutsideCaller.class.getSimpleName());
    }

    private static ArchRule onlyTheStartupTriggerReachesTheSeed() {
        return noClasses()
                .that()
                .doNotBelongToAnyOf(SeedAccountsAtStartup.class, SeedAccounts.class, SeedAccountsChange.class)
                .and()
                .doNotHaveFullyQualifiedName(ACCESS_CONFIGURATION)
                .should()
                .dependOnClassesThat()
                .belongToAnyOf(SeedAccounts.class, SeedAccountsChange.class);
    }

    /** A class that reaches the seed from outside the trigger, which the rule must flag. */
    private static final class OutsideCaller {

        private final SeedAccounts seedAccounts;

        private OutsideCaller(SeedAccounts seedAccounts) {
            this.seedAccounts = seedAccounts;
        }

        private SeedAccounts seedAccounts() {
            return seedAccounts;
        }
    }

    @Test
    void GivenAnEntryMissingItsLanguage_WhenRun_ThenItFailsAndStoresNothing() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty(PREFIX + "lone.id", "0198c3a0-5d1e-7a01-8a00-00000000f001")
                .withProperty(PREFIX + "lone.roles", "DRIVER")
                .withProperty(PREFIX + "lone.address", "lone@dispatchflow.test");

        assertThatIllegalStateException()
                .isThrownBy(() -> startupTrigger(environment).run(new DefaultApplicationArguments()))
                .havingCause()
                .isInstanceOf(BindException.class);
        assertThat(accounts.all()).isEmpty();
    }

    private void startWithProfiles(String profiles, Consumer<AssertableApplicationContext> check) {
        runner.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            assertThat(context).hasNotFailed();
            check.accept(context);
            for (ApplicationRunner started :
                    context.getBeansOfType(ApplicationRunner.class).values()) {
                started.run(new DefaultApplicationArguments());
            }
        });
    }

    private SeedAccounts seedAccountsUseCase() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        return new SeedAccounts(new SeedAccountsChange(accounts, clock, auditLog), auditLog, clock);
    }

    private SeedAccountsAtStartup startupTrigger(Environment environment) {
        return new SeedAccountsAtStartup(seedAccountsUseCase(), environment);
    }

    /** The list alone, with no system property or variable a developer exported, which could bind as an entry. */
    private static MockEnvironment environmentWithTheList() throws IOException {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new ResourcePropertySource("classpath:" + LIST.substring(1)));
        return environment;
    }

    private static MockEnvironment environmentWithOneEntry(String address) {
        return new MockEnvironment()
                .withProperty(PREFIX + "lone.id", LONE_ID)
                .withProperty(PREFIX + "lone.roles", "DRIVER")
                .withProperty(PREFIX + "lone.address", address)
                .withProperty(PREFIX + "lone.language", "HEBREW");
    }

    private static Properties readSeededList() throws IOException {
        Properties list = new Properties();
        try (InputStream in = SeedAccountsAtStartupTest.class.getResourceAsStream(LIST)) {
            list.load(in);
        }
        return list;
    }

    private static Set<String> entryNames(Properties list) {
        return list.stringPropertyNames().stream()
                .map(key -> key.substring(PREFIX.length(), key.lastIndexOf('.')))
                .collect(Collectors.toSet());
    }

    private static Set<AccountId> listedIds() {
        try {
            Properties list = readSeededList();
            return entryNames(list).stream()
                    .map(entry -> AccountId.of(UUID.fromString(list.getProperty(PREFIX + entry + ".id"))))
                    .collect(Collectors.toSet());
        } catch (IOException unreadable) {
            throw new IllegalStateException("The seeded list can't be read", unreadable);
        }
    }

    private static RoleSet parseRoles(String listed) {
        return RoleSet.of(Arrays.stream(listed.split(","))
                .map(String::strip)
                .map(Role::valueOf)
                .toList());
    }
}
