# Backend

Two services that meet only at versioned contracts ([ADR-002]). Each has its own `CLAUDE.md`
with its layout, rules and commands.

## Contracts

- `contracts/CLAUDE.md` says which pull request a contract change goes in, and each side is tested
  against the contract.
- Both services generate their boundary types from the contracts, never by hand ([ADR-043]).
  `contracts/CLAUDE.md` says which generators run, and when the optimization API's comes.
- Only `core` owns a database. `optimizer` keeps no business data of its own.

## Rules for both services

- Time, IDs and randomness come in through ports (`Clock`, `IdGenerator`, seeded generators). The
  domain never reads the clock ([TS §2.1], rule 3).
- The validator, the objective, the travel-time factors and the re-optimization conventions exist
  once, in the optimizer's Python domain. `core` calls them through the contract and never applies
  a bucket factor: OSRM gives it base durations only ([DL §10.2], [TS §6.4]).
- A solve works in seconds of the day in `Asia/Jerusalem`. The core converts with `ZonedDateTime`.
  The database keeps instants as `timestamptz`, a local date and time as `timestamp(6)`, a date
  and a time of day as `date` and `time`, and a solve's seconds as `bigint` beside a `date`
  ([ADR-088], [TS §6.3]); its session runs in UTC.
- The core calls the optimizer over plain synchronous HTTP, with a client timeout of the solve limit
  plus 30 seconds ([TS §6.5], [ADR-051]).
- Both images run as the non-root user `dispatchflow` ([ADR-019]). Keep it that way.

## Logging

Both services write one JSON object per line in the same ECS fields, each line carrying the
request's `traceId` ([ADR-164]; NFR-19, NFR-20).

- Only adapters log. The application layer logs nothing; an adapter logs from a use case's outcome
  or error. In the optimizer, import-linter enforces it.
- A value goes into a field, never into the message's text. In the core:
  `log.atInfo().addKeyValue("stops", count).log("Plan solved")`. In the optimizer:
  `log.info("Plan solved", **{"solve.stops": count})`, where a dotted key nests. Fields hold IDs,
  counts, codes and durations. In the optimizer, a field named after one of the line's own members
  (`log`, `message`, `error`, and so on) is moved under `labels`.
- No personal value goes into a log at all. That covers names, addresses, phones, emails,
  coordinates, entrance codes, notes, passwords, tokens, request and answer bodies, and an exception
  message that quotes any of them.
  - The core's `web.LogScrubber` masks a field whose name is on its list, or ends in a personal
    stem ([ADR-164] decision 4), but only as a backstop. It can't read a message's text. A new
    personal field adds its name to the list, even where a stem already catches it, so the data
    inventory can be checked against it name by name. It leaves generic words such as `at`, `to`
    and `text` off its list ([ADR-165]), so a field holding a personal value is named for what it
    holds.
  - The optimizer has no scrubber: it never logs request data. Its logs write a validation error
    by each error's location and type, because pydantic's text quotes the input. No model keys a
    dict by request text, or takes typed extra keys or `**kwargs` from a request, since such a key
    can stand in a location.
- ERROR is actionable now, WARN is degraded, INFO is a state change, and DEBUG is for whoever is
  debugging. Nothing logs inside a hot loop, such as a solver's iterations.
- Where to read the lines:
  - the console, which is text only under `just core-run` and `just optimizer-run`;
  - after a local run, `logs/core.log` and `logs/optimizer.log`, which hold every field;
  - `docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml logs -f <service>` for the dev
    stack;
  - Loki, from the Pilot.
- In the core, a unit test reads events through `CapturedLogs`, and an integration test reads the
  console through `CapturedOutput` when the JSON line is the point. The optimizer's tests read
  `capsys` through `TestClient(create_app())`.

## Test names

`GivenX_WhenY_ThenZ` in Java, `test_given_x_when_y_then_z` in Python.

[ADR-002]: ../../docs/ADRs/ADR-002-core-backend-and-separate-optimization-service.md
[ADR-019]: ../../docs/ADRs/ADR-019-container-images-run-as-non-root.md
[ADR-043]: ../../docs/ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-051]: ../../docs/ADRs/ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[ADR-088]: ../../docs/ADRs/ADR-088-israel-local-time-for-every-date-and-schedule.md
[ADR-164]: ../../docs/ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-165]: ../../docs/ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md
[DL §10.2]: ../../docs/architecture/domain_layer/domain_layer_design.md#102-one-travel-time-model-in-python
[TS §2.1]: ../../docs/architecture/tech_stack.md#21-the-dependency-rule
[TS §6.3]: ../../docs/architecture/tech_stack.md#63-persistence
[TS §6.4]: ../../docs/architecture/tech_stack.md#64-ports-and-adapters
[TS §6.5]: ../../docs/architecture/tech_stack.md#65-core--optimizer-calls
