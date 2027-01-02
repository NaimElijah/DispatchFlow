package com.dispatchflow.access.adapter.out.persistence;

import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.RecordedEvents;
import com.dispatchflow.Transactions;
import com.dispatchflow.access.application.port.out.AccountAddress;
import com.dispatchflow.access.application.port.out.AdminNotice;
import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.AccessError.EmailInUse;
import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.account.AccountDescription;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.ActiveAdmins;
import com.dispatchflow.access.domain.account.CredentialLinkId;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.EmailHolder;
import com.dispatchflow.access.domain.account.LinkPurpose;
import com.dispatchflow.access.domain.account.PasswordHash;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.access.events.SessionsRevoked;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.StoredLists;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * {@link UserAccountRepository} against a real PostgreSQL (ADR-126, ADR-127): what an account
 * stores and loads as, its version, the unique email, the lookups, the active Admins and their
 * lock, and the stored states the load check refuses.
 *
 * <p>The database is shared, this class never empties it, and some lookups read every account. So
 * test {@code n} keys its own accounts ({@code accountId(n)}, {@code accountId(100 + n)}, …), each
 * with its own address, and the tests that read every account keep to their own. A test that
 * damages a row puts it back or removes its account once it has asserted, so no damaged row meets
 * another test's read of every holder of a role. Link {@code m} of account
 * {@code n} is {@code linkId(n, m)}. Each getter is read outside the transaction that loaded the
 * account, which shows the account was loaded whole.
 */
@IntegrationTest
class UserAccountPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_6163_6301L;
    private static final Instant T = Instant.parse("2031-03-10T08:00:00Z");
    private static final AccountId OTHER_ADMIN = AccountId.of(new UUID(KEY_PREFIX + 2, 1));
    private static final ActiveAdmins NO_ADMINS = ActiveAdmins.readUnderLock(List.of());
    private static final Duration A_YEAR_AND_A_DAY = Duration.ofDays(367);
    /** PostgreSQL's SQL state for a statement its lock timeout cancelled. */
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    @Autowired
    private UserAccountRepository repository;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private RecordedEvents events;

    // --- round trips (ADR-127 decision 1)

    /** The states an account stores and loads in, reached through commands. */
    enum Scenario {
        WITH_PASSWORD,
        NO_ROLE,
        EVERY_ROLE,
        NO_PASSWORD,
        TERMS_ACCEPTED,
        EMAIL_SET_BY_ANOTHER,
        DEACTIVATED_EMAIL_SET_BY_ANOTHER,
        LINKS_IN_EVERY_STATUS,
        DEACTIVATED,
        ANONYMIZED
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void GivenAnAccount_WhenAddedAndLoadedInAnotherTransaction_ThenEveryPartComesBackAsAdded(Scenario scenario) {
        int n = 1 + scenario.ordinal();
        UserAccount added = transactions.inTransaction(() -> {
            UserAccount account = switch (scenario) {
                case WITH_PASSWORD -> accountWithPassword(n);
                case NO_ROLE -> {
                    UserAccount driver = openedAccount(n, Role.DRIVER);
                    driver.removeDriverRole(minutesAfterT(1));
                    yield driver;
                }
                case EVERY_ROLE -> openedAccount(n, Role.ADMIN, Role.DISPATCHER, Role.DRIVER);
                case NO_PASSWORD -> openedAccount(n, Role.DISPATCHER);
                case TERMS_ACCEPTED -> {
                    UserAccount accepted = accountWithPassword(n);
                    accepted.changeLanguage(Language.ENGLISH);
                    accepted.acceptTerms(minutesAfterT(2));
                    yield accepted;
                }
                case EMAIL_SET_BY_ANOTHER -> accountWithEmailSetByAnother(n);
                case DEACTIVATED_EMAIL_SET_BY_ANOTHER -> {
                    UserAccount moved = accountWithEmailSetByAnother(n);
                    moved.deactivate(NO_ADMINS, minutesAfterT(10));
                    yield moved;
                }
                case LINKS_IN_EVERY_STATUS -> accountWithLinksInEveryStatus(n);
                case DEACTIVATED -> deactivatedAccount(n);
                case ANONYMIZED -> anonymizedAccount(n);
            };
            repository.add(account);
            return account;
        });

        UserAccount loaded =
                transactions.inTransaction(() -> repository.find(accountId(n)).orElseThrow());

        assertThat(AccountDescription.of(loaded)).isEqualTo(AccountDescription.of(added));
        assertThat(loaded.id()).isEqualTo(accountId(n));
        assertThat(loaded.email()).isEqualTo(added.email());
        assertThat(loaded.roles()).isEqualTo(added.roles());
        assertThat(loaded.passwordHash()).isEqualTo(added.passwordHash());
        assertThat(loaded.state()).isEqualTo(added.state());
        assertThat(loaded.language()).isEqualTo(added.language());
        assertThat(loaded.generation()).isEqualTo(added.generation());
        assertThat(loaded.version()).isEqualTo(Version.of(0));
        assertThat(loaded.pendingEvents()).isEmpty();
    }

    @Test
    void GivenNoAccountWithAnId_WhenItIsLoaded_ThenThereIsNone() {
        assertThat(transactions.inTransaction(() -> repository.find(accountId(11))))
                .isEmpty();
    }

    // --- versions and conflicts

    @Test
    void GivenAnAddedAccount_WhenALinkIsSentAndThenItsSessionsEnded_ThenTheVersionIsZeroThenOneThenTwo() {
        int n = 12;
        transactions.inTransaction(() -> repository.add(accountWithPassword(n)));
        long added = storedVersion(n);

        transactions.inTransaction(() -> {
            UserAccount account = repository.find(accountId(n)).orElseThrow();
            account.issueLink(new LinkPurpose.Recovery(), linkId(n, 1), tokenHash(n, 1), minutesAfterT(5));
            repository.save(account);
        });
        long linked = storedVersion(n);
        // Voiding the link changes a child row and the generation.
        transactions.inTransaction(() -> {
            UserAccount account = repository.find(accountId(n)).orElseThrow();
            account.endEverySession(minutesAfterT(6));
            repository.save(account);
        });

        assertThat(List.of(added, linked, storedVersion(n))).containsExactly(0L, 1L, 2L);
    }

    @Test
    void
            GivenAnAccountAddedWithAPassword_WhenItsSessionsAreEndedAndItIsSaved_ThenEachSessionsRevokedIsCommittedAtItsVersion() {
        int n = 27;
        transactions.inTransaction(() -> repository.add(accountWithPassword(n)));

        transactions.inTransaction(() -> {
            UserAccount account = repository.find(accountId(n)).orElseThrow();
            account.endEverySession(minutesAfterT(6));
            repository.save(account);
        });

        assertThat(events.committed())
                .filteredOn(event -> event instanceof SessionsRevoked revoked
                        && revoked.account().equals(accountId(n)))
                .extracting(event -> event.eventId().version())
                .containsExactly(Version.of(0), Version.of(1));
    }

    @Test
    void GivenTwoTransactionsOnOneAccount_WhenTheLaterOneSaves_ThenStaleVersionAndTheFirstChangeStands() {
        int n = 13;
        transactions.inTransaction(() -> repository.add(accountWithPassword(n)));

        assertThatThrownBy(() -> transactions.inTransaction(() -> {
                    UserAccount mine = repository.find(accountId(n)).orElseThrow();
                    transactions.inANewTransaction(() -> {
                        UserAccount theirs = repository.find(accountId(n)).orElseThrow();
                        theirs.changeLanguage(Language.ENGLISH);
                        repository.save(theirs);
                    });
                    mine.acceptTerms(minutesAfterT(5));
                    repository.save(mine);
                }))
                .isInstanceOfSatisfying(StaleVersion.class, stale -> {
                    assertThat(stale.kind()).isEqualTo("UserAccount");
                    assertThat(stale.id()).isEqualTo(accountId(n).value());
                });

        UserAccount stored =
                transactions.inTransaction(() -> repository.find(accountId(n)).orElseThrow());
        assertThat(stored.version()).isEqualTo(Version.of(1));
        assertThat(stored.language()).isEqualTo(Language.ENGLISH);
        assertThat(stored.termsAcceptedAt()).isEmpty();
    }

    // --- the unique email (BR-45)

    @Test
    void GivenAnAccountHoldingAnAddress_WhenAnotherAccountWithItIsAdded_ThenEmailInUse() {
        int n = 14;
        transactions.inTransaction(() -> repository.add(openedAccount(n, Role.DISPATCHER)));
        // Opened as if no account held the address: another request took it after findEmailHolder
        // read.
        UserAccount late = UserAccount.open(
                accountId(100 + n), email(n), RoleSet.of(Role.DRIVER), Language.HEBREW, EmailHolder.nobody(email(n)));

        assertRefused(() -> transactions.inTransaction(() -> repository.add(late)), new EmailInUse());
        assertThat(transactions.inTransaction(() -> repository.find(accountId(100 + n))))
                .isEmpty();
    }

    @Test
    void GivenAnAccountHoldingAnAddress_WhenAnotherConfirmsItAndIsSaved_ThenEmailInUse() {
        int n = 15;
        transactions.inTransaction(() -> {
            repository.add(openedAccount(n, Role.DISPATCHER));
            UserAccount mover = openedAccount(100 + n, Role.DISPATCHER);
            mover.issueLink(
                    new LinkPurpose.EmailChange(email(n), accountId(100 + n)),
                    linkId(n, 1),
                    tokenHash(n, 1),
                    minutesAfterT(1));
            repository.add(mover);
        });

        assertRefused(
                () -> transactions.inTransaction(() -> {
                    UserAccount mover = repository.find(accountId(100 + n)).orElseThrow();
                    mover.confirmEmailByLink(tokenHash(n, 1), EmailHolder.nobody(email(n)), minutesAfterT(2));
                    repository.save(mover);
                }),
                new EmailInUse());
        assertThat(transactions.inTransaction(
                        () -> repository.find(accountId(100 + n)).orElseThrow().email()))
                .contains(email(100 + n));
    }

    // --- lookups

    @Test
    void GivenActiveDeactivatedAndUnknownAccounts_WhenTheirActiveGenerationIsRead_ThenOnlyTheActiveOneHasOne() {
        int n = 16;
        transactions.inTransaction(() -> {
            repository.add(accountWithPassword(n));
            repository.add(deactivatedAccount(100 + n));
        });

        assertThat(transactions.inTransaction(() -> repository.findActiveGeneration(accountId(n))))
                .contains(AccountGeneration.of(1));
        assertThat(transactions.inTransaction(() -> repository.findActiveGeneration(accountId(100 + n))))
                .isEmpty();
        assertThat(transactions.inTransaction(() -> repository.findActiveGeneration(accountId(200 + n))))
                .isEmpty();
    }

    @Test
    void GivenAnAccountWithAnAddress_WhenFoundByItAndAskedWhoHoldsIt_ThenBothAnswerThatAccount() {
        int n = 17;
        transactions.inTransaction(() -> repository.add(accountWithLinksInEveryStatus(n)));

        UserAccount found = transactions.inTransaction(
                () -> repository.findByEmail(email(n)).orElseThrow());

        assertThat(found.id()).isEqualTo(accountId(n));
        assertThat(found.roles()).isEqualTo(RoleSet.of(Role.DISPATCHER));
        assertThat(found.links()).hasSize(4);
        assertThat(transactions.inTransaction(() -> repository.findEmailHolder(email(n))))
                .isEqualTo(EmailHolder.heldBy(email(n), accountId(n)));
    }

    @Test
    void GivenAnAddressNoAccountHolds_WhenFoundByItAndAskedWhoHoldsIt_ThenNoAccountAndNobody() {
        int n = 18;

        assertThat(transactions.inTransaction(() -> repository.findByEmail(email(n))))
                .isEmpty();
        assertThat(transactions.inTransaction(() -> repository.findEmailHolder(email(n))))
                .isEqualTo(EmailHolder.nobody(email(n)));
    }

    @Test
    void GivenAnAnonymizedAccount_WhenItsFormerAddressIsLookedUp_ThenNoAccountHoldsIt() {
        int n = 19;
        transactions.inTransaction(() -> repository.add(anonymizedAccount(n)));

        assertThat(transactions.inTransaction(() -> repository.findByEmail(email(n))))
                .isEmpty();
        assertThat(transactions.inTransaction(() -> repository.findEmailHolder(email(n))))
                .isEqualTo(EmailHolder.nobody(email(n)));
    }

    @Test
    void GivenAnAccountsLinks_WhenFoundByAnyLinksHash_ThenThatAccountWholeAndNoneForAnUnknownHash() {
        int n = 20;
        transactions.inTransaction(() -> repository.add(accountWithLinksInEveryStatus(n)));

        // Link 1 is spent, 2 voided, 3 and 4 open.
        for (int m = 1; m <= 4; m++) {
            int linkNumber = m;
            UserAccount found = transactions.inTransaction(
                    () -> repository.findByLink(tokenHash(n, linkNumber)).orElseThrow());
            assertThat(found.id()).isEqualTo(accountId(n));
            assertThat(found.roles()).isEqualTo(RoleSet.of(Role.DISPATCHER));
        }
        assertThat(transactions.inTransaction(() -> repository.findByLink(tokenHash(n, 9))))
                .isEmpty();
    }

    @Test
    void GivenAccountsDeactivatedAroundACutoff_WhenTheDueOnesAreListed_ThenThoseAtOrBeforeItNotAnonymized() {
        int n = 21;
        Instant cutoff = minutesAfterT(100);
        transactions.inTransaction(() -> {
            repository.add(accountDeactivatedAt(n, cutoff.minusSeconds(1)));
            repository.add(accountDeactivatedAt(100 + n, cutoff));
            repository.add(accountDeactivatedAt(200 + n, cutoff.plusSeconds(1)));
            repository.add(accountWithPassword(300 + n));
            repository.add(anonymizedAccount(400 + n));
        });
        Set<AccountId> ours =
                Set.of(accountId(n), accountId(100 + n), accountId(200 + n), accountId(300 + n), accountId(400 + n));

        List<AccountId> due = transactions.inTransaction(() -> repository.listIdsDeactivatedUpTo(cutoff));

        assertThat(due).filteredOn(ours::contains).containsExactlyInAnyOrder(accountId(n), accountId(100 + n));
    }

    @Test
    void GivenAccountsWithOpenEndedAndNoLinks_WhenThoseWithOpenLinksAreListed_ThenEachOneWithAnOpenLinkOnce() {
        int n = 22;
        transactions.inTransaction(() -> {
            repository.add(accountWithLinksInEveryStatus(n));
            UserAccount spent = openedAccount(100 + n, Role.DISPATCHER);
            spent.issueLink(new LinkPurpose.SetPassword(), linkId(100 + n, 1), tokenHash(100 + n, 1), minutesAfterT(1));
            spent.setPasswordByLink(tokenHash(100 + n, 1), passwordHash(100 + n), minutesAfterT(2));
            repository.add(spent);
            repository.add(accountWithPassword(200 + n));
        });
        Set<AccountId> ours = Set.of(accountId(n), accountId(100 + n), accountId(200 + n));

        List<AccountId> open = transactions.inTransaction(() -> repository.listIdsWithOpenLinks());

        assertThat(open).filteredOn(ours::contains).containsExactly(accountId(n));
    }

    @Test
    void GivenLinksSentAroundACutoff_WhenTheAccountsWithOldLinksAreListed_ThenThoseSentAtOrBeforeItEachOnce() {
        int n = 23;
        Instant cutoff = minutesAfterT(100);
        transactions.inTransaction(() -> {
            UserAccount twoOld = openedAccount(n, Role.DISPATCHER);
            twoOld.issueLink(new LinkPurpose.Recovery(), linkId(n, 1), tokenHash(n, 1), cutoff.minusSeconds(2));
            twoOld.issueLink(new LinkPurpose.Recovery(), linkId(n, 2), tokenHash(n, 2), cutoff.minusSeconds(1));
            repository.add(twoOld);
            UserAccount atTheCutoff = openedAccount(100 + n, Role.DISPATCHER);
            atTheCutoff.issueLink(new LinkPurpose.Recovery(), linkId(100 + n, 1), tokenHash(100 + n, 1), cutoff);
            repository.add(atTheCutoff);
            UserAccount after = openedAccount(200 + n, Role.DISPATCHER);
            after.issueLink(
                    new LinkPurpose.Recovery(), linkId(200 + n, 1), tokenHash(200 + n, 1), cutoff.plusSeconds(1));
            repository.add(after);
        });
        Set<AccountId> ours = Set.of(accountId(n), accountId(100 + n), accountId(200 + n));

        List<AccountId> due = transactions.inTransaction(() -> repository.listIdsWithOldLinks(cutoff));

        assertThat(due).filteredOn(ours::contains).containsExactlyInAnyOrder(accountId(n), accountId(100 + n));
    }

    // --- the active Admins (BR-19, FR-291, FR-389)

    @Test
    void GivenActiveAndDeactivatedAdminsAndADispatcher_WhenTheActiveAdminsAreRead_ThenOnlyTheActiveAdminsCount() {
        int n = 24;
        int before = transactions.inTransaction(
                () -> repository.readActiveAdminsUnderLock().count());
        transactions.inTransaction(() -> {
            repository.add(openedAccount(n, Role.ADMIN));
            repository.add(openedAccount(100 + n, Role.ADMIN, Role.DRIVER));
            UserAccount gone = openedAccount(200 + n, Role.ADMIN);
            gone.deactivateOnWrittenRequest(minutesAfterT(1));
            repository.add(gone);
            repository.add(openedAccount(300 + n, Role.DISPATCHER));
        });

        int after = transactions.inTransaction(
                () -> repository.readActiveAdminsUnderLock().count());

        assertThat(after).isEqualTo(before + 2);
    }

    /**
     * The first transaction holds the advisory lock and a lock on every active Admin's row. The
     * row locks alone would stop the second read, so the advisory lock is also checked by its key,
     * and the row locks on an Admin this test adds.
     */
    @Test
    void GivenATransactionHoldingTheActiveAdmins_WhenAnotherReadsThemOrChangesOne_ThenItCannotTakeTheLock() {
        int n = 26;
        transactions.inTransaction(() -> repository.add(openedAccount(n, Role.ADMIN)));

        transactions.inTransaction(() -> {
            repository.readActiveAdminsUnderLock();
            assertThatThrownBy(() -> transactions.inANewTransaction(() -> {
                        setShortLockTimeout();
                        repository.readActiveAdminsUnderLock();
                    }))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            transactions.inANewTransaction(
                    () -> assertThat(jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext('access:active-admins'))")
                                    .query(Boolean.class)
                                    .single())
                            .isFalse());
            assertThatThrownBy(() -> transactions.inANewTransaction(() -> {
                        setShortLockTimeout();
                        jdbc.sql("UPDATE access.user_account SET language = 'ENGLISH' WHERE id = ?")
                                .param(accountId(n).value())
                                .update();
                    }))
                    .hasRootCauseInstanceOf(SQLException.class)
                    .rootCause()
                    .extracting(cause -> ((SQLException) cause).getSQLState())
                    .isEqualTo(LOCK_NOT_AVAILABLE);
        });

        transactions.inANewTransaction(() -> {
            setShortLockTimeout();
            repository.readActiveAdminsUnderLock();
        });
    }

    /** A lock taken in a transaction of the call's own would be gone before the caller acts. */
    @Test
    void GivenNoTransaction_WhenTheActiveAdminsAreReadUnderLock_ThenTheCallIsRefused() {
        assertThatThrownBy(() -> repository.readActiveAdminsUnderLock())
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void GivenAccountsWithAndWithoutTheAdminRole_WhenTheAdminRecipientsAreRead_ThenEveryActiveAdminOnce() {
        int n = 25;
        transactions.inTransaction(() -> {
            repository.add(openedAccount(n, Role.ADMIN, Role.DISPATCHER));
            UserAccount gone = openedAccount(100 + n, Role.ADMIN);
            gone.deactivateOnWrittenRequest(minutesAfterT(1));
            repository.add(gone);
            repository.add(openedAccount(200 + n, Role.DISPATCHER));
            repository.add(openedAccount(300 + n, Role.DRIVER));
        });

        List<AdminNotice.Recipient> recipients = transactions.inTransaction(() -> {
            UserAccount promoted = repository.find(accountId(300 + n)).orElseThrow();
            promoted.changeRoles(RoleSet.of(Role.ADMIN), NO_ADMINS, OTHER_ADMIN, minutesAfterT(2));
            repository.save(promoted);
            return repository.listActiveAdminRecipients();
        });

        Set<EmailAddress> ours = Set.of(email(n), email(100 + n), email(200 + n), email(300 + n));
        assertThat(recipients)
                .filteredOn(recipient -> ours.contains(recipient.email()))
                .containsExactlyInAnyOrder(
                        new AdminNotice.Recipient(email(n), Language.HEBREW),
                        new AdminNotice.Recipient(email(300 + n), Language.HEBREW));
    }

    /** Each account is read outside the transaction that loaded it, so its links and roles came whole. */
    @Test
    void GivenThreeStoredAccounts_WhenLoadedByTheirIds_ThenAllThreeComeBack() {
        int n = 28;
        transactions.inTransaction(() -> {
            repository.add(accountWithLinksInEveryStatus(n));
            repository.add(openedAccount(100 + n, Role.ADMIN, Role.DRIVER));
            repository.add(deactivatedAccount(200 + n));
        });

        List<UserAccount> loaded = transactions.inTransaction(() -> repository.listByIds(
                List.of(accountId(200 + n), accountId(n), accountId(300 + n), accountId(100 + n), accountId(n))));

        assertThat(loaded)
                .extracting(UserAccount::id)
                .containsExactlyInAnyOrder(accountId(n), accountId(100 + n), accountId(200 + n));
        assertThat(loaded)
                .filteredOn(account -> account.id().equals(accountId(n)))
                .singleElement()
                .satisfies(account -> {
                    assertThat(account.links()).hasSize(4);
                    assertThat(account.roles()).isEqualTo(RoleSet.of(Role.DISPATCHER));
                });
        assertThat(loaded)
                .filteredOn(account -> account.id().equals(accountId(100 + n)))
                .singleElement()
                .satisfies(account -> assertThat(account.roles()).isEqualTo(RoleSet.of(Role.ADMIN, Role.DRIVER)));
        assertThat(loaded)
                .filteredOn(account -> account.id().equals(accountId(200 + n)))
                .singleElement()
                .satisfies(account ->
                        assertThat(account.state()).isEqualTo(new AccountState.Deactivated(minutesAfterT(10))));
    }

    @Test
    void GivenNoIds_WhenLoadedByTheirIds_ThenNoneComeBack() {
        assertThat(repository.listByIds(List.of())).isEmpty();
    }

    @Test
    void
            GivenAnActiveDriverAnAdminAndADeactivatedDriver_WhenTheActiveAccountsHoldingTheDriverRoleAreRead_ThenOnlyTheActiveDriverComesBack() {
        int n = 29;
        transactions.inTransaction(() -> {
            repository.add(openedAccount(n, Role.DRIVER));
            repository.add(openedAccount(100 + n, Role.ADMIN));
            UserAccount gone = openedAccount(200 + n, Role.DRIVER);
            gone.deactivate(NO_ADMINS, minutesAfterT(1));
            repository.add(gone);
            UserAccount anonymized = openedAccount(300 + n, Role.DRIVER);
            anonymized.deactivate(NO_ADMINS, minutesAfterT(1));
            anonymized.anonymize(minutesAfterT(1).plus(A_YEAR_AND_A_DAY));
            repository.add(anonymized);
        });

        List<AccountAddress> holders =
                transactions.inTransaction(() -> repository.listActiveAccountsWithRole(Role.DRIVER));

        Set<AccountId> ours = Set.of(accountId(n), accountId(100 + n), accountId(200 + n), accountId(300 + n));
        assertThat(holders)
                .filteredOn(holder -> ours.contains(holder.account()))
                .singleElement()
                .satisfies(holder -> {
                    assertThat(holder.account()).isEqualTo(accountId(n));
                    assertThat(holder.email()).isEqualTo(email(n));
                });
    }

    /** The read joins each account's roles, so an account holding two of them must still come once. */
    @Test
    void GivenAnActiveAccountWithTheAdminAndDriverRoles_WhenTheActiveDriverHoldersAreRead_ThenItComesBackOnce() {
        int n = 30;
        transactions.inTransaction(() -> repository.add(openedAccount(n, Role.ADMIN, Role.DRIVER)));

        List<AccountAddress> holders =
                transactions.inTransaction(() -> repository.listActiveAccountsWithRole(Role.DRIVER));

        assertThat(holders)
                .filteredOn(holder -> holder.account().equals(accountId(n)))
                .containsExactly(new AccountAddress(accountId(n), email(n)));
    }

    /**
     * The read builds no aggregate, so it checks the one invariant its columns can break, as the load
     * check would: an active account holds an email. The damage is put back afterwards, because other
     * tests read every holder of a role in the shared database.
     */
    @Test
    void GivenAnActiveHolderWithNoEmailAtRest_WhenTheActiveHoldersAreRead_ThenStoredStateInvalid() {
        int n = 31;
        transactions.inTransaction(() -> repository.add(openedAccount(n, Role.DISPATCHER)));
        Rows rows = new Rows(owner, n);
        rows.setOnAccount("email = NULL");
        try {
            assertThatThrownBy(() ->
                            transactions.inTransaction(() -> repository.listActiveAccountsWithRole(Role.DISPATCHER)))
                    .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                        assertThat(invalid.subject()).isEqualTo("UserAccount");
                        assertThat(invalid.detail())
                                .isEqualTo("an anonymized account holds no email, and every other account holds one");
                    });
        } finally {
            rows.setOnAccount("email = ?", email(n).value());
        }
    }

    // --- the load check (ADR-127 decision 1)

    static Stream<Arguments> damagedRows() {
        String emailHeld = "an anonymized account holds no email, and every other account holds one";
        String nothingLeft = "an anonymized account holds no password and no link";
        String setByAnother = "an email another account set belongs to an account that holds it and no Admin role";
        return Stream.of(
                Arguments.of(
                        "an active account with no email",
                        1_001,
                        Base.ACTIVE,
                        (Damage) rows -> rows.setOnAccount("email = NULL"),
                        emailHeld),
                Arguments.of(
                        "an anonymized account still holding a link",
                        1_004,
                        Base.ANONYMIZED,
                        (Damage) Rows::insertVoidedRecoveryLink,
                        nothingLeft),
                Arguments.of(
                        "an Admin whose email another account set",
                        1_005,
                        Base.EMAIL_SET_BY_ANOTHER,
                        (Damage) Rows::giveTheAdminRole,
                        setByAnother),
                Arguments.of(
                        "an account recording that its own link set its email",
                        1_007,
                        Base.EMAIL_SET_BY_ANOTHER,
                        (Damage) rows -> rows.setOnAccount("email_set_by = id"),
                        "the account that set an email is another account"),
                Arguments.of(
                        "an account anonymized before it was deactivated",
                        1_008,
                        Base.ANONYMIZED,
                        (Damage) rows -> rows.setOnAccount("anonymized_at = deactivated_at - interval '1 day'"),
                        "an account is anonymized after it is deactivated"),
                Arguments.of(
                        "two open links of one kind",
                        1_011,
                        Base.TWO_RECOVERY_LINKS,
                        (Damage) rows -> rows.setOnLink(1, "status = 'OPEN'"),
                        "a newer link voids older open links of its kind"),
                Arguments.of(
                        "a link that expires when it is sent",
                        1_012,
                        Base.TWO_RECOVERY_LINKS,
                        (Damage) rows -> rows.setOnLink(2, "expires_at = issued_at"),
                        "a link expires after it is sent"),
                Arguments.of(
                        "links whose positions start past the first",
                        1_017,
                        Base.TWO_RECOVERY_LINKS,
                        (Damage) Rows::shiftLinkPositions,
                        StoredLists.GAP));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedRows")
    void GivenAStoredAccountBreakingAnInvariantAtRest_WhenLoaded_ThenStoredStateInvalid(
            String broken, int n, Base base, Damage damage, String detail) {
        transactions.inTransaction(() -> repository.add(base.build(n)));

        Rows rows = new Rows(owner, n);
        damage.apply(rows);
        try {
            assertThatThrownBy(() -> transactions.inTransaction(() -> repository.find(accountId(n))))
                    .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                        assertThat(invalid.subject()).isEqualTo("UserAccount");
                        assertThat(invalid.detail()).isEqualTo(detail);
                    });
        } finally {
            rows.deleteTheAccount();
        }
    }

    static Stream<Arguments> damageTheSchemaForbids() {
        return Stream.of(
                Arguments.of("two links with one ID", 1_009, Base.TWO_RECOVERY_LINKS, (Damage)
                        rows -> rows.setOnLink(2, "id = ?", linkId(1_009, 1).value())),
                Arguments.of("a second account with the address", 1_013, Base.TWO_RECOVERY_LINKS, (Damage)
                        rows -> rows.setOnAccount("email = ?", email(1_113).value())),
                Arguments.of("a deactivated account with no deactivation time", 1_014, Base.TWO_RECOVERY_LINKS, (Damage)
                        rows -> rows.setOnAccount("state = 'DEACTIVATED'")),
                Arguments.of("an email-change link with no address", 1_015, Base.TWO_RECOVERY_LINKS, (Damage)
                        rows -> rows.setOnLink(1, "kind = 'EMAIL_CHANGE'")),
                Arguments.of("two links with one token hash", 1_010, Base.TWO_RECOVERY_LINKS, (Damage) rows ->
                        rows.setOnLink(2, "token_hash = ?", tokenHash(1_010, 1).value())),
                Arguments.of("a link with another account's token hash", 1_016, Base.TWO_RECOVERY_LINKS, (Damage)
                        rows -> rows.setOnLink(
                                2, "token_hash = ?", tokenHash(1_116, 1).value())),
                Arguments.of("an anonymized account still holding its email", 1_002, Base.ANONYMIZED, (Damage)
                        rows -> rows.setOnAccount("email = ?", email(1_002).value())),
                Arguments.of("an anonymized account still holding a password", 1_003, Base.ANONYMIZED, (Damage)
                        rows -> rows.setOnAccount("password_hash = 'stored-hash'")),
                Arguments.of("an anonymized account still recording who set its email", 1_006, Base.ANONYMIZED, (Damage)
                        rows -> rows.setOnAccount(
                                "email_set_by = ?, email_set_at = anonymized_at", OTHER_ADMIN.value())));
    }

    /** Account {@code 100 + n}, beside every base, holds the address and the link hash the cases take. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("damageTheSchemaForbids")
    void GivenAStoredAccount_WhenARowIsDamagedAsTheSchemaForbids_ThenTheDatabaseRefusesTheWrite(
            String broken, int n, Base base, Damage damage) {
        transactions.inTransaction(() -> {
            repository.add(base.build(n));
            UserAccount other = openedAccount(100 + n, Role.DRIVER);
            other.issueLink(new LinkPurpose.Recovery(), linkId(100 + n, 1), tokenHash(100 + n, 1), minutesAfterT(1));
            repository.add(other);
        });
        Rows rows = new Rows(owner, n);

        assertThatThrownBy(() -> damage.apply(rows)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(transactions.inTransaction(() -> repository.find(accountId(n))))
                .isPresent();
    }

    /** The valid states the damage cases start from, each a Dispatcher. */
    enum Base {
        ACTIVE,
        ANONYMIZED,
        EMAIL_SET_BY_ANOTHER,
        /** Recovery link 1, voided by recovery link 2, which is open. */
        TWO_RECOVERY_LINKS;

        UserAccount build(int n) {
            return switch (this) {
                case ACTIVE -> accountWithPassword(n);
                case ANONYMIZED -> anonymizedAccount(n);
                case EMAIL_SET_BY_ANOTHER -> accountWithEmailSetByAnother(n);
                case TWO_RECOVERY_LINKS -> {
                    UserAccount account = accountWithPassword(n);
                    account.issueLink(new LinkPurpose.Recovery(), linkId(n, 1), tokenHash(n, 1), minutesAfterT(1));
                    account.issueLink(new LinkPurpose.Recovery(), linkId(n, 2), tokenHash(n, 2), minutesAfterT(2));
                    yield account;
                }
            };
        }
    }

    /** One damage done with SQL to a stored account's rows. */
    @FunctionalInterface
    interface Damage {
        void apply(Rows rows);
    }

    /** The SQL the damage cases run on account {@code n}'s rows. */
    record Rows(JdbcClient jdbc, int n) {

        /** Sets columns of the account; the assignments are the test's own constant SQL. */
        void setOnAccount(String assignments, Object... values) {
            update(
                    "UPDATE access.user_account SET " + assignments + " WHERE id = ?",
                    values,
                    accountId(n).value());
        }

        /** Sets columns of link {@code m}; the assignments are the test's own constant SQL. */
        void setOnLink(int m, String assignments, Object... values) {
            update(
                    "UPDATE access.credential_link SET " + assignments + " WHERE id = ?",
                    values,
                    linkId(n, m).value());
        }

        /** Moves every link one position on, so no link holds the first. */
        void shiftLinkPositions() {
            jdbc.sql("UPDATE access.credential_link SET position = position + 1 WHERE user_account_id = ?")
                    .param(accountId(n).value())
                    .update();
        }

        void giveTheAdminRole() {
            jdbc.sql("INSERT INTO access.user_account_role (user_account_id, role) VALUES (?, 'ADMIN')")
                    .param(accountId(n).value())
                    .update();
        }

        void insertVoidedRecoveryLink() {
            jdbc.sql("""
                            INSERT INTO access.credential_link
                                (id, user_account_id, position, kind, token_hash, issued_at, expires_at, status)
                            VALUES (?, ?, 0, 'RECOVERY', 'damage', ?, ?, 'VOIDED')
                            """)
                    .params(
                            linkId(n, 9).value(),
                            accountId(n).value(),
                            minutesAfterT(1).atOffset(ZoneOffset.UTC),
                            minutesAfterT(61).atOffset(ZoneOffset.UTC))
                    .update();
        }

        /** Deletes the account with its links and roles, so no damaged row outlives its test. */
        void deleteTheAccount() {
            UUID key = accountId(n).value();
            jdbc.sql("DELETE FROM access.credential_link WHERE user_account_id = ?")
                    .param(key)
                    .update();
            jdbc.sql("DELETE FROM access.user_account_role WHERE user_account_id = ?")
                    .param(key)
                    .update();
            jdbc.sql("DELETE FROM access.user_account WHERE id = ?").param(key).update();
        }

        private void update(String sql, Object[] values, UUID key) {
            List<Object> params = new ArrayList<>(List.of(values));
            params.add(key);
            jdbc.sql(sql).params(params).update();
        }
    }

    // --- states, reached through the domain's commands

    /** An account opened by an Admin with the roles, at {@link #T}, with no password. */
    private static UserAccount openedAccount(int n, Role... roles) {
        return UserAccount.open(
                accountId(n), email(n), RoleSet.of(roles), Language.HEBREW, EmailHolder.nobody(email(n)));
    }

    /** A Dispatcher whose password was changed once, so at generation 1. */
    private static UserAccount accountWithPassword(int n) {
        UserAccount account = openedAccount(n, Role.DISPATCHER);
        account.changePassword(passwordHash(n), minutesAfterT(1));
        return account;
    }

    /** A Dispatcher whose address the other Admin's email-change link set. */
    private static UserAccount accountWithEmailSetByAnother(int n) {
        UserAccount account = accountWithPassword(n);
        account.issueLink(
                new LinkPurpose.EmailChange(newEmail(n), OTHER_ADMIN), linkId(n, 1), tokenHash(n, 1), minutesAfterT(2));
        account.confirmEmailByLink(tokenHash(n, 1), EmailHolder.nobody(newEmail(n)), minutesAfterT(3));
        return account;
    }

    /** A spent set-password link, a voided and an open recovery link, and an open email change. */
    private static UserAccount accountWithLinksInEveryStatus(int n) {
        UserAccount account = openedAccount(n, Role.DISPATCHER);
        account.issueLink(new LinkPurpose.SetPassword(), linkId(n, 1), tokenHash(n, 1), minutesAfterT(1));
        account.setPasswordByLink(tokenHash(n, 1), passwordHash(n), minutesAfterT(2));
        account.issueLink(new LinkPurpose.Recovery(), linkId(n, 2), tokenHash(n, 2), minutesAfterT(3));
        account.issueLink(new LinkPurpose.Recovery(), linkId(n, 3), tokenHash(n, 3), minutesAfterT(4));
        account.issueLink(
                new LinkPurpose.EmailChange(newEmail(n), accountId(n)),
                linkId(n, 4),
                tokenHash(n, 4),
                minutesAfterT(5));
        return account;
    }

    private static UserAccount deactivatedAccount(int n) {
        return accountDeactivatedAt(n, minutesAfterT(10));
    }

    private static UserAccount accountDeactivatedAt(int n, Instant at) {
        UserAccount account = accountWithPassword(n);
        account.deactivate(NO_ADMINS, at);
        return account;
    }

    /** Deactivated with a link sent, and anonymized a year and a day later. */
    private static UserAccount anonymizedAccount(int n) {
        UserAccount account = accountWithPassword(n);
        account.issueLink(new LinkPurpose.Recovery(), linkId(n, 1), tokenHash(n, 1), minutesAfterT(2));
        account.deactivate(NO_ADMINS, minutesAfterT(10));
        account.anonymize(minutesAfterT(10).plus(A_YEAR_AND_A_DAY));
        return account;
    }

    // --- keys, values and stored values

    private static AccountId accountId(int n) {
        return AccountId.of(new UUID(KEY_PREFIX, n));
    }

    private static CredentialLinkId linkId(int n, int m) {
        return CredentialLinkId.of(new UUID(KEY_PREFIX + 1, 100L * n + m));
    }

    private static TokenHash tokenHash(int n, int m) {
        return new TokenHash("link-" + n + "-" + m);
    }

    private static EmailAddress email(int n) {
        return EmailAddress.parse("user" + n + "@account-it.example");
    }

    private static EmailAddress newEmail(int n) {
        return EmailAddress.parse("moved" + n + "@account-it.example");
    }

    private static PasswordHash passwordHash(int n) {
        return new PasswordHash("hash-" + n);
    }

    private static Instant minutesAfterT(int minutesLater) {
        return T.plus(Duration.ofMinutes(minutesLater));
    }

    private void setShortLockTimeout() {
        jdbc.sql("SET LOCAL lock_timeout = '200ms'").update();
    }

    private long storedVersion(int n) {
        return jdbc.sql("SELECT version FROM access.user_account WHERE id = ?")
                .param(accountId(n).value())
                .query(Long.class)
                .single();
    }
}
