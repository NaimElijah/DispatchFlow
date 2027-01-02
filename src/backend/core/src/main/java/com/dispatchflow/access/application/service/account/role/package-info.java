/**
 * The use cases that change an account's roles (DL §4.1, §17): an Admin's change of a user's roles,
 * and Fleet's removal of the Driver role when a driver retires, which keeps the account's other
 * roles. A change of roles revokes the account's tokens (NFR-90), and roles left as they were
 * revoke nothing. Once the revocation cache is built, each use case evicts the account from it
 * after the commit of a change (ADR-045). These use cases sit beneath the account's use cases
 * (ADR-125).
 */
@NullMarked
package com.dispatchflow.access.application.service.account.role;

import org.jspecify.annotations.NullMarked;
