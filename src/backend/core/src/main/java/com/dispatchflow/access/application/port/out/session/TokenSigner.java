package com.dispatchflow.access.application.port.out.session;

/**
 * Signs access tokens as ES256 JWTs with Nimbus JOSE + JWT (ADR-045, ADR-069, TS §6.4). The signing
 * key is a secret and stays in the adapter. It signs whatever {@link AccessClaims#expiresAt()} the
 * use case set.
 *
 * <p>The access token's lifetime is NFR-86's 15 minutes. Once sign-in is built, and until refresh
 * is built too, the {@code dev} profile alone may set a longer one (ADR-121). Unless {@code dev} is
 * then the only active profile, the core refuses to boot with any other lifetime, a refusal that
 * sign-in's tests check. Building refresh deletes the dev allowance, so from then on every profile
 * refuses any other lifetime.
 *
 * <p>To Be Implemented.
 */
public interface TokenSigner {

    /**
     * Signs an access token.
     *
     * <p>To Be Implemented.
     *
     * @param claims what the token says
     * @return the signed token
     */
    SignedToken sign(AccessClaims claims);

    /**
     * Replaces the signing key with a new one after a restore, and removes the old key from the
     * accepted set at once, with no overlap of two keys, so every access token signed before is
     * refused (NFR-272, ADR-045). ADR-069 allows an overlap only for an ordinary rotation, which
     * this is not.
     *
     * <p>To Be Implemented.
     */
    void rotateKey();
}
