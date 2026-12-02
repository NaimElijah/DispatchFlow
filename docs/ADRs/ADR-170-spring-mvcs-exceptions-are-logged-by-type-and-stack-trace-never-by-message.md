# ADR-170: Spring MVC's exceptions are logged by their types and stack traces, never by their messages

- **Status:** Accepted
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
list, at ERROR with its exception. What reaches it escaped every handler: a module's exception
that wraps a Spring MVC one, which the contract's handler matches by its cause and then rethrows,
or one a servlet filter raised. So the same messages reach that line.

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
   in an `exception` key, as its other lines do. This enforces [ADR-140] decision 5.
3. **Spring's line for a response already committed gets the stand-in too.** The handler hands
   Spring's base `handleExceptionInternal` the stand-in, not the exception. Given a body, which the
   handler always passes, the base reads the exception only for that line. With a body, it sets
   no error attribute and builds no body from the exception. So the line names only types.
   `unreadableParameters`' own stand-in for Tomcat's exception is dropped, as this one covers it.
4. **`ErrorEndpoint`'s two ERROR lines carry the stand-in,** with the `exception` key. This
   amends [ADR-142] decision 5: a 5xx is logged at ERROR with its exception's types and stack
   trace, never its message.
5. **`KernelErrorHandler` and `UnexpectedErrorHandler` still log the exception whole.** What
   reaches them is the kernel's error or a bug in our own code, whose message is ours and helps
   find it.

## Consequences

- **Easy:**
  - No line about a request Spring MVC failed on quotes the request, or the answer it failed to
    write.
  - The stack trace still points at the frame that threw, a converter or an editor included, and
    the `exception` key and each message name the types, so the bug can still be found.
- **Hard:**
  - A line no longer shows Spring's explanation, such as which property failed to convert. The
    stack trace and the types usually say it; the request's trace ID leads to the rest.
  - In the logs, the throwable's own type is `ValueFreeException`. Search on the `exception` key
    or the message, which carries the original type.
- **Cost:**
  - One package-private class of about 50 lines.
  - Twelve tests: five on the contract's handler, one on the error endpoint, run for two
    statuses, and six on the stand-in. One test of the error endpoint now reads the type from the
    message and the `exception` key, not from the throwable's class.
- **Risk:**
  - **Spring's base handler could start to use the exception.** A Spring version could read it for
    something else. The committed-response test, and every status test of the handler, would show
    that.
  - **Spring's own `Failure in @ExceptionHandler` WARN** logs an exception that a handler threw
    instead of the one it was handling. None of ours does that.

## Alternatives considered

- **Redaction at the logging boundary,** in [ADR-164]'s `LogScrubber` or a custom stack-trace
  printer. Rejected:
  - Spring's committed-response line carries no throwable, only its text.
  - The scrubber masks a field by name, and can't tell a quoted value from a bug's message in an
    exception's text ([ADR-164] decision 4).
- **Scrubbing values out of messages with patterns,** such as `[...]` and quotes. Rejected: each
  library quotes in its own way, and a pattern that misses one leaks it.
- **Leaving the throwable off the line, and naming only its type.** Rejected: a 500 from a bug
  would lose the frame that threw.
- **The stand-in on every ERROR line,** `KernelErrorHandler`'s and `UnexpectedErrorHandler`'s
  included. Rejected for now: our own bugs would lose their messages, which only we write.

## Revisit when

- A Spring or library exception that quotes a request's value reaches `UnexpectedErrorHandler` or
  `KernelErrorHandler`.
- A Spring version reads the exception in `handleExceptionInternal` for more than the
  committed-response line.
- The logs move to a tool that redacts exception text itself.

[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-142]: ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md
[ADR-150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[NFR-19]: ../requirements/requirements.md#nfr-19
