# ADR-170: Spring MVC's exceptions are logged by their types and stack traces, never by their messages

- **Status:** Accepted; amended by ADR-171 and ADR-187
- **Date:** 2026-12-02

## Context

[NFR-19] keeps personal data out of every log line. [ADR-140] decision 5 already says the
contract's handler never logs an exception's message, and [ADR-150] decision 4 keeps a refused
call's exception off the line written when its audit record fails. A post-merge review of #180
found three lines that still carried Spring MVC's exception whole:

- `ContractErrorHandler`'s line for a status the contract doesn't list, at ERROR;
- its line for Spring's own server error, at ERROR;
- the line Spring's `ResponseEntityExceptionHandler` writes for a response already committed, at
  WARN, under the handler's own logger. It prints `"Response already committed. Ignoring: " + ex`,
  so the exception's class and message, with no stack trace.

Spring Framework 7.0.10's messages quote what they failed on. Read from its bytecode:

- A `TypeMismatchException`, `ConversionNotSupportedException` and
  `MethodArgumentConversionNotSupportedException` copy their cause's message into their own. A
  converter's `ConversionFailedException` reads `... for value [<the value>]`, and an editor's or a
  converter's own message may quote the text it refused.
- An `HttpMessageNotWritableException` reads `Could not write JSON: ` and Jackson's message, which
  carries the message of whatever failed while the answer was written, such as a value of the
  answer.
- A `ResponseStatusException` prints its reason, and an `ErrorResponseException` its problem's
  detail.
- A missing converter alone names only types.

[ADR-142] decision 5's last-resort `ErrorEndpoint` logs a 5xx, and a status the contract doesn't
list, at ERROR with its exception. What reaches it escaped every handler: an exception that has
no handler of its own and wraps a Spring MVC one, which the contract's handler matches by its
cause and then rethrows, or one a servlet filter raised. So the same messages reach that line.

A 500 from a bug is meant to say which bug it is. Its stack trace and its cause chain's types do
that; the messages don't add to it, and are where the values are.

## Decision

Decided on 2 December 2026.

1. **A value-free stand-in.** `web.ValueFreeException.of(exception)` mirrors an exception's
   chain. Each exception becomes one whose message is its class's name and whose stack trace is
   its own. Its cause and its suppressed exceptions are mirrored the same way, and a cause or
   suppressed exception already met ends the chain. A line that carries it still prints every
   frame and every `Caused by` type, and no message.
2. **`ContractErrorHandler`'s two ERROR lines carry the stand-in,** and name the exception's type
   in an `exception` key, as its other lines do. This enforces [ADR-140] decision 5. The handler
   also answers a converter's `HttpMessageConversionException`, such as Jackson's error for a type
   it refuses to write, with 500. Spring's own handler leaves that one out, so it reached
   `UnexpectedErrorHandler` whole, and Jackson's message names the answer's reference chain, a
   map's keys included.
3. **Spring's line for a response already committed gets the stand-in too.** The handler hands
   Spring's base `handleExceptionInternal` the stand-in, not the exception. Given a body, which the
   handler always passes, the base reads the exception only for that line. With a body, it sets
   no error attribute and builds no body from the exception. So the line names only types.
   `unreadableParameters`' own stand-in for Tomcat's exception is dropped, as this one covers it.
4. **`ErrorEndpoint`'s two ERROR lines carry the stand-in,** with the `exception` key. This
   amends [ADR-142] decision 5: a 5xx is logged at ERROR with its exception's types and stack
   trace, never its message.
5. **`KernelErrorHandler` and `UnexpectedErrorHandler` still log the exception whole.** What is
   expected to reach them is the kernel's error or a bug in our own code, whose message is ours
   and helps find it. `UnexpectedErrorHandler` takes any exception no earlier handler maps,
   though, so a library's exception that quotes a remote payload, such as an HTTP client's error
   that carries the response body, would reach it whole. The first trigger below names when that
   becomes likely.
6. **On these lines, the logs' `error.type` names the stand-in.** Logback takes a throwable's
   class, so `error.type` is `com.dispatchflow.web.ValueFreeException`, `error.message` holds the
   original exception's class name, and the `exception` key its simple name. This amends
   [ADR-164] decision 3's `error.type`, `error.message` and `error.stack_trace` row for these
   lines alone.
7. **Spring's resolvers keep their quoting lines off.** Spring's default resolver writes an
   exception it answers whole at WARN. Here it answers only once the contract's handler has failed,
   and Spring has already logged that failure with the handler's own exception, so its logger is
   held at ERROR. Spring MVC's other loggers write such an exception, and request and answer
   bodies, at DEBUG, so `org.springframework.web` is held at INFO, as [ADR-126]'s SQL loggers are,
   and raising the root level doesn't switch them on. `DispatchFlowApplicationIT` reads each level.

## Consequences

- **Easy:**
  - None of the lines this covers, the contract's handler's, the error endpoint's and Spring's
    committed-response line, quotes the request or the answer Spring failed to write.
  - The stack trace still points at the frame that threw, a converter or an editor included, and
    the `exception` key and each message name the types, so the bug can still be found.
- **Hard:**
  - A line no longer shows Spring's explanation, such as which property failed to convert. The
    stack trace and the types usually say it; the request's trace ID leads to the rest.
  - In the logs, the throwable's own type is `ValueFreeException`. Search on the `exception` key
    or the message, which carries the original type.
- **Cost:**
  - One package-private class of about 50 lines.
  - Eighteen tests: seven on the contract's handler, one on the error endpoint, run for two
    statuses, one over a real Tomcat, six on the stand-in, and three logger levels read in
    `DispatchFlowApplicationIT`. One test of the error endpoint now
    reads the type from the message and the `exception` key, not from the throwable's class.
- **Risk:**
  - **Spring's base handler could start to use the exception.** A Spring version could read it for
    something else, such as the error attribute it sets today only without a body. The
    committed-response tests would show a change to that line, and no test would show the rest.
  - **A failure inside the contract's handler.** Spring then writes `Failure in @ExceptionHandler`
    at WARN with the handler's own exception, which quotes no request, and its default resolver
    answers the original exception, whose WARN decision 7 holds off, or, for a
    `ResponseStatusException`, Spring's status resolver answers it first. Its answer reaches the
    error endpoint, which still answers the contract's `Problem`.
  - **The levels can be raised on purpose.** Each is a property, so an environment variable
    (`LOGGING_LEVEL_...`), Boot's `debug=true` or its `web` group can raise it, and
    `spring.mvc.log-resolved-exception=true` makes Spring's resolvers write `Resolved [...]` at
    WARN. Each is a choice to log what the request sent, never a default, and the printer
    alternative below has the same weakness.
  - **Tomcat's own line after a response is committed.** An exception that escapes every handler
    once the response is committed goes back through `TraceIdFilter` to Tomcat, which logs
    `Servlet.service() ... threw exception` at ERROR, with Spring's wrapper message and the root
    cause whole. A Spring MVC exception wrapped that way would quote its value there. Nothing in
    `web` builds such a wrapper today. This was so before this decision, and the fourth trigger
    below covers it.

## Alternatives considered

- **Redaction at the logging boundary.** Spring Boot 4.1 lets a custom stack-trace printer,
  named by `logging.structured.json.stacktrace.printer`, leave out the messages of every exception
  outside `com.dispatchflow`, and a members customizer could do the same to `error.message`. That
  would hold every logger to the rule at one point, as the optimizer's `logs.py` does for its
  validation errors ([ADR-165] decision 5). Rejected for now:
  - Spring's committed-response line carries no throwable, only its text, so it would still need
    the stand-in.
  - The printer is named by a property, which an environment variable can replace, the reason
    [ADR-164] decision 4 registers the scrubber in `spring.factories` instead. It shapes the JSON
    alone, so the text console of `just core-run` would still carry the messages.
  - Dropping the message of every exception outside `com.dispatchflow` on every line, Hibernate's
    and PostgreSQL's included, changes [ADR-164]'s output well beyond the three lines #301 found,
    and decision 5 keeps the bug handlers whole for now.
  - `LogScrubber` masks a field by its name, and can't tell a quoted value from a bug's message
    in an exception's text ([ADR-164] decision 4).
- **Scrubbing values out of messages with patterns,** such as `[...]` and quotes. Rejected: each
  library quotes in its own way, and a pattern that misses one leaks it.
- **Leaving the throwable off the line, and naming only its type.** Rejected: a 500 from a bug
  would lose the frame that threw.
- **The stand-in on every ERROR line,** `KernelErrorHandler`'s and `UnexpectedErrorHandler`'s
  included. Rejected for now: our own bugs would lose their messages, which only we write.

## Revisit when

- The first adapter lands whose HTTP or serialization library quotes a remote payload in its
  exceptions, such as #198's optimizer client, or a fourth call site needs the stand-in. Then the
  boundary printer above is weighed again.
- A module's own handler logs an exception that wraps a Spring MVC one. The stand-in then moves to
  `shared.adapter.in.web`, beside `Problems`, which a module may use and `web` may not be.
- A Spring version reads the exception in `handleExceptionInternal` for more than the
  committed-response line.
- A handler streams its answer, as #193's event stream will, so an exception that escapes after
  the response is committed becomes likely. `TraceIdFilter` should then hand Tomcat a value-free
  exception too.
- The logs move to a tool that redacts exception text itself.

[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-142]: ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md
[ADR-150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-165]: ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md
[NFR-19]: ../requirements/requirements.md#nfr-19
