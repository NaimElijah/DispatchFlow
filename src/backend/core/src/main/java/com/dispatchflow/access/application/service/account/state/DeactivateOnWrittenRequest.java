package com.dispatchflow.access.application.service.account.state;

import com.dispatchflow.access.application.port.out.RevocationCache;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;

/**
 * The server step that deactivates an Admin account a written request names, and ends its sessions
 * (FR-346). A named team member runs it, as they run {@code CreateAdminOnWrittenRequest} (FR-292).
 * It is not held to the minimum of two active Admins, so it can deactivate the last one (an
 * exception to FR-174 and BR-19). Like any deactivation it voids every open link (NFR-224). The
 * change moves the account's generation and raises {@code SessionsRevoked}, so every token issued
 * before is refused at once (NFR-177); the step evicts the account from the revocation
 * cache after its commit (ADR-045).
 *
 * <p>The step reads the account at a prompt that does not echo it (FR-393), and its audit record
 * holds the account ID only (FR-409).
 *
 * <p><b>The transaction.</b> {@link DeactivateOnWrittenRequestChange} holds it: the deactivation,
 * its save and the audit record. After its commit, the step evicts the account from the revocation
 * cache (ADR-129).
 *
 * <p>To Be Implemented.
 */
public final class DeactivateOnWrittenRequest {

    private final RevocationCache revocationCache;
    private final DeactivateOnWrittenRequestChange change;

    /**
     * Creates the step.
     *
     * @param revocationCache the token check's cache, evicted after a change
     * @param change the transaction that deactivates the Admin account
     */
    public DeactivateOnWrittenRequest(RevocationCache revocationCache, DeactivateOnWrittenRequestChange change) {
        this.revocationCache = revocationCache;
        this.change = change;
    }

    /**
     * Deactivates the Admin account.
     *
     * <p>To Be Implemented.
     *
     * @param account the Admin account the request names
     * @param call the step's server context
     * @throws RuleViolation with {@code AccountDeactivated} or {@code AccountAnonymized} when the
     *     account is not active; {@code NotAnAdmin} when it holds no Admin role
     * @throws NotFound when no account has the ID
     * @throws StaleVersion when the account changed between its read and its save (BR-76)
     */
    public void deactivate(AccountId account, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
