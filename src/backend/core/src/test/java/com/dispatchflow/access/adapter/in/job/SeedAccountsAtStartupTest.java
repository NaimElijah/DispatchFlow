package com.dispatchflow.access.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.access.application.port.out.InMemoryUserAccountRepository;
import com.dispatchflow.access.application.service.account.SeedAccounts;
import com.dispatchflow.access.application.service.account.SeedAccountsChange;
import com.dispatchflow.access.domain.AccessError.InvalidEmail;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.web.security.ProcessEnvironment;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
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

    private final InMemoryUserAccountRepository accounts = new InMemoryUserAccountRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            // The real profile files, so each profile imports the list as it does at startup.
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withBean(SeedAccounts.class, this::seedAccounts)
            .withUserConfiguration(SeedAccountsAtStartup.class);

    @Test
    void GivenNoProfile_WhenTheCoreStarts_ThenNoAccountIsSeeded() {
        startedUnder("", context -> assertThat(context).doesNotHaveBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).isEmpty();
    }

    /** A deployment's own profile, and each mix of profiles that imports the list beside another. */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"prod", "dev,prod", "test,prod", "test,dev", "dev,e2e"})
    void GivenAnotherMixOfProfiles_WhenTheCoreStarts_ThenNoAccountIsSeeded(String profiles) {
        startedUnder(profiles, context -> assertThat(context).doesNotHaveBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).isEmpty();
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {StandInProfiles.DEV, StandInProfiles.TEST})
    void GivenExactlyDevOrExactlyTest_WhenTheCoreStarts_ThenEveryListedAccountIsSeeded(String profile) {
        startedUnder(profile, context -> assertThat(context).hasSingleBean(SeedAccountsAtStartup.class));

        assertThat(accounts.all()).extracting(UserAccount::id).containsExactlyInAnyOrderElementsOf(listedIds());
    }

    @Test
    void GivenTheSharedList_WhenRun_ThenEveryEntryIsStoredUnderItsIdAsListed() throws IOException {
        Properties list = list();

        trigger(environmentWithTheList()).run(new DefaultApplicationArguments());

        assertThat(accounts.all()).hasSameSizeAs(entries(list));
        for (String entry : entries(list)) {
            AccountId id = AccountId.of(UUID.fromString(list.getProperty(PREFIX + entry + ".id")));
            assertThat(accounts.get(id)).as(entry).hasValueSatisfying(account -> {
                assertThat(account.state()).isEqualTo(new AccountState.Active());
                assertThat(account.roles()).isEqualTo(roles(list.getProperty(PREFIX + entry + ".roles")));
                assertThat(account.email()).contains(EmailAddress.parse(list.getProperty(PREFIX + entry + ".address")));
                assertThat(account.language())
                        .isEqualTo(Language.valueOf(list.getProperty(PREFIX + entry + ".language")));
            });
        }
    }

    @Test
    void GivenTheSharedList_WhenRun_ThenOneServerStepTraceCoversEveryRecord() throws IOException {
        trigger(environmentWithTheList()).run(new DefaultApplicationArguments());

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

    @Test
    void GivenTheSeedHasRun_WhenItRunsAgain_ThenItStoresNothingMore() throws IOException {
        SeedAccountsAtStartup trigger = trigger(environmentWithTheList());
        trigger.run(new DefaultApplicationArguments());

        trigger.run(new DefaultApplicationArguments());

        assertThat(accounts.all()).hasSameSizeAs(listedIds());
        assertThat(appended.records()).hasSameSizeAs(listedIds());
    }

    @Test
    void GivenAnInvalidAddressOnTheList_WhenRun_ThenItFailsAndStoresNothing() {
        MockEnvironment environment = oneEntry("not-an-address");

        assertThatThrownBy(() -> trigger(environment).run(new DefaultApplicationArguments()))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refusal -> assertThat(refusal.error()).isInstanceOf(InvalidEmail.class));
        assertThat(accounts.all()).isEmpty();
    }

    @Test
    void GivenAnEntryMissingItsLanguage_WhenRun_ThenItFailsAndStoresNothing() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty(PREFIX + "lone.id", "0198c3a0-5d1e-7a01-8a00-00000000f001")
                .withProperty(PREFIX + "lone.roles", "DRIVER")
                .withProperty(PREFIX + "lone.address", "lone@dispatchflow.test");

        assertThatThrownBy(() -> trigger(environment).run(new DefaultApplicationArguments()))
                .isInstanceOf(BindException.class);
        assertThat(accounts.all()).isEmpty();
    }

    private void startedUnder(String profiles, Consumer<AssertableApplicationContext> check) {
        runner.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            assertThat(context).hasNotFailed();
            check.accept(context);
            for (ApplicationRunner started :
                    context.getBeansOfType(ApplicationRunner.class).values()) {
                started.run(new DefaultApplicationArguments());
            }
        });
    }

    private SeedAccounts seedAccounts() {
        AuditLogService auditLog = new AuditLogService(appended);
        return new SeedAccounts(new SeedAccountsChange(accounts, new FixedClock(NOW, TODAY), auditLog));
    }

    private SeedAccountsAtStartup trigger(Environment environment) {
        return new SeedAccountsAtStartup(seedAccounts(), environment);
    }

    private static StandardEnvironment environmentWithTheList() throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new ResourcePropertySource("classpath:" + LIST.substring(1)));
        return environment;
    }

    private static MockEnvironment oneEntry(String address) {
        return new MockEnvironment()
                .withProperty(PREFIX + "lone.id", "0198c3a0-5d1e-7a01-8a00-00000000f001")
                .withProperty(PREFIX + "lone.roles", "DRIVER")
                .withProperty(PREFIX + "lone.address", address)
                .withProperty(PREFIX + "lone.language", "HEBREW");
    }

    private static Properties list() throws IOException {
        Properties list = new Properties();
        try (InputStream in = SeedAccountsAtStartupTest.class.getResourceAsStream(LIST)) {
            list.load(in);
        }
        return list;
    }

    private static Set<String> entries(Properties list) {
        return list.stringPropertyNames().stream()
                .map(key -> key.substring(PREFIX.length(), key.lastIndexOf('.')))
                .collect(Collectors.toSet());
    }

    private static Set<AccountId> listedIds() {
        try {
            Properties list = list();
            return entries(list).stream()
                    .map(entry -> AccountId.of(UUID.fromString(list.getProperty(PREFIX + entry + ".id"))))
                    .collect(Collectors.toSet());
        } catch (IOException unreadable) {
            throw new IllegalStateException("The seeded list can't be read", unreadable);
        }
    }

    private static RoleSet roles(String listed) {
        return RoleSet.of(Arrays.stream(listed.split(","))
                .map(String::strip)
                .map(Role::valueOf)
                .toList());
    }
}
