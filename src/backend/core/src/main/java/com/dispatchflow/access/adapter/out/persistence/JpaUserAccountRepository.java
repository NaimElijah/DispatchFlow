package com.dispatchflow.access.adapter.out.persistence;

import com.dispatchflow.access.application.port.out.AccountAddress;
import com.dispatchflow.access.application.port.out.AdminNotice;
import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.AccessError.EmailInUse;
import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.account.ActiveAdmins;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.EmailHolder;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.adapter.out.persistence.OpenTransaction;
import com.dispatchflow.shared.adapter.out.persistence.VersionedSave;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Keeps user accounts in {@code access.user_account}, their roles in {@code
 * access.user_account_role} and their credential links in {@code access.credential_link}.
 *
 * <p>The unique constraint on the canonical email backs BR-45 when two requests race: {@code add}
 * and {@code save} answer its violation with {@link EmailInUse}, and let every other constraint
 * violation through.
 *
 * <p>{@link #findActiveGeneration} reads the database on every call: the revocation cache the port
 * names is not built yet.
 */
@Component
class JpaUserAccountRepository implements UserAccountRepository {

    /** The migration's name for the unique constraint on the canonical email (BR-45). */
    private static final String EMAIL_UNIQUE = "user_account_email_unique";

    /** The detail the account's load check gives for the same broken invariant, so both read alike. */
    private static final String ACTIVE_WITHOUT_EMAIL =
            "an anonymized account holds no email, and every other account holds one";

    private final UserAccounts accounts;
    private final VersionedSave versionedSave;
    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param accounts the Spring Data interface
     * @param versionedSave the shared save, which moves the version by exactly 1
     * @param entityManager the transaction-bound entity manager, which {@code add} flushes
     */
    JpaUserAccountRepository(UserAccounts accounts, VersionedSave versionedSave, EntityManager entityManager) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.versionedSave = Objects.requireNonNull(versionedSave, "versionedSave");
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    @Override
    public Optional<UserAccount> find(AccountId id) {
        return load(id.value());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Two queries, as {@link #find} makes: the accounts with their links, then their roles into
     * the same instances.
     */
    @Override
    public List<UserAccount> listByIds(Collection<AccountId> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<UUID> keys = ids.stream().map(AccountId::value).distinct().toList();
        List<UserAccount> found = accounts.findByIdIn(keys);
        if (!found.isEmpty()) {
            accounts.fetchRolesOf(keys);
        }
        return found;
    }

    @Override
    public List<AccountAddress> listActiveAccountsWithRole(Role role) {
        return accounts.listActiveAccountsWithRole(role).stream()
                .map(JpaUserAccountRepository::toAccountAddress)
                .toList();
    }

    /**
     * The holder as the port answers it. The query builds no aggregate, so no load check runs. This
     * method checks the one invariant the query's columns can break, as the load check would.
     */
    private static AccountAddress toAccountAddress(UserAccounts.ActiveHolder holder) {
        EmailAddress address = holder.email();
        if (address == null) {
            throw new StoredStateInvalid(UserAccount.class, ACTIVE_WITHOUT_EMAIL);
        }
        return new AccountAddress(AccountId.of(holder.id()), address);
    }

    @Override
    public Optional<AccountGeneration> findActiveGeneration(AccountId account) {
        return accounts.findActiveGeneration(account.value()).map(AccountGeneration::of);
    }

    @Override
    public Optional<UserAccount> findByEmail(EmailAddress email) {
        return accounts.findIdByEmail(email).flatMap(this::load);
    }

    @Override
    public EmailHolder findEmailHolder(EmailAddress email) {
        return accounts.findIdByEmail(email)
                .map(holder -> EmailHolder.heldBy(email, AccountId.of(holder)))
                .orElseGet(() -> EmailHolder.nobody(email));
    }

    /**
     * {@inheritDoc}
     *
     * <p>The advisory lock comes first, so two first-Admin steps run one after the other even when
     * there is no active Admin row to lock (FR-291).
     */
    @Override
    public ActiveAdmins readActiveAdminsUnderLock() {
        OpenTransaction.require("readActiveAdminsUnderLock");
        accounts.lockActiveAdmins();
        return ActiveAdmins.readUnderLock(accounts.listActiveAdminIdsUnderLock().stream()
                .map(AccountId::of)
                .toList());
    }

    @Override
    public void lockSeed() {
        OpenTransaction.require("lockSeed");
        accounts.lockSeed();
    }

    @Override
    public List<AdminNotice.Recipient> listActiveAdminRecipients() {
        return accounts.listActiveRecipientsWithRole(Role.ADMIN);
    }

    @Override
    public Optional<UserAccount> findByLink(TokenHash link) {
        return accounts.findIdByLink(link).flatMap(this::load);
    }

    @Override
    public List<AccountId> listIdsDeactivatedUpTo(Instant cutoff) {
        return toAccountIds(accounts.listIdsDeactivatedUpTo(cutoff));
    }

    @Override
    public List<AccountId> listIdsWithOpenLinks() {
        return toAccountIds(accounts.listIdsWithOpenLinks());
    }

    @Override
    public List<AccountId> listIdsWithOldLinks(Instant cutoff) {
        return toAccountIds(accounts.listIdsWithOldLinks(cutoff));
    }

    /**
     * {@inheritDoc}
     *
     * <p>It flushes at once, so the unique email constraint answers inside this call.
     */
    @Override
    public void add(UserAccount account) {
        try {
            accounts.save(account);
            entityManager.flush();
        } catch (ConstraintViolationException | DataIntegrityViolationException violation) {
            throw toEmailInUseIfDuplicate(violation);
        }
    }

    @Override
    public void save(UserAccount account) {
        try {
            versionedSave.save(account, accounts::save);
        } catch (ConstraintViolationException | DataIntegrityViolationException violation) {
            throw toEmailInUseIfDuplicate(violation);
        }
    }

    /** Loads an account whole: its links with it, then its roles into the same instance. */
    private Optional<UserAccount> load(UUID id) {
        Optional<UserAccount> account = accounts.findById(id);
        account.ifPresent(found -> accounts.fetchRoles(id));
        return account;
    }

    private static List<AccountId> toAccountIds(List<UUID> keys) {
        return keys.stream().map(AccountId::of).toList();
    }

    /**
     * {@link EmailInUse} for a violation of the unique email constraint, and the violation itself
     * for any other, which is a bug.
     */
    private static RuntimeException toEmailInUseIfDuplicate(RuntimeException violation) {
        for (Throwable cause = violation; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint
                    && EMAIL_UNIQUE.equals(constraint.getConstraintName())) {
                return new RuleViolation(new EmailInUse());
            }
        }
        return violation;
    }
}
