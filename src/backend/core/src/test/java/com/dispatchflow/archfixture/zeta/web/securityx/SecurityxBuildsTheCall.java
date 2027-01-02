package com.dispatchflow.archfixture.zeta.web.securityx;

import com.dispatchflow.archfixture.zeta.gate.application.api.GateCall;

/**
 * Rule 17: a class of {@code web.securityx}, a package whose name only begins like
 * {@code web.security}'s. The rule must not take the one package for the other, so it flags this
 * class.
 */
public final class SecurityxBuildsTheCall {

    GateCall call() {
        return new GateCall("dispatcher");
    }
}
