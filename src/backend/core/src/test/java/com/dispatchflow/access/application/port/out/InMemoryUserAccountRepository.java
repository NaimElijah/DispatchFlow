package com.dispatchflow.access.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.access.domain.AccessError.EmailInUse;
import com.dispatchflow.access.domain.AccountGeneration;
import com.dispatchflow.access.domain.TokenHash;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.ActiveAdmins;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.EmailHolder;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Access's user accounts, in memory, for application tests. It keeps the instances it is given, and
 * does to them what the JPA adapter does: {@link #add} refuses an address another account holds
 * with {@code EmailInUse}, as the unique email index makes it (BR-45), publishes the account's
 * events through {@code SaveEvents.publish} and moves its version, by {@link
 * com.dispatchflow.shared.AsSaved#saveInMemory}. Its reads answer in the order the accounts were
 * kept, which the port leaves open, so a test of an order the use case promises shows the use case
 * sets it.
 */
public final class InMemoryUserAccountRepository implements UserAccountRepository {

    private final Map<AccountId, UserAccount> accounts = new LinkedHashMap<>();

    /**
     * Keeps accounts a test built and saved, such as {@code AccountBuilder}'s.
     *
     * @param saved the accounts, each saved at least once
     * @return this repository
     * @throws IllegalArgumentException when an account was never saved
     */
    public InMemoryUserAccountRepository addSaved(UserAccount... saved) {
        for (UserAccount account : saved) {
            if (account.savedVersion().isEmpty()) {
                throw new IllegalArgumentException("an account added as saved must have been saved");
            }
            accounts.put(account.id(), account);
        }
        return this;
    }

    /**
     * Every account kept.
     *
     * @return the accounts, in the order they were first kept
     */
    public List<UserAccount> all() {
        return List.copyOf(accounts.values());
    }

    @Override
    public Optional<UserAccount> find(AccountId id) {
        return Optional.ofNullable(accounts.get(id));
    }

    @Override
    public List<UserAccount> listByIds(Collection<AccountId> ids) {
        return accounts.values().stream()
                .filter(account -> ids.contains(account.id()))
                .toList();
    }

    @Override
    public List<AccountAddress> listActiveAccountsWithRole(Role role) {
        return accounts.values().stream()
                .filter(account -> account.state() instanceof AccountState.Active)
                .filter(account -> account.roles().contains(role))
                .map(account -> new AccountAddress(account.id(), account.email().orElseThrow()))
                .toList();
    }

    @Override
    public EmailHolder findEmailHolder(EmailAddress email) {
        return accounts.values().stream()
                .filter(account -> account.email().filter(email::equals).isPresent())
                .map(account -> EmailHolder.heldBy(email, account.id()))
                .findFirst()
                .orElseGet(() -> EmailHolder.nobody(email));
    }

    @Override
    public void add(UserAccount account) {
        if (account.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes an account never saved");
        }
        if (accounts.containsKey(account.id())) {
            throw new IllegalStateException("an account with the ID is kept already, as the primary key refuses");
        }
        EmailAddress email =
                account.email().orElseThrow(() -> new IllegalArgumentException("a new account holds an address"));
        if (findEmailHolder(email).isHeldByAnotherThan(account.id())) {
            throw new RuleViolation(new EmailInUse());
        }
        saveInMemory(account);
        accounts.put(account.id(), account);
    }

    /**
     * Does nothing: an application test runs on one thread, so there is no second core to wait for.
     * {@code SeedAccountsChangeIT} tests the real lock.
     */
    @Override
    public void lockSeed() {
        // One thread holds the in-memory accounts, so no lock is needed.
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<AccountGeneration> findActiveGeneration(AccountId account) {
        throw new UnsupportedOperationException("the in-memory accounts don't read a generation alone");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<UserAccount> findByEmail(EmailAddress email) {
        throw new UnsupportedOperationException("the in-memory accounts don't load by address");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public ActiveAdmins readActiveAdminsUnderLock() {
        throw new UnsupportedOperationException("the in-memory accounts don't lock the active Admins");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<AdminNotice.Recipient> listActiveAdminRecipients() {
        throw new UnsupportedOperationException("the in-memory accounts don't read the Admins' addresses");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<UserAccount> findByLink(TokenHash link) {
        throw new UnsupportedOperationException("the in-memory accounts don't load by link");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<AccountId> listIdsDeactivatedUpTo(Instant cutoff) {
        throw new UnsupportedOperationException("the in-memory accounts don't find the deactivated");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<AccountId> listIdsWithOpenLinks() {
        throw new UnsupportedOperationException("the in-memory accounts don't find open links");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<AccountId> listIdsWithOldLinks(Instant cutoff) {
        throw new UnsupportedOperationException("the in-memory accounts don't find old links");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public void save(UserAccount account) {
        throw new UnsupportedOperationException("the in-memory accounts don't save a changed account");
    }
}
