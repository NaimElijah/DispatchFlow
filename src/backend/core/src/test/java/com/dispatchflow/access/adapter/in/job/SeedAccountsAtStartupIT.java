package com.dispatchflow.access.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DispatchFlowApplication;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.StandInProfiles;
import com.dispatchflow.TestcontainersConfiguration;
import com.dispatchflow.Transactions;
import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The seed as the core runs it at startup under the {@code test} profile, against PostgreSQL
 * (ADR-133). The shared context started before these tests, so the seed has already run once on its
 * database; a test that runs it again proves a second start, and one that changes a seeded account
 * does so in a transaction it rolls back, since other tests read those accounts. The profile only
 * names the list's importer: {@code dev} imports the same list and runs the same trigger.
 */
@IntegrationTest
class SeedAccountsAtStartupIT {

    private static final String LIST = "/seeded-accounts.properties";
    private static final String PREFIX = StandInProfiles.SEEDED_ACCOUNTS + ".";
    private static final Map<AccountId, Set<Role>> LISTED = readListedRoles();
    private static final Instant ROLE_REMOVED = Instant.parse("2031-03-10T08:00:00Z");

    @Autowired
    private SeedAccountsAtStartup trigger;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    /**
     * It reads the seeded accounts by their IDs, never every holder of a role: other tests keep
     * accounts of every role in the shared database, a deliberately damaged one among them.
     */
    @Test
    void GivenTheTestProfile_WhenSeeded_ThenEachRoleHasAnAccount() {
        List<UserAccount> seeded = transactions.inTransaction(() -> accounts.listByIds(LISTED.keySet()));

        assertThat(seeded).hasSize(LISTED.size());
        for (Role role : Role.values()) {
            Set<AccountId> listed = listedAccountsWithRole(role);

            assertThat(listed).as(role.name()).isNotEmpty();
            assertThat(seeded)
                    .as(role.name())
                    .filteredOn(account -> account.state() instanceof AccountState.Active)
                    .filteredOn(account -> account.roles().contains(role))
                    .extracting(UserAccount::id)
                    .containsAll(listed);
        }
    }

    @Test
    void GivenTheSharedList_WhenSeeded_ThenAtLeastFiveActiveDriverAccountsExist() {
        Set<AccountId> drivers = listedAccountsWithRole(Role.DRIVER);

        List<UserAccount> stored = transactions.inTransaction(() -> accounts.listByIds(drivers));

        assertThat(drivers).hasSizeGreaterThanOrEqualTo(5);
        assertThat(stored).hasSameSizeAs(drivers).allSatisfy(driver -> {
            assertThat(driver.state()).isEqualTo(new AccountState.Active());
            assertThat(driver.roles().contains(Role.DRIVER)).isTrue();
        });
    }

    @Test
    void GivenTheTestProfile_WhenSeeded_ThenEachStoredAccountHasAnAuditRecord() {
        for (AccountId seeded : LISTED.keySet()) {
            assertThat(countSeedRecordsNaming(seeded))
                    .as(seeded.value().toString())
                    .isOne();
        }
    }

    @Test
    void GivenTheSeedHasRun_WhenItRunsAgainOnTheSameDatabase_ThenItStoresNoDuplicateAndNoRecord() {
        long accountsBefore = countStoredSeededAccounts();
        long recordsBefore = countSeedRecords();

        trigger.run(new DefaultApplicationArguments());

        assertThat(countStoredSeededAccounts()).isEqualTo(accountsBefore).isEqualTo(LISTED.size());
        assertThat(countSeedRecords()).isEqualTo(recordsBefore);
    }

    @Test
    void GivenASeededAccountWhoseRolesChanged_WhenTheSeedRunsAgain_ThenTheChangeStands() {
        AccountId driver = listedAccountsWithRole(Role.DRIVER).iterator().next();

        transactions.inRolledBackTransaction(() -> {
            UserAccount retired = accounts.find(driver).orElseThrow();
            retired.removeDriverRole(ROLE_REMOVED);
            accounts.save(retired);

            trigger.run(new DefaultApplicationArguments());

            assertThat(accounts.find(driver).orElseThrow().roles().contains(Role.DRIVER))
                    .isFalse();
        });
        assertThat(transactions.inTransaction(
                        () -> accounts.find(driver).orElseThrow().roles().contains(Role.DRIVER)))
                .isTrue();
    }

    /**
     * A real start of the core with the list imported beside another profile (ADR-133 guard 1). It
     * starts lazily, so only the beans that must exist at startup are made, the guards among them:
     * the one that fails is {@code web.security}'s guard, not a port whose only adapter is still a
     * stand-in, which would fail first in an eager start. It fails while the context starts, so no
     * runner, the seed's included, ever runs.
     */
    @Test
    void GivenAnotherProfileWithTheSeedOn_WhenTheCoreStarts_ThenItRefusesToBoot() {
        SpringApplicationBuilder core = new SpringApplicationBuilder(
                        DispatchFlowApplication.class, TestcontainersConfiguration.class)
                .profiles(StandInProfiles.TEST, StandInProfiles.DEV)
                .initializers(ProcessEnvironment.empty())
                .lazyInitialization(true)
                .properties("server.port=0");

        assertThatThrownBy(core::run)
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("The stand-ins' configuration is set, but the active profiles are [test, dev]");
    }

    private long countStoredSeededAccounts() {
        return jdbc.sql("SELECT count(*) FROM access.user_account WHERE id IN (:ids)")
                .param("ids", toUuids(LISTED.keySet()))
                .query(Long.class)
                .single();
    }

    private long countSeedRecords() {
        return jdbc.sql("SELECT count(*) FROM audit.audit_record WHERE operation = :step")
                .param("step", SeedAccountsAtStartup.STEP)
                .query(Long.class)
                .single();
    }

    /** The seed's records naming an account, written by a server step: no user and no session. */
    private long countSeedRecordsNaming(AccountId account) {
        return jdbc.sql("""
                        SELECT count(*)
                        FROM audit.audit_record stored
                        JOIN audit.audit_record_named_record named ON named.audit_record_id = stored.id
                        WHERE stored.operation = :step
                          AND stored.account IS NULL AND stored.session IS NULL
                          AND named.kind = 'ACCOUNT' AND named.record_id = :account
                        """)
                .param("step", SeedAccountsAtStartup.STEP)
                .param("account", account.value())
                .query(Long.class)
                .single();
    }

    private static Set<AccountId> listedAccountsWithRole(Role role) {
        return LISTED.entrySet().stream()
                .filter(entry -> entry.getValue().contains(role))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private static List<UUID> toUuids(Set<AccountId> accounts) {
        return accounts.stream().map(AccountId::value).toList();
    }

    /** Each entry's ID and roles, read from the list itself, never from a copy. */
    private static Map<AccountId, Set<Role>> readListedRoles() {
        Properties list = new Properties();
        try (InputStream in = SeedAccountsAtStartupIT.class.getResourceAsStream(LIST)) {
            list.load(in);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        return list.stringPropertyNames().stream()
                .filter(key -> key.endsWith(".id"))
                .map(key -> key.substring(PREFIX.length(), key.length() - ".id".length()))
                .collect(Collectors.toMap(
                        entry -> AccountId.of(UUID.fromString(list.getProperty(PREFIX + entry + ".id"))),
                        entry -> Arrays.stream(list.getProperty(PREFIX + entry + ".roles")
                                        .split(","))
                                .map(String::strip)
                                .map(Role::valueOf)
                                .collect(Collectors.toSet())));
    }
}
