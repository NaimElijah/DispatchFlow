package com.dispatchflow.access.application.api;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;

/**
 * Access's side of retiring a driver: Fleet's listener on {@code DriverRetired} calls it to take
 * the Driver role off the driver's account, keeping its other roles (FR-307, ADR-104). Removing the
 * role revokes the account's sessions, as every role change does (NFR-90); an account without the
 * role is left unchanged.
 *
 * <p>To Be Implemented.
 */
public interface RemoveDriverRole {

    /**
     * Removes the Driver role. Delivery of the event is at least once, so the call works in every
     * state of the account, and a repeat changes nothing (ADR-104).
     *
     * <p>To Be Implemented.
     *
     * @param driver the retired driver's account
     * @param call the listener's server step
     * @throws NotFound when no account has the ID
     * @throws com.dispatchflow.shared.application.StaleVersion when the account changed between its
     *     read and its save (BR-76); Fleet's listener adapter retries at once, up to three times
     *     (DL §11)
     */
    void remove(AccountId driver, CallContext call);
}
