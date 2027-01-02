package com.dispatchflow.archfixture.zeta.gate.application.api;

/**
 * Rule 17: another class of the call's own module builds a call naming whatever caller it is given,
 * which the rule forbids. Besides {@code web.security}, only the call's own type may build one, as
 * its server step does, naming no one.
 */
public final class GateCalls {

    private GateCalls() {}

    /** A call naming the given caller. */
    public static GateCall naming(String user) {
        return new GateCall(user);
    }
}
