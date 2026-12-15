# Backend

Two services that meet only at versioned contracts ([ADR-002]).

## Contracts

- `contracts/CLAUDE.md` says which pull request a contract change goes in.
- Both services generate their boundary types from the contracts, never by hand ([ADR-043]).
  `contracts/CLAUDE.md` says which generators run.
- Only `core` owns a database. `optimizer` keeps no business data of its own.
- Each side is tested against the contract ([ADR-006], NFR-21).

## Rules for both services

- Time, IDs and randomness come in through ports: the core's `Clock` and `IdGenerator`, the
  optimizer's `Stopwatch` and each solve's seed ([TS §2.1], rule 3).
- The validator, the objective, the travel-time factors and the re-optimization conventions exist
  once, in the optimizer's Python domain. `core` calls them through the contract and never applies
  a bucket factor: OSRM gives it base durations only ([DL §10.2], [TS §6.4]).
- A solve works in seconds of the day in `Asia/Jerusalem` ([ADR-088]).
- Both images run as the non-root user `dispatchflow`, uid 10001, which `compose.dev.yaml`'s
  `migrate` names by number ([ADR-019], ADR-167). Keep it that way.
- An unbuilt body says `To Be Implemented.`, and `grep -rF "To Be Implemented."` lists the work
  left ([ADR-132]). To build one ([ADR-119] decision 5), write the failing test, replace the body,
  then build its adapter. A changed signature or a new class brings every caller into the same pull
  request.

## Logging

Both services write one JSON object per line in the same ECS fields, each line carrying the
request's `traceId` ([ADR-164]; NFR-19, NFR-20).

- Only adapters log. The application layer logs nothing; an adapter logs from a use case's outcome
  or error. In the core, `ApplicationRules` 1 keeps SLF4J out of the application layer, and review
  refuses `System.Logger` and `java.util.logging` there, which it doesn't check; in the optimizer,
  import-linter enforces it.
- A value goes into a field, never into the message's text. In the core:
  `log.atInfo().addKeyValue("stops", count).log("Plan solved")`. In the optimizer:
  `log.info("Plan solved", **{"solve.stops": count})`, where a dotted key nests. Fields hold IDs,
  counts, codes and durations.
- No personal value goes into a log at all. That covers names, addresses, phones, emails,
  coordinates, entrance codes, notes, passwords, tokens, request and answer bodies, and an exception
  message that quotes any of them. Each service's `CLAUDE.md` says how it holds to this ([ADR-165]).
- ERROR is actionable now, WARN is degraded, INFO is a state change, and DEBUG is for whoever is
  debugging. Nothing logs inside a hot loop, such as a solver's iterations.
- Where to read the lines:
  - the console, which is text only under `just core-run` and `just optimizer-run`;
  - after a local run, `logs/core.log` and `logs/optimizer.log`, which hold every field;
  - `docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml logs -f <service>` for the dev
    stack.

## Test names

`GivenX_WhenY_ThenZ` in Java, `test_given_x_when_y_then_z` in Python.

[ADR-002]: ../../docs/ADRs/ADR-002-core-backend-and-separate-optimization-service.md
[ADR-019]: ../../docs/ADRs/ADR-019-container-images-run-as-non-root.md
[ADR-043]: ../../docs/ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-088]: ../../docs/ADRs/ADR-088-israel-local-time-for-every-date-and-schedule.md
[ADR-119]: ../../docs/ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md
[ADR-132]: ../../docs/ADRs/ADR-132-unbuilt-bodies-say-to-be-implemented.md
[ADR-164]: ../../docs/ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-165]: ../../docs/ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md
[DL §10.2]: ../../docs/architecture/domain_layer/domain_layer_design.md#102-one-travel-time-model-in-python
[TS §2.1]: ../../docs/architecture/tech_stack.md#21-the-dependency-rule
[TS §6.4]: ../../docs/architecture/tech_stack.md#64-ports-and-adapters
[ADR-006]: ../../docs/ADRs/ADR-006-versioned-openapi-contracts.md
