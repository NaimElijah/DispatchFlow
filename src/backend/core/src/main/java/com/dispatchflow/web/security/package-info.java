/**
 * Who the caller is, for every request (ADR-140 decisions 3, 4 and 7, ADR-147). It sets the
 * request's one principal: from the stand-in session of a seeded account until sign-in is built,
 * then from the access token (#199). Its access interceptor checks every handler under {@code
 * /api}: it builds the caller of a call to an annotated handler method, and answers 401 {@code
 * ACCESS_TOKEN_REFUSED}, with exactly {@code WWW-Authenticate: Bearer}, to a call with no
 * principal, a CORS preflight aside. Once the role check is built (#171, ADR-068), it answers that
 * check's 403 too. Only this package builds an {@code Actor} ({@code ApplicationRules} rule 17).
 *
 * <p>Its guard refuses to boot when the stand-in's configuration is set under any profiles but
 * exactly {@code dev} or exactly {@code test}, and when one of those two is active in a deployed
 * environment.
 */
@NullMarked
package com.dispatchflow.web.security;

import org.jspecify.annotations.NullMarked;
