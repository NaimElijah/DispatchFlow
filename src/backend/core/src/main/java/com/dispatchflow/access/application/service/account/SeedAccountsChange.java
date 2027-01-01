package com.dispatchflow.access.application.service.account;

import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.account.EmailHolder;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.application.Clock;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction that stores one seeded entry's account and its audit record, so the record
 * commits with the account it names (NFR-23, ADR-110, ADR-133 guard 4). It takes the seed's lock
 * first, so two cores that start at once on one database store each entry one after the other, and
 * the second finds the first's account. A refusal leaves it for {@link SeedAccounts}, which records
 * it once this transaction has rolled back (ADR-149).
 */
@Transactional
public class SeedAccountsChange {

    private final UserAccountRepository accounts;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the change.
     *
     * @param accounts where accounts are kept
     * @param clock the time each audit record carries
     * @param auditLog where the account's audit record is written
     */
    public SeedAccountsChange(UserAccountRepository accounts, Clock clock, AuditLog auditLog) {
        this.accounts = accounts;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Stores the entry's account, unless an account has its ID already.
     *
     * @param entry the entry
     * @param call the server step's context, which the audit record carries
     * @return whether the account was stored now; {@code false} when an account had the ID, which
     *     is left as it is
     * @throws IllegalStateException when an account with another ID holds the entry's address
     * @throws com.dispatchflow.shared.RuleViolation with Access's {@code NoRoleGiven} when the entry
     *     names no role, or {@code EmailInUse} when another account took the address after it was
     *     read
     */
    public boolean storeIfNew(SeedAccounts.Entry entry, CallContext call) {
        accounts.lockSeed();
        if (accounts.find(entry.id()).isPresent()) {
            return false;
        }
        EmailHolder holder = accounts.findEmailHolder(entry.email());
        if (holder instanceof EmailHolder.HeldBy heldBy) {
            // The address stays out of the message: it is personal (NFR-19). The IDs find the rows.
            throw new IllegalStateException("The seeded account " + entry.id().value()
                    + " can't be stored: account " + heldBy.account().value()
                    + " holds its address, so the seeded list is wrong");
        }
        UserAccount account = UserAccount.open(entry.id(), entry.email(), entry.roles(), entry.language(), holder);
        accounts.add(account);
        auditLog.recordSuccess(call, clock.now(), List.of(AuditedRecord.of(entry.id())));
        return true;
    }
}
