# ADR-164: Both services log one JSON shape carrying the trace ID, the core masks named personal fields, and local runs read as text

- **Status:** Accepted; extended by ADR-187; amended by ADR-165 and ADR-170
- **Date:** 2026-12-01

## Context

[NFR-19] keeps personal data out of every log, [NFR-156] counts everything the data inventory
lists as personal under it, and [NFR-20] asks every service for structured logs carrying a
correlation id across every hop. The tech stack's §16 *Correlation* row brings the log IDs into the
Alpha. Issue #295 found that only part of this was built:

- **The core** writes one ECS JSON line per event to the console, with the request's `traceId` in
  the MDC ([ADR-140] decision 8). The scrubber that [TS §6]'s *Observability* row decided on was
  never built, so a personal value put into an SLF4J key-value pair or the MDC reached the line as
  it was. `logs/` held nothing, and `just core-run` printed long JSON lines that are hard to read.
- **The optimizer** had no logging setup. Its lines would have been uvicorn's plain text with no
  trace ID. [TS §7] adopts structlog only at the Pilot.

Facts that shaped the choices:

- Spring Boot 4.1.2 applies every `StructuredLoggingJsonMembersCustomizer` that
  `META-INF/spring.factories` lists, besides those `logging.structured.json.customizer` names. A
  customizer's value processor sees every member's path, at every depth, before it is written. The ECS formatter writes the MDC and then the key-value pairs
  at the top level, and nests a dotted key; the Logstash and GELF formatters keep it flat. Spring
  checks a value processor declared as a named
  class against the member's path rather than its value, so only a lambda sees every member.
- A logback converter, the word [TS §6] used, works on a pattern layout, which the structured
  encoder doesn't use.
- The root test folder holds exactly 20 files, so a 21st there would split it under [ADR-125],
  moving shared helpers that 64 test files import. `web` holds the trace-ID filter and 6 of the
  core's 8 loggers, and its folders held 17 and 16 files before this change.
- uvicorn's command line applies its own logging configuration before it calls the app factory.
  With `--reload`, which `just optimizer-run` and the Compose dev stack use ([ADR-151] decision 4),
  a watcher process starts the server and never imports the app.
- uvicorn runs each request in its own asyncio task, and logs a request that crashed after the app
  has returned, in that same task. The task starts from a copy of whatever context the connection's
  callback ran in, which can still hold an earlier request's values (cpython#140947).
- [ADR-131] keeps the solver worker apart from `http`, so that a process started with `spawn` loads
  neither FastAPI nor Pydantic.
- In the core, the application layer may use only the JDK and JSpecify, so it already has no
  logger. In the optimizer, nothing in `application` logs.

## Decision

Decided on 1 December 2026.

1. **structlog comes into the Alpha**, moved from the Pilot, for the optimizer's logs. Its
   dependency check:
   - **Replaces:** nothing that exists. Without it, the optimizer's lines are uvicorn's text with
     no trace ID.
   - **Maintenance:** 26.1.0 was released on 6 June 2026. It ships two or three releases a year,
     has an OpenSSF Scorecard of 8.1, and OSV lists no advisory against it.
   - **Licence:** `MIT OR Apache-2.0`. It has no runtime dependency on Python 3.14, and it sends
     nothing anywhere ([NFR-209]).
   - **Why not the standard library alone:** `logging` with a hand-written JSON formatter would
     need its own versions of several things structlog has: binding that survives `await`
     (`structlog.contextvars`), one processor chain that also renders uvicorn's and the standard
     library's records (`ProcessorFormatter`), exception rendering into fields, and a readable
     console renderer.
   - **Pin:** `structlog>=26.1.0`, at least three days old ([ADR-046]).
2. **pydantic-settings is adopted now**, as [TS §7] already places it in the Alpha and the
   optimizer's `CLAUDE.md` requires.
   - **Replaces:** parsing `os.environ` by hand. It validates the settings at startup and fails
     fast on a bad value.
   - **Maintenance:** the Pydantic team, with eight releases in eight months. Its one advisory,
     GHSA-4xgf-cpjx-pc3j, was fixed in 2.14.2 and concerns a secrets folder, which we don't use.
   - **Licence:** MIT. It adds one new transitive dependency, python-dotenv 1.2.4 (BSD-3-Clause).
     No settings class sets `env_file`, so no `.env` file is ever read.
   - **Pin:** `pydantic-settings>=2.16.3`.
3. **Both services write the same ECS 8.11 field names**, so one search finds a request's lines in
   both:

   | Field | Holds |
   |---|---|
   | `@timestamp` | The instant, in UTC |
   | `log.level` | `TRACE`, `DEBUG`, `INFO`, `WARN` or `ERROR`; Python's `WARNING` is written `WARN` and its `CRITICAL` `ERROR` |
   | `log.logger` | The logger's name |
   | `message` | The text, which never holds a value from a request |
   | `traceId` | The request's W3C trace-id, 32 lower-case hex digits |
   | `service.name` | `dispatchflow-core` or `dispatchflow-optimizer` |
   | `error.type`, `error.message`, `error.stack_trace` | An exception's class, message and stack trace; a validation error's message names each error's location and type, never its input, and writes `*` for a location part no field could be named, such as a dict key |
   | `ecs.version` | `8.11` |

   - A key-value pair's dotted key nests in both services, as the core's ECS formatter does. In the
     optimizer, a field that would overwrite one of the line's own members (`@timestamp`, `log`,
     `service`, `message`, `error` or `ecs`) is written under `labels.<name>` instead.
   - The core's MDC adds `accountId` and `sessionId` ([ADR-147]).
   - The optimizer's request line adds `http.request.method`, `http.route`,
     `http.response.status_code` and `event.duration`, in nanoseconds.
4. **The core masks every JSON member named on one list, as a backstop.**
   - `web.LogScrubber` is a `StructuredLoggingJsonMembersCustomizer`, registered in the core's
     `META-INF/spring.factories`. A property would let an environment variable replace it, and the
     masking would stop with no sign. It applies to the console and to a file alike, in every
     structured format.
   - It replaces with `[redacted]`, the word a `PersonalData` value's `toString()` already prints,
     the value of every member whose own name is on its list, or ends in one of seven stems with or
     without a plural: `phone`, `email`, `address`, `password`, `token`, `secret` and `note`. So
     `customerPhone`, `phones` and `newEmail` are caught, while `name` matches only whole, so
     `solverName` and `hostname` stay readable. It matches the last part of a dotted key, nested or
     flat, ignoring case, `_` and `-`. A list or an object under such a name is replaced whole.
   - It spares only the ECS formatter's own `service.name`, `service.node.name` and
     `process.thread.name`.
   - The list lives in the class, not in a property, so no setting can shorten it either. It starts from
     [NFR-19]'s examples and the core's `PersonalData` types, and #251 checks it against the data
     inventory. Bare `reason`, `detail` and `subject` stay off it, because the error handlers log
     them as value-free codes.
   - It can't read a message's text or an exception's message. The rule therefore stays that no
     personal value goes into either; `src/backend/CLAUDE.md` holds the guide.
   - **This amends [ADR-140] decision 1.** Its table of what `web` holds gains the scrubber of
     every JSON line, a job's and a startup's included. Nothing depends on it: Spring loads it by
     name.
5. **The optimizer renders every line through structlog.**
   - `adapters/inbound/logs.py` configures it from plain values, and imports only the standard
     library and structlog, so #189's worker can call it without loading FastAPI or Pydantic
     ([ADR-131]). `adapters/inbound/http/settings.py` reads `DISPATCHFLOW_LOG_FORMAT`,
     `DISPATCHFLOW_LOG_FILE` and `DISPATCHFLOW_LOG_LEVEL`, which defaults to INFO, and `create_app()`
     calls the setup first. An import-linter contract keeps the worker and the setup from importing
     `http`, FastAPI, Starlette, uvicorn or Pydantic. This extends [ADR-131], whose rule had no
     check.
   - The standard library's records, uvicorn's included, go through `ProcessorFormatter`. uvicorn's
     loggers hand their records to the root logger, and its access logger is silenced. No handler
     takes a record below DEBUG, so uvicorn's `--log-level trace` can't write a request's scope.
   - The readable console prints a stack trace's frames without their local variables, which could
     hold a request's values.
   - The service writes one line of its own per request, at INFO, or at DEBUG for `/health/*`.
     - `http.route` is the matched route's template, and an unmatched request logs no path, since
       the client chose that text.
     - The line never holds the client's address, the query string, a header or a body: a solve's
       locations are customers' places. A method that HTTP doesn't define is written `_OTHER`, as
       OpenTelemetry's semantic conventions write it.
   - A pure ASGI middleware takes the trace-id of a valid `traceparent`, by the core's `Traceparent`
     rules, or makes a fresh one. The header itself is never logged.
   - import-linter keeps structlog out of `domain` and `application`, and the standard library's
     `logging` out of `application` (decision 11).
6. **The optimizer clears the trace ID when a request starts, not when it ends.**
   - uvicorn logs a crashed request's "Exception in ASGI application" after the app has returned,
     in the request's own task. A binding reset when the request ended would leave that line, the
     one most needed, without the ID.
   - Nothing leaks into the next request's lines. Each request runs in its own task, which the
     middleware starts by clearing, since uvicorn copies the context the connection's callback ran
     in. A thread-pool endpoint runs in a copy of the request's context, so its lines carry the ID.
     A line that uvicorn's protocol writes between two requests, such as a refused malformed
     request, may carry the previous request's ID: a wrong correlation, holding no data.
   - The core keeps clearing its MDC when a request ends, because Tomcat reuses its threads.
7. **Local runs read as text, and only they do.**
   - `just core-run` and `just optimizer-run` show readable console lines carrying the trace ID.
     They also write the deployed services' JSON to `logs/core.log` and `logs/optimizer.log`, which
     git ignores and which roll at 10 MB.
   - For the core, `TestDispatchFlowApplication` pins an empty `logging.structured.format.console`,
     `logging.pattern.correlation=%correlationId{traceId(32)}` and
     `logging.structured.format.file=ecs`. The justfile's `[env]` attribute sets `LOGGING_FILE_NAME`.
   - For the optimizer, the justfile sets `DISPATCHFLOW_LOG_FORMAT=console` and
     `DISPATCHFLOW_LOG_FILE`.
   - A variable carries each path, so a path that holds a space survives PowerShell and the Maven
     plugin.
   - Compose, the images and the tests keep JSON on the console.
   - The core's text console prints no key-value pairs, because the scrubber only sees JSON. The
     fields are read in the file.
   - The text consoles don't escape control characters, so a value could break a line or move the
     cursor. That is accepted: they run only on a developer's own machine, and every JSON line
     escapes them.
8. **The reloader's own lines stay as uvicorn's text, in development only.** Under `--reload`, the
   watcher never loads the app, so its few lines about watching and reloading keep uvicorn's
   format. They carry no request data, and the image runs no reloader, so every production line is
   JSON.
9. **The optimizer gets no scrubber of its own.** It logs no request data: no body, and the route's
   template rather than the path. A validation error from pydantic or FastAPI quotes the input it
   refused, so its message and its stack trace are written from each error's location and type
   alone. That holds when the validation error is a cause, a context or an exception group's
   member, at any depth, and on the readable console too.
10. **The trace ID crosses to the optimizer through the two issues that build each end,** as #295
    sets out:
    - #198's optimizer client sends the request's trace ID in `traceparent` ([ADR-140] decision 8);
    - #189's worker calls `configure_logging` and receives the trace ID with the job. A worker
      logs to the console only: the standard library's rotating file can't be shared between
      processes, and only the HTTP process writes `logs/optimizer.log`.
11. **The application layer logs nothing, in either service.** An adapter logs from a use case's
    outcome or error. So a log line's fields are always set where structlog or SLF4J is at hand:
    the optimizer's application can't import either, and the core's application already uses only
    the JDK and JSpecify.

## Consequences

- **Easy:**
  - One search by `traceId` or `log.level` reads both services.
  - A personal value logged by name never reaches a line, on the console or in a file.
  - A local run is readable, and its JSON is still at hand in `logs/`.
- **Hard:**
  - A new personal field must add its name to `LogScrubber`. Nothing but review and #251's check
    against the inventory catches one that is missed.
  - A developer reads a line's fields in `logs/`, not on the local console.
- **Cost:**
  - Two Python dependencies and python-dotenv, all free.
  - The scrubber runs one hash lookup and up to 14 suffix checks per member of each line.
- **Risk:**
  - Spring Boot 4.2's upgrade in January could change the customizer's API. `LogScrubberTest`
    runs Spring's own encoder, so it would catch that.
  - uvicorn decides when its access line is written by whether its logger has a handler. A version
    that changes that test could start writing the line again. The test of the silenced access
    logger would show it.

## Alternatives considered

- **A logback converter, as [TS §6] worded it.** Rejected: a converter works on a pattern layout,
  not on the structured encoder that writes the JSON.
- **The scrubber in the root package, as #295 suggested.** Rejected: its test would split the root
  test folder under [ADR-125] and move the helpers that 64 test files import.
- **Matching any part of a name.** Rejected: it would mask `solverName` and `hostname`. Only the
  seven stems match as an ending.
- **Exact names alone.** Rejected: every compound name, such as `customerPhone`, and every plural
  would need its own entry.
- **The list, or the scrubber's registration, in a property.** Rejected: an environment variable
  could shorten the list, or replace the scrubber.
- **Standard-library logging in the optimizer's application layer, with fields through `extra`.**
  Rejected: the core's application has no logger either, and adapters already see every outcome.
- **Sparing the formatter's whole objects.** Rejected: a dotted key such as `error.phone` would
  pass unmasked.
- **structlog's default names in the optimizer.** Rejected: the level and the message would sit
  under different names in each service.
- **Keeping uvicorn's access line, rendered as JSON.** Rejected: its fields stay in the text, with
  the caller's address and the raw path, and a test through `TestClient` never sees it.
- **A uvicorn `--log-config` file, so that the watcher writes JSON too.** Rejected: a second logging
  configuration to keep in step, for a few development-only lines.
- **Compose Watch's `sync+restart` in place of `--reload`.** Rejected: it reopens [ADR-151]
  decision 4.
- **Clearing the trace ID when a request ends, as #295 first said.** Rejected: uvicorn's line for a
  crashed request would lose it.
- **Key-value pairs on the local console, through logback's `%kvp`.** Rejected: the pattern console
  bypasses the scrubber.

## Revisit when

- The Pilot brings the OpenTelemetry Collector's redaction processor ([TS §16]). Decide then
  whether the core's scrubber stays as a second backstop.
- Spring Boot moves to 4.2. Run `LogScrubberTest` first.
- The optimizer logs a field taken from a request. Give it a scrubber too.
- A log pipeline reads the Compose dev stack's logs. Give the reloader a JSON configuration.
- uvicorn stops giving each request its own task, or changes how it decides to write its access
  line. Check again when the trace ID is cleared, and that the access line stays silent.
- OpenTelemetry instrumentation arrives in either service. Keep `traceId` as the shared field,
  mapping the agent's own key to it, and let the span context replace `TraceMiddleware` and
  `TraceIdFilter`.
- A second concern that spans the whole process, outside the web, needs a home in the core. Decide
  where such concerns live, rather than adding them to `web`.

[ADR-046]: ADR-046-renovate-replaces-dependabot-and-targets-dev.md
[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-131]: ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-147]: ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md
[ADR-151]: ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md
[NFR-19]: ../requirements/requirements.md#nfr-19
[NFR-20]: ../requirements/requirements.md#nfr-20
[NFR-156]: ../requirements/requirements.md#nfr-156
[NFR-209]: ../requirements/requirements.md#nfr-209
[TS §6]: ../architecture/tech_stack.md#6-core-service-java
[TS §7]: ../architecture/tech_stack.md#7-optimization-service-python
[TS §16]: ../architecture/tech_stack.md#16-observability-and-alerting
