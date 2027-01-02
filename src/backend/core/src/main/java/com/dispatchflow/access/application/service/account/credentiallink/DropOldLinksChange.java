package com.dispatchflow.access.application.service.account.credentiallink;

import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactions of {@link DropOldLinks} (ADR-129): {@link #listAccountsWithOldLinks} lists the
 * accounts holding an old link, read-only, and {@link #apply} is one account's transaction: it
 * loads the account, drops its links sent more than {@code UserAccount.LINK_KEPT_FOR} before the
 * clock's instant, saves it, and writes its audit record naming the account (NFR-93).
 *
 * <p>To Be Implemented. It comes with the whole nightly retention run (ADR-121).
 */
@Transactional
public class DropOldLinksChange {

    private final UserAccountRepository accounts;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transactions.
     *
     * @param accounts where accounts are kept
     * @param clock the time the cutoff counts back from
     * @param auditLog where the audit records are written
     */
    public DropOldLinksChange(UserAccountRepository accounts, Clock clock, AuditLog auditLog) {
        this.accounts = accounts;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Returns the accounts holding a link sent {@code UserAccount.LINK_KEPT_FOR} ago or longer, by
     * the clock's instant, through {@code UserAccountRepository.listIdsWithOldLinks}.
     *
     * <p>To Be Implemented.
     *
     * @return their IDs, in any order
     */
    @Transactional(readOnly = true)
    public List<AccountId> listAccountsWithOldLinks() {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Drops one account's old links, and saves it.
     *
     * <p>To Be Implemented.
     *
     * @param account an account {@link #listAccountsWithOldLinks} listed
     * @param call the job's server step
     * @return whether the account dropped any link; {@code false} when nothing is left to drop, as
     *     when a new link or an anonymization dropped the links after the job listed the account
     * @throws StaleVersion when the account changed between its read and its save (BR-76); the job
     *     leaves it for the next night
     */
    public boolean apply(AccountId account, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
