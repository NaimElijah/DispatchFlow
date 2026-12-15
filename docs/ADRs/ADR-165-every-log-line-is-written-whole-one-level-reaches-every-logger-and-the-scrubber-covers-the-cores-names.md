# ADR-165: Every log line is written whole, one level and the warnings reach every logger, and the scrubber covers the core's names

- **Status:** Accepted; extended by ADR-181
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
  never wrote its DEBUG ones, though the README and `LogSettings` call the setting the lowest level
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

The review of the fixes found more of the same kind:

- **A flat structured format went around the scrubber.** The scrubber matched only a dotted key's
  last part. ECS nests `phone.number` and masks the object under `phone`, but Logstash and GELF
  write it as one member, which passed unmasked.
- **The core's 400 line wrote a client's own key.** The pointer of an unknown or repeated property
  ends in the key the client typed, and the line wrote it.
- **A validation error passed as a field or a message was written by its text,** which quotes the
  input. A validated call reports an unknown keyword as `unexpected_keyword_argument`, which the
  location rule missed.
- **The line standing in for an unrenderable one named the rendering failure as `error.type`,** so
  a crash logged with such a field was counted under the wrong error.

Decided on 2 December 2026.

## Decision

1. **Every optimizer line is written whole, or replaced by one that holds no field's value.**
   - What JSON can't hold is written as follows:
     - a key that is no string, as its text;
     - NaN, infinity and minus infinity, as the strings `NaN`, `Infinity` and `-Infinity`, as Java
       writes them;
     - an exception, as the line's own error would be (decision 5);
     - any other value, as its `repr()`.
   - A line that still can't be written, such as one holding a value that holds itself, becomes
     one line that holds:
     - its time, level, logger and the trace ID bound to the context;
     - the message `A log line could not be written as JSON`;
     - the type of the exception the line was logged with, if any, as `error.type`: a class name
       holds no value, and a search by the error still finds the line;
     - the failure's type, as `labels.write_error`.
   - When a handler can't write a line at all, such as to a console that can't encode it, it
     writes a line of the same kind to stderr, with the message `A log line could not be written`.
     This replaces the standard library's report.
2. **The core writes NaN and infinity as text too.** `LogScrubber` turns a non-finite `double` or
   `float` into its `toString()`. One value processor sees every member, and the masking already
   runs there. It is the step that writes each member, not a second concern of the whole process,
   so [ADR-164]'s trigger for deciding where such concerns live has not fired.
3. **`DISPATCHFLOW_LOG_LEVEL` is the lowest level every logger writes.** uvicorn's loggers take the
   root's level, so uvicorn's `--log-level` no longer changes what is written. No handler writes
   below DEBUG, as before. In the process this setting configures, uvicorn 0.54 writes nothing at
   DEBUG: its one DEBUG line belongs to the `--workers` supervisor, which never loads the app.
4. **A Python warning is a log line,** on the `py.warnings` logger at `WARN`, with the message `A
   Python warning was raised`. Its category, and the file and line that raised it, go into the
   fields `warning.category`, `warning.file` and `warning.line`. It never holds the warning's text.
   The setup installs the process's warning hook, so it runs first in a process, outside any
   `warnings.catch_warnings` block: a worker calls it before it imports a solver.
5. **A validation error never writes its input,** in JSON and on the readable console alike.
   - Its location writes `*` for:
     - the key of an `extra_forbidden` or an `unexpected_keyword_argument` error, which the client
       chose;
     - any part that is not an ASCII identifier of at most 64 characters.
   - It may reach a line as the line's own error, as a field, as the event, or as a record's message
     or argument, and inside a list, tuple, set or dict in any of those. Each is written by its
     errors' locations and types. An exception whose `errors()` can't be read is written by its
     type alone. Inside any other object, a validation error is that object's own `repr()`, which
     the guide's rule keeps out: an exception goes into a log as the line's error or a field.
   - A location can't tell a dict keyed by a client's text, typed extra keys or `**kwargs` from a
     model's fields. So the guide's rule stands: no model takes any of them from a request.
6. **Each field is placed at the key it ends up under, in one pass:** plain keys first, dotted ones
   by depth, a field named like one of the line's members under `labels`. A dotted field then joins
   a dict of the same name, a bound one included, or stays flat beside a plain value. Neither is
   lost.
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
11. **No setting can remove the scrubber, and every structured format sees it.** A flat format's
    member is masked when any part of its dotted name is personal, as ECS masks the object under
    that part. Configuration can still go around the scrubber, by writing text instead of JSON:
    - a console or a file set to Spring Boot's text pattern, which prints key-value pairs and MDC
      entries unmasked if the pattern holds `%kvp` or `%X`;
    - a `logging.config` of one's own.

    Either is a deliberate change by whoever runs the service. Only the local runs read as text
    ([ADR-164] decision 7), and their pattern prints neither. This corrects the wording of
    [ADR-164] decision 4.
12. **This amends [ADR-093].** [ADR-093] moved into the tech stack the rule that "a log converter
    scrubs the fields the data inventory names". [ADR-164] decision 4 built a JSON members
    customizer instead, with a list of its own, which #251 checks against the data inventory, but
    didn't say it changed that rule. This record makes the amendment.
13. **The core's 400 line writes a client's own key by the object that holds it.** An unknown or
    repeated property is written `a key within` that object, or `a key within the body`. The answer,
    which goes back to the sender, keeps the whole pointer. This extends [ADR-140]'s rule that the
    line never carries the refused value to the keys a client chose.

## Consequences

- **Easy:**
  - No field can drop a line, or send its values to stderr in its place.
  - One setting sets the level of every line the optimizer writes.
  - #189's worker binds a job's trace ID with one call, by the same rule as a request.
  - The scrubber masks the same keys in every structured format.
- **Hard:**
  - A line replaced for a field it couldn't write loses its other fields. Its message, logger and
    error type lead to its cause.
  - A warning's text is not in the log. Its category, file and line lead to it.
  - uvicorn's `--log-level` changes nothing; `DISPATCHFLOW_LOG_LEVEL` does.
  - A generic name holding a personal value is not masked.
  - The core's 400 line no longer says which unknown key a client sent; the client's answer does.
- **Cost:** one walk over each optimizer line's fields before it is written, and one split of each
  flat member's name in the core.
- **Risk:** a library whose own message quotes a value still reaches the log through that message.
  The validation rule covers Pydantic's and FastAPI's errors alone.

## Alternatives considered

- **Letting a line that can't be written fail loudly.** Rejected: the standard library catches the
  failure inside the handler and prints the record, which is the leak itself.
- **Python's `allow_nan=False`.** Rejected: it would replace the line instead of writing it.
- **`logging.captureWarnings(True)`.** Rejected: it writes the warning's text, which can quote a
  value.
- **The warning's category and place in the message.** Rejected: a value goes into a field, so a
  search filters by category without a pattern.
- **Masking every member except the known keys, in the core.** Rejected:
  - it reverses [ADR-164] decision 4;
  - each new key would have to be added before anyone could read it.
- **Generic names on the list.** Rejected: they would mask keys that hold no personal value.
- **Writing the last token of a client's key as `*` in the 400 line.** Rejected: a pointer cut at
  its length ends in an ancestor, which that would hide in the key's place.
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
- #189's worker, a thread or a `__del__` raises where no logger catches it. `threading.excepthook`,
  `sys.unraisablehook` and multiprocessing's report of a child's crash print the exception's text,
  a validation error's input included. Route them to a logger with the exception, or catch at the
  worker's entry point.
- #251 finds personal fields that only a generic name holds. Weigh masking every member except the
  known keys.

[ADR-093]: ADR-093-the-implementation-plan-is-retired-and-a-roadmap-holds-the-dates.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[NFR-19]: ../requirements/requirements.md#nfr-19
