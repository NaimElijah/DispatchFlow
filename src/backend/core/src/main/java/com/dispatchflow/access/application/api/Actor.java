package com.dispatchflow.access.application.api;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The signed-in user a web call acts for, which a module's controller passes first to every
 * web-called use case that acts for a signed-in user (DL §2.1). The controller gets it from {@code
 * CurrentActor}, which {@code web} binds around the call (ADR-140). Checking the caller's role
 * against the operation's {@code x-capability} is not built yet, so until it is, a call reaches its
 * use case whatever roles the actor holds. A check that depends on the data, such as a driver's own
 * route, is the use case's (ADR-068).
 *
 * <p>In production code only {@code web.security} builds one ({@code ApplicationRules} rule 17),
 * from the request's principal and the chosen handler. Tests build their own, mostly through {@code
 * TestActors}. Sign-in is not built yet. Until it is, the principal is a stand-in session of a
 * seeded account (ADR-121, ADR-140, ADR-147). The stand-in fails closed: it exists only when the
 * active profiles are exactly {@code dev} or exactly {@code test}, and the core refuses to boot
 * with its configuration under any other profiles or in a deployed environment, which {@code
 * StandInGuardTest} proves. Through the stand-in, calls that take an actor work before sign-in
 * exists. Building sign-in deletes it.
 *
 * @param account the acting user's account
 * @param roles the roles the account held when its access token was issued; until sign-in is built,
 *     the roles of the stand-in's seeded account
 * @param callContext the call's audit context, which the use case writes its audit record with
 */
public record Actor(AccountId account, Set<ActorRole> roles, CallContext callContext) {

    /**
     * Checks that every part is present and that the call context names this account and a session,
     * and copies the roles.
     *
     * @throws IllegalArgumentException when the call context names another user, no user or no
     *     session
     */
    public Actor {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(roles, "roles");
        Objects.requireNonNull(callContext, "callContext");
        // The audit record names the user and session from the call context (NFR-93), so they
        // must be the acting account's own.
        if (!callContext.user().equals(Optional.of(account))
                || callContext.session().isEmpty()) {
            throw new IllegalArgumentException("the call context names another user or no session");
        }
        // EnumSet.copyOf refuses an empty collection that is not itself an EnumSet.
        roles = roles.isEmpty()
                ? Collections.unmodifiableSet(EnumSet.noneOf(ActorRole.class))
                : Collections.unmodifiableSet(EnumSet.copyOf(roles));
    }

    /**
     * Whether the actor holds a role that sees the whole company's work. A query that keeps a
     * driver to their own work asks this: to an actor without such a role it shows at most that
     * actor's own route (BR-02, BR-41, ADR-068).
     *
     * @return {@code true} for an Admin or a Dispatcher, who may also drive
     */
    public boolean isAdminOrDispatcher() {
        return roles.contains(ActorRole.ADMIN) || roles.contains(ActorRole.DISPATCHER);
    }
}
