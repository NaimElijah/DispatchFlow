package com.dispatchflow.access.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.SessionId;

/**
 * Whether an access token is still current: the generations it carries must be the stored ones, so
 * moving a generation revokes a token without a denylist (ADR-045, NFR-177). The security filter
 * and the event stream's heartbeat ask it (NFR-267). The answer may come from the revocation cache
 * (ADR-045).
 *
 * <p>To Be Implemented.
 */
public interface SessionValidity {

    /**
     * Whether the token's account and session generations are both the current ones.
     *
     * <p>To Be Implemented.
     *
     * @param account the token's account
     * @param accountGeneration the account generation the token carries
     * @param session the token's session
     * @param sessionGeneration the session generation the token carries
     * @return {@code true} when the account is active, the session live, and both generations equal
     *     the stored ones; {@code false} otherwise, an unknown account or session included
     */
    boolean isCurrent(AccountId account, long accountGeneration, SessionId session, long sessionGeneration);
}
