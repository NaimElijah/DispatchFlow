package com.dispatchflow.access.application.port.out;

import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.account.ActiveAdmins;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.EmailHolder;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Where user accounts are kept, whole, with their credential links (DL §3.6, §4.1). The unique
 * index on the canonical email backs BR-45 when two requests race (DL §5).
 *
 * <p>Today only the seed and {@code Accounts} call it. The other callers its methods name come
 * once sign-in, the account and session use cases, the nightly retention run and the restore steps
 * are built.
 */
public interface UserAccountRepository {

    /**
     * The account with an ID.
     *
     * @param id the account's ID
     * @return the account, or empty when no account has the ID
     */
    Optional<UserAccount> find(AccountId id);

    /**
     * The accounts with any of several IDs, each whole, read at once, for an answer about many
     * accounts, such as which of them are active drivers ({@code Accounts.activeDriversAmong}).
     *
     * @param ids the IDs; an empty collection reads nothing
     * @return the accounts found, each once, in any order; an ID no account has is left out
     */
    List<UserAccount> listByIds(Collection<AccountId> ids);

    /**
     * The active accounts that hold a role, each with the address it signs in with, such as the
     * Driver accounts the driver form picks from (FR-06). An anonymized account is never active, so
     * none is among them.
     *
     * @param role the role
     * @return the accounts, each once, in any order; empty when no active account holds the role
     * @throws com.dispatchflow.shared.StoredStateInvalid when a stored active holder holds no
     *     address, a damaged row, as loading that account would throw
     */
    List<AccountAddress> listActiveAccountsWithRole(Role role);

    /**
     * An active account's generation alone, which the token check compares with a token's {@code
     * ugen} on every request (ADR-045, NFR-177). It reads no aggregate. Once the revocation cache
     * is built, the adapter answers it through the cache's atomic loader, so the cache sits in the
     * adapter and {@code SessionValidity} keeps one implementation, and {@link
     * RevocationCache#evict(AccountId)} drops the entry after a change.
     *
     * @param account the token's account
     * @return the account's generation, or empty when no account has the ID or it is not active
     */
    Optional<AccountGeneration> findActiveGeneration(AccountId account);

    /**
     * The account that signs in with an address (FR-296, BR-45).
     *
     * @param email the address, in its canonical form
     * @return the account, or empty when none holds it; an anonymized account holds none
     */
    Optional<UserAccount> findByEmail(EmailAddress email);

    /**
     * Which account holds an address now, read by the unique index before an account is opened or a
     * new address confirmed (BR-45, FR-392, DL §5).
     *
     * @param email the address
     * @return the holder, or no one, for that address
     */
    EmailHolder findEmailHolder(EmailAddress email);

    /**
     * The active Admin accounts, read under lock, which BR-19's and FR-291's checks require (DL
     * §5). It takes a transaction-scoped advisory lock and then {@code FOR UPDATE} on the active
     * Admin rows, so a read that finds none still excludes a concurrent first-Admin step. It runs
     * in the transaction that saves the change, and is refused when no read-write transaction is
     * open, because a lock taken and released within the call would guard nothing.
     *
     * @return the snapshot, the only way one is built (DL §3.9 rule 6)
     */
    ActiveAdmins readActiveAdminsUnderLock();

    /**
     * The address and language of every active account that holds the Admin role, which FR-389's
     * notice goes to. It reads in the caller's transaction, after the change is saved, so an
     * account that has just gained the Admin role or been reactivated is among them. It writes what
     * the transaction holds unwritten before it reads, so called between a change and its save it
     * would write the change there, and the save would then fail. It takes no lock: the notice is
     * advice, not a rule.
     *
     * @return the recipients, each once, in any order; empty when no Admin is active
     */
    List<AdminNotice.Recipient> listActiveAdminRecipients();

    /**
     * Takes the seed's lock for the caller's transaction, waiting for it, so two cores that start at
     * once on one database store each seeded entry one after the other: the second then finds the
     * first's account and skips it (ADR-133 guard 2) instead of failing its start on the primary key.
     * It is refused when no read-write transaction is open, because a lock taken and released
     * within the call would guard nothing.
     */
    void lockSeed();

    /**
     * The account holding a credential link with a token hash, whatever the link's kind or status
     * (NFR-211).
     *
     * @param link the hash of the token the link carried
     * @return the account, or empty when no account holds such a link
     */
    Optional<UserAccount> findByLink(TokenHash link);

    /**
     * The accounts deactivated at or before an instant and not yet anonymized, which the retention
     * job anonymizes (NFR-258). It answers IDs, so each account is loaded, changed and saved in its
     * own transaction.
     *
     * @param cutoff the latest deactivation that is due
     * @return their IDs, in any order
     */
    List<AccountId> listIdsDeactivatedUpTo(Instant cutoff);

    /**
     * The accounts that hold an open credential link, of any kind. The restore's server step voids
     * those links (ADR-045, NFR-275). It answers IDs, so each account is loaded, changed and saved
     * in its own transaction.
     *
     * @return their IDs, in any order
     */
    List<AccountId> listIdsWithOpenLinks();

    /**
     * The accounts holding a credential link sent at or before an instant, of any kind or status,
     * whose old links the retention job drops (ADR-104). A link sent {@code
     * UserAccount.LINK_KEPT_FOR} ago or longer no longer works, so the job's cutoff finds none that
     * does. It answers IDs, so each account is loaded, changed and saved in its own transaction.
     *
     * @param cutoff the latest sending that is due
     * @return their IDs, in any order
     */
    List<AccountId> listIdsWithOldLinks(Instant cutoff);

    /**
     * Stores a new account and publishes the events it raised (DL §3.6).
     *
     * @param account the new account, never saved
     * @throws RuleViolation with Access's {@code EmailInUse} when another account took the address
     *     after {@link #findEmailHolder} read it: the unique index backs BR-45. The index refuses
     *     the write itself, so the caller's transaction can't go on, and rolls back
     */
    void add(UserAccount account);

    /**
     * Stores a changed account with a version check, and publishes the events it raised in the same
     * transaction (DL §3.6, BR-76).
     *
     * @param account the changed account
     * @throws StaleVersion when the stored account is no longer at the version it was loaded at, or
     *     the save deadlocks or times out waiting for another writer's lock
     * @throws RuleViolation with Access's {@code EmailInUse} when a confirmed address was taken by
     *     another account after {@link #findEmailHolder} read it (BR-45, FR-392). The unique index
     *     refuses the write itself, so the caller's transaction can't go on, and rolls back
     */
    void save(UserAccount account);
}
