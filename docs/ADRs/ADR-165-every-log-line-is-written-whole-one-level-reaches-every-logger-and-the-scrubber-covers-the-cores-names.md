# ADR-165: Every log line is written whole, one level and the warnings reach every logger, and the scrubber covers the core's names

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

[ADR-164] set how both services log, and #295 built it (#324). A review after the merge found every
decision holding in normal running. Five reviewers took part, and probes ran against the installed
versions: structlog 26.1.0, uvicorn 0.54.0, Pydantic 2.14.2, pydantic-settings 2.16.3 and Spring
Boot 4.1.2. They found these gaps:

- **A line the optimizer couldn't render leaked.** A field JSON can't hold made the optimizer drop
  the line: a dict keyed by a UUID or a tuple, or a value that refers to itself. The standard
  library's handler then printed its error report to stderr. The report holds every field of the
  record, and the exception being handled, a validation error's input included ([NFR-19]). A call
  with no message did the same. So does any line a handler can't write, such as one a console
  can't encode.
- **NaN and infinity broke the line, in both services.** Python's JSON and Spring Boot's writer
  each write them bare, and no strict JSON parser reads that.
- **The level stopped at uvicorn's loggers.** uvicorn sets its two loggers to INFO before it calls
  the factory. So `DISPATCHFLOW_LOG_LEVEL=ERROR` still wrote uvicorn's INFO lines, and `DEBUG`
  never wrote its DEBUG ones, though [ADR-164] decision 5 calls the setting the lowest level
  written.
- **Python's warnings went around logging,** as plain text with no trace ID. A NumPy division by
  zero is enough to raise one, and Pydantic's serializer warnings quote the value they met.
- **A validation error's location wrote some keys a client chose.** These keys pass as names a
  field could have:
  - an unknown key, sent to a model that forbids extra keys;
  - a key in a script other than Latin.
- **A dotted field was lost** when a field of the same name came after it, a dict bound to the
  request included.
- **An empty `DISPATCHFLOW_LOG_FILE` read as the working directory.** The service refused to start
  with an error naming that folder.
- **A library's line carried the time each handler formatted it,** so a local run's console and
  file disagreed.
- **The trace ID's binding lived in `http`,** which #189's worker may not import ([ADR-164]
  decision 5), so the worker would have to repeat the rule and the field's name.
- **The scrubber's list missed names the core's code gives personal values,** such as
  `customerContact` and `orderRecipient`, which hold phone numbers.
- **[ADR-164] decision 4 claimed too much.** It says no setting can shorten the list or remove the
  scrubber. No customizer setting can. But configuration can still go around the scrubber, by
  writing no JSON for it to see:
  - a console set back to Spring Boot's text pattern;
  - a `logging.config` of one's own.
- **[ADR-164] changed a rule that [ADR-093] moved into the tech stack** without saying so. The rule
  reads: "a log converter scrubs the fields the data inventory names".

Decided on 2 December 2026.

## Decision

1. **Every optimizer line is written whole, or replaced by one that holds no field's value.**
   - What JSON can't hold is written as follows:
     - a key that is no string, as its text;
     - NaN, infinity and minus infinity, as the strings `NaN`, `Infinity` and `-Infinity`, as Java
       writes them;
     - any other value, as its `repr()`, as structlog's renderer already did.
   - A line that still can't be written, such as one holding a value that holds itself, becomes
     one line that holds:
     - its time, level, logger and trace ID;
     - the message `A log line could not be written as JSON`;
     - the failure's type, as `error.type`.
   - When a handler can't write a line at all, such as to a console that can't encode it, it
     writes a line of the same kind to stderr, with the message `A log line could not be written`.
     This replaces the standard library's report.
2. **The core writes NaN and infinity as text too.** `LogScrubber` turns a non-finite `double` or
   `float` into its `toString()`. One value processor sees every member, and the masking already
   runs there.
3. **`DISPATCHFLOW_LOG_LEVEL` is the lowest level every logger writes.** uvicorn's loggers take the
   root's level, so uvicorn's `--log-level` no longer changes what is written. No handler writes
   below DEBUG, as before. At DEBUG, uvicorn 0.54 writes only a supervisor's line about a signal.
4. **A Python warning is a log line,** on the `py.warnings` logger at `WARN`. It names the
   warning's category, and the file and line that raised it. It never holds the warning's text.
5. **A validation error's location writes `*`** for:
   - the key of an `extra_forbidden` error, which the client chose;
   - any part that is not an ASCII identifier.

   A location can't tell a dict keyed by a client's text from a model's fields. So the guide's rule
   stands: no model keys a dict by request text.
6. **A plain field is placed before a dotted one.** A dotted field then joins a dict of the same
   name, a bound one included, or stays flat beside a plain value. Neither is lost.
7. **An empty `DISPATCHFLOW_LOG_*` variable reads as unset.**
8. **A library's line carries the time its record was created.**
9. **`adapters/inbound/logs.py` owns the trace ID's binding.** `bind_trace_id()` clears the context
   and binds `traceId`. The middleware calls it when a request starts, and #189's worker will call
   it when a job starts.
10. **The scrubber's list gains the names the core's code gives personal values:**
    - contact: `customerContact`, `orderRecipient`, `contact`, `contacts`, `newContact`;
    - people: `otherName`;
    - places: `access`, `lastPositions`, `fixes`, `locationPoint`, `newLocation`, `waypoints`;
    - credentials: `newHash`, `newTokenHash`;
    - free text and proofs: `comments`, `commentDue`, `photos`, `signatures`.

    Some generic words in the code also hold personal values, such as `at`, `from`, `to`, `text`,
    `point`, `number` and `next`. They stay off the list, because masking them would hide every key
    of that name. The rule that no personal value goes into a log covers them alone.
11. **No setting can remove the scrubber, but configuration can go around it.** Two changes write
    no JSON for it to see:
    - a console set back to Spring Boot's text pattern, which prints key-value pairs and MDC
      entries unmasked if the pattern holds `%kvp` or `%X`;
    - a `logging.config` of one's own.

    Either is a deliberate change by whoever runs the service. Only the local runs read as text
    ([ADR-164] decision 7), and their pattern prints neither. This corrects the wording of
    [ADR-164] decision 4.
12. **[ADR-164] decision 4 amends [ADR-093].** The converter that [ADR-093] moved into the tech
    stack is the JSON members customizer. The names it masks are its own list, which #251 checks
    against the data inventory.

## Consequences

- **Easy:**
  - No field can drop a line, or send its values to stderr in its place.
  - One setting sets the level of every line the optimizer writes.
  - #189's worker binds a job's trace ID with one call, by the same rule as a request.
- **Hard:**
  - A line replaced for a field it couldn't write loses its other fields. Its message and logger
    lead to its cause.
  - A warning's text is not in the log. Its category, file and line lead to it.
  - uvicorn's `--log-level` changes nothing; `DISPATCHFLOW_LOG_LEVEL` does.
  - A generic name holding a personal value is not masked.
- **Cost:** one walk over each optimizer line's fields before it is written.
- **Risk:** a library whose own message quotes a value still reaches the log through that message.
  The validation rule of [ADR-164] decision 9 covers Pydantic's and FastAPI's errors alone.

## Alternatives considered

- **Letting a line that can't be written fail loudly.** Rejected: the standard library catches the
  failure inside the handler and prints the record, which is the leak itself.
- **Python's `allow_nan=False`.** Rejected: it would replace the line instead of writing it.
- **`logging.captureWarnings(True)`.** Rejected: it writes the warning's text, which can quote a
  value.
- **Masking every member except the known keys, in the core.** Rejected:
  - it reverses [ADR-164] decision 4;
  - each new key would have to be added before anyone could read it.
- **Generic names on the list.** Rejected: they would mask keys that hold no personal value.
- **Failing the core's start when a deployed console isn't JSON.** Rejected: whoever can set that
  can also replace the whole logging configuration.
- **uvicorn's `--ws none`.** Rejected for now: no WebSocket library is installed, so no request can
  open one.
- **Declaring Starlette as a dependency of its own.** Rejected: FastAPI is built on it, and the
  optimizer imports Pydantic the same way.

## Revisit when

- A WebSocket library arrives, websockets or wsproto, for example through `uvicorn[standard]`.
  uvicorn's WebSocket lines carry the client's address, path and query, so pass `--ws none`, or
  route those lines.
- Spring Boot moves to 4.2. Compare the core's ECS line with the shape `logs.py` writes, not only
  `LogScrubberTest`.
- An asyncio task runs without being awaited, in #189 or later. asyncio's "Task exception was never
  retrieved" line writes the exception's text in its message. Apply the validation rule to it, or
  forbid such tasks.
- #251 finds personal fields that only a generic name holds. Weigh masking every member except the
  known keys.

[ADR-093]: ADR-093-the-implementation-plan-is-retired-and-a-roadmap-holds-the-dates.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[NFR-19]: ../requirements/requirements.md#nfr-19
