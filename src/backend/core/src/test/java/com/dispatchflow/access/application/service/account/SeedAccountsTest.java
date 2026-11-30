package com.dispatchflow.access.application.service.account;

import static com.dispatchflow.access.domain.account.AccountBuilder.anAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.dispatchflow.access.application.port.out.InMemoryUserAccountRepository;
import com.dispatchflow.access.application.service.account.SeedAccounts.Entry;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.audit.domain.TraceId;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The seed of the shared list's accounts, against an in-memory fake of the accounts and the real
 * audit log over an in-memory store (ADR-133): it stores each entry's account with a server step's
 * audit record, only adds, and stops on a list that is wrong.
 */
class SeedAccountsTest {

    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final String STEP = "seedAccounts";
    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final CallContext CALL = CallContext.serverStep(STEP, TRACE);
    private static final Instant DEACTIVATED = Instant.parse("2027-01-04T08:00:00Z");

    private static final Entry ADMIN = entry(1, "admin@dispatchflow.test", Language.HEBREW, Role.ADMIN);
    private static final Entry DRIVER = entry(2, "driver-1@dispatchflow.test", Language.ENGLISH, Role.DRIVER);

    private final InMemoryUserAccountRepository accounts = new InMemoryUserAccountRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private SeedAccounts seedAccounts() {
        AuditLogService auditLog = new AuditLogService(appended);
        return new SeedAccounts(new SeedAccountsChange(accounts, new FixedClock(NOW, TODAY), auditLog));
    }

    @Test
    void GivenTheListedEntries_WhenSeeded_ThenEachIsStoredActiveWithItsRolesAddressAndLanguage() {
        List<AccountId> stored = seedAccounts().seed(List.of(ADMIN, DRIVER), CALL);

        assertThat(stored).containsExactly(ADMIN.id(), DRIVER.id());
        assertStoredAsListed(ADMIN);
        assertStoredAsListed(DRIVER);
    }

    @Test
    void GivenTheListedEntries_WhenSeeded_ThenEachStoredAccountHasAServerStepAuditRecord() {
        seedAccounts().seed(List.of(ADMIN, DRIVER), CALL);

        assertThat(appended.records())
                .satisfiesExactly(
                        record -> assertServerStepRecord(record, ADMIN),
                        record -> assertServerStepRecord(record, DRIVER));
    }

    @Test
    void GivenAnEntryAlreadyStored_WhenSeeded_ThenItIsSkippedAndGetsNoRecord() {
        seedAccounts().seed(List.of(ADMIN), CALL);
        UserAccount first = accounts.get(ADMIN.id()).orElseThrow();
        Version firstVersion = first.version();

        List<AccountId> stored = seedAccounts().seed(List.of(ADMIN, DRIVER), CALL);

        assertThat(stored).containsExactly(DRIVER.id());
        assertThat(accounts.get(ADMIN.id())).containsSame(first);
        assertThat(first.version()).isEqualTo(firstVersion);
        assertThat(appended.records())
                .extracting(AuditRecord::records)
                .containsExactly(List.of(NamedRecord.of(ADMIN.id())), List.of(NamedRecord.of(DRIVER.id())));
    }

    @Test
    void GivenASeededAccountWhoseRolesChanged_WhenSeededAgain_ThenTheChangeStands() {
        UserAccount demoted = anAccount()
                .withId(DRIVER.id())
                .withEmail(DRIVER.address())
                .withRoles(Role.DISPATCHER)
                .build();
        UserAccount deactivated = anAccount()
                .withId(ADMIN.id())
                .withEmail(ADMIN.address())
                .withRoles(Role.ADMIN)
                .withState(new AccountState.Deactivated(DEACTIVATED))
                .build();
        accounts.holding(demoted, deactivated);

        List<AccountId> stored = seedAccounts().seed(List.of(ADMIN, DRIVER), CALL);

        assertThat(stored).isEmpty();
        assertThat(accounts.get(DRIVER.id())).containsSame(demoted);
        assertThat(demoted.roles()).isEqualTo(RoleSet.of(Role.DISPATCHER));
        assertThat(accounts.get(ADMIN.id())).containsSame(deactivated);
        assertThat(deactivated.state()).isEqualTo(new AccountState.Deactivated(DEACTIVATED));
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenAnEntryWhoseAddressAnotherAccountHolds_WhenSeeded_ThenItFailsNamingBothIds() {
        AccountId other = id(9);
        accounts.holding(anAccount()
                .withId(other)
                .withEmail(DRIVER.address())
                .withRoles(Role.DRIVER)
                .build());

        assertThatIllegalStateException()
                .isThrownBy(() -> seedAccounts().seed(List.of(DRIVER), CALL))
                .withMessageContaining(DRIVER.id().value().toString())
                .withMessageContaining(other.value().toString())
                .withMessageNotContaining(DRIVER.address().value());
        assertThat(accounts.get(DRIVER.id())).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenTwoEntriesWithOneId_WhenSeeded_ThenItFailsBeforeStoringAny() {
        Entry sameId = new Entry(
                ADMIN.id(), RoleSet.of(Role.DRIVER), EmailAddress.parse("other@dispatchflow.test"), Language.HEBREW);

        assertThatIllegalStateException()
                .isThrownBy(() -> seedAccounts().seed(List.of(DRIVER, ADMIN, sameId), CALL))
                .withMessageContaining(ADMIN.id().value().toString());
        assertThat(accounts.all()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenTwoEntriesWithOneAddress_WhenSeeded_ThenItFailsBeforeStoringAny() {
        Entry sameAddress = new Entry(id(3), RoleSet.of(Role.DRIVER), ADMIN.address(), Language.HEBREW);

        assertThatIllegalStateException()
                .isThrownBy(() -> seedAccounts().seed(List.of(DRIVER, ADMIN, sameAddress), CALL))
                .withMessageNotContaining(ADMIN.address().value());
        assertThat(accounts.all()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenNoEntries_WhenSeeded_ThenNothingIsStored() {
        assertThat(seedAccounts().seed(List.of(), CALL)).isEmpty();
        assertThat(accounts.all()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenAnEntry_WhenPrinted_ThenItsAddressIsRedacted() {
        assertThat(ADMIN).hasToString("Entry[redacted]");
    }

    private void assertStoredAsListed(Entry entry) {
        assertThat(accounts.get(entry.id())).hasValueSatisfying(account -> {
            assertThat(account.state()).isEqualTo(new AccountState.Active());
            assertThat(account.roles()).isEqualTo(entry.roles());
            assertThat(account.email()).contains(entry.address());
            assertThat(account.language()).isEqualTo(entry.language());
            assertThat(account.passwordHash()).isEmpty();
        });
    }

    private static void assertServerStepRecord(AuditRecord record, Entry entry) {
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).containsExactly(NamedRecord.of(entry.id()));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).isEmpty();
        assertThat(record.session()).isEmpty();
        assertThat(record.app()).isEmpty();
        assertThat(record.operation()).isEqualTo(new OperationName(STEP));
        assertThat(record.traceId()).isEqualTo(new TraceId(TRACE));
    }

    private static Entry entry(int n, String address, Language language, Role... roles) {
        return new Entry(id(n), RoleSet.of(roles), EmailAddress.parse(address), language);
    }

    private static AccountId id(int n) {
        return AccountId.of(new UUID(0x0198c3a0_5d1e_7a01L, 0x8a00_0000_0000_f000L | n));
    }
}
