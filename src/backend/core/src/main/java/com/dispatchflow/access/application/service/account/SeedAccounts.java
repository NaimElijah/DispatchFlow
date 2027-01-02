package com.dispatchflow.access.application.service.account;

import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.application.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Stores an account for each entry on the shared list of seeded accounts, which only the {@code
 * dev} and {@code test} profiles import, so a local core and the integration tests have the Admin,
 * the Dispatcher and the demo day's Drivers that the stand-in session and the driver form name
 * (ADR-133, ADR-147). It is a server step: no one signs in to run it, so its audit records carry
 * {@code CallContext.serverStep}'s context.
 *
 * <p>It only adds (ADR-133 guard 2): an entry whose ID an account has already is skipped, and that
 * account keeps its state, roles and hash, so the seed is safe at every start. Each entry is stored
 * in a transaction of its own ({@link SeedAccountsChange}, ADR-063), and a refusal of one is
 * recorded naming the entry's account once that transaction has rolled back, as a use case's
 * refusal usually is, whoever runs it (ADR-149, ADR-150); the entries stored before it stay
 * stored. A list that names one ID or one address twice is wrong, and the seed stops before
 * storing any of it.
 */
public final class SeedAccounts {

    private final SeedAccountsChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the transaction that stores one entry's account
     * @param auditLog where a refused entry's record is written
     * @param clock the time a refused entry's record carries
     */
    public SeedAccounts(SeedAccountsChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Stores the account of every entry whose ID no account has yet.
     *
     * @param entries the list's entries, in the order to store them
     * @param call the server step's context, which every audit record carries
     * @return the IDs of the accounts stored now, in the order of the entries; empty when every
     *     entry was stored before
     * @throws IllegalStateException when two entries name one ID or one address, before any is
     *     stored, or when an entry's address is held by an account with another ID: the list is
     *     wrong
     * @throws com.dispatchflow.shared.RuleViolation with Access's {@code NoRoleGiven} when an entry
     *     names no role, or {@code EmailInUse} when another account took an entry's address while
     *     the seed ran, rethrown once its refused record is stored
     */
    public List<AccountId> seed(List<Entry> entries, CallContext call) {
        requireDistinct(entries);
        List<AccountId> stored = new ArrayList<>();
        for (Entry entry : entries) {
            boolean storedNow = Refusals.runAndRecordAnyRefusal(
                    auditLog,
                    call,
                    clock.now(),
                    List.of(AuditedRecord.of(entry.id())),
                    () -> change.storeIfNew(entry, call));
            if (storedNow) {
                stored.add(entry.id());
            }
        }
        return List.copyOf(stored);
    }

    /** The messages name a repeated ID, never a repeated address, which is personal (NFR-19). */
    private static void requireDistinct(List<Entry> entries) {
        Set<AccountId> ids = new HashSet<>();
        Set<EmailAddress> addresses = new HashSet<>();
        for (Entry entry : entries) {
            if (!ids.add(entry.id())) {
                throw new IllegalStateException("Two entries on the seeded list name the ID "
                        + entry.id().value());
            }
            if (!addresses.add(entry.email())) {
                throw new IllegalStateException(
                        "Two entries on the seeded list name one address, the second for the ID "
                                + entry.id().value());
            }
        }
    }

    /**
     * One entry on the shared list: the account's fixed ID, its roles, its address and its
     * language. It holds an address, so it prints redacted (NFR-19).
     *
     * @param id the account's fixed ID
     * @param roles its roles
     * @param email the address it signs in with
     * @param language its interface language
     */
    public record Entry(AccountId id, RoleSet roles, EmailAddress email, Language language) implements PersonalData {

        /** Checks every part is present. */
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(roles, "roles");
            Objects.requireNonNull(email, "email");
            Objects.requireNonNull(language, "language");
        }

        /**
         * A form that hides the address.
         *
         * @return {@code Entry[redacted]}
         */
        @Override
        public String toString() {
            return "Entry[redacted]";
        }
    }
}
