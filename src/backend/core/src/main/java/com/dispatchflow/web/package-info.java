/**
 * The web concerns of the whole application rather than of one module (ADR-140). This package
 * holds:
 *
 * <ul>
 *   <li>the trace-ID filter, which also hands an exception that escaped every handler to Tomcat's
 *       error dispatch, and refuses with 400 a path Spring can't parse;
 *   <li>the call wrapper, which retries a call that lost a race and binds the call's holders;
 *   <li>the handler of requests that break the contract and of Tomcat's refusals of their
 *       parameters, which also writes the refused audit record of a changing call it refuses before
 *       its handler starts (ADR-150);
 *   <li>the handler of the kernel's errors, and {@code UnexpectedErrorHandler}, which answers an
 *       exception nothing else handled;
 *   <li>{@code ErrorEndpoint}, which answers every error Tomcat dispatches to the error path;
 *   <li>the strict reading of a request's JSON body, path, query and headers (ADR-212), and the
 *       size limit of a body a converter reads;
 *   <li>the {@code /api/v1} prefix of the generated operations, and the filter that marks the
 *       client API's answers as never stored;
 *   <li>{@code LogScrubber}, which masks the personal fields it knows by name in every JSON log
 *       line, a job's and a startup's lines included (ADR-164).
 * </ul>
 *
 * <p>{@code web.security} holds who the caller is. {@code web.stream} will hold the event stream,
 * and {@code web.e2e} the end-to-end tests' controls.
 *
 * <p>Nothing depends on {@code web}: it sits above the modules, and uses of them only their {@code
 * application.api} and {@code events}, besides the kernel, the root package and the frameworks.
 * What a module must reach sits below it, beside the kernel, in {@code shared.adapter.in.web} and
 * {@code shared.adapter.out.sse}. {@code ApplicationRules} rules 2, 11, 13 and 19 enforce this.
 */
@NullMarked
@ApplicationModule(
        allowedDependencies = {
            "shared",
            "shared :: *",
            "access :: api",
            "access :: events",
            "audit :: api",
            "fleet :: api",
            "fleet :: events",
            "liveops :: api",
            "liveops :: events",
            "messaging :: events",
            "orders :: api",
            "orders :: events",
            "planning :: api",
            "planning :: events"
        })
package com.dispatchflow.web;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
