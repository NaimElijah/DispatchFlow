# ADR-224: OSRM logs only errors, so no customer's coordinates reach its log

- **Status:** Accepted; extended by ADR-226; amended by ADR-225
- **Date:** 2026-12-25

## Context

The core asks our own OSRM about customers' places, and a `GET` to OSRM holds the points in its
address. Coordinates are personal data, which never appears in logs ([NFR-19]). The `osrm` service set
`DISABLE_ACCESS_LOGGING`, which stops the line OSRM writes for each request. The review of #476 found
that two other lines remain ([#479][ISSUE-479]).

What OSRM 26.11.0's source and runs of its pinned image showed on 2026-12-25, with made-up points:

- **When a request fails inside OSRM, it logs a warning with the request's whole address.** Both
  lines were seen. With a road dataset switched off, a `route` call logged
  `[disabled dataset error] … uri: /route/v1/driving/<both points>`. With no memory left, a `table`
  call over 256 points logged `[server error] … code: std::bad_alloc, uri: /table/v1/driving/<all 256
  points>`, a line of 9,577 characters.
- **While it serves requests, OSRM warns of nothing else.** The other text in those lines names the
  failure or the dataset, never a point. Neither error it can log then, nor what a crash prints, holds
  one either.
- **A level OSRM doesn't know counts as `INFO`**, and OSRM doesn't say so: with `--verbosity ERRORS`,
  and without `DISABLE_ACCESS_LOGGING`, it logged each request, coordinates included.

## Decision

Decided on 25 December 2026.

1. **The `osrm` service runs with `--verbosity ERROR`.** Neither warning is printed, whichever client
   made the call and whatever it put in the address.
2. **The level is never raised on an OSRM that is asked about real customers**, since the two warnings
   come back with it. `DISABLE_ACCESS_LOGGING` stays, although `ERROR` already leaves out the line for
   each request: it keeps that line out wherever the level is raised. Only review keeps the variable.
3. **`just infra-check` fails unless the service runs `osrm-routed` directly with
   `--verbosity ERROR`**, written outright. Any other level, a misspelt one, a variable, and a shell or
   an entrypoint around OSRM all fail.
4. **The deployed Compose file does the same** when it is written ([#250][ISSUE-250]).
5. **The core's calls to OSRM stay `GET` for now.** The core logs each failed call itself, with OSRM's
   status and no point.

## Consequences

- **Easy:** one setting covers every client of OSRM, those still being built included (#178, #221),
  and a check keeps it.
- **Easy:** a healthy OSRM's log is empty, so any line in it is worth reading.
- **Hard:** OSRM no longer says why a request failed inside it, such as `std::bad_alloc`. For a 500,
  the core's own line gives the status alone. To see the reason, repeat the call with made-up points on
  an OSRM started without the option.
- **Hard:** the start-up lines are gone, and so are the names of missing road files, though OSRM still
  says `Required files are missing, cannot continue`. An OSRM that runs out of memory while it loads
  the roads exits with status 1 and an empty log. Start it once without the option to see why: it has
  been asked about nobody yet.
- **Risk:** the address still holds the points, so anything else that records addresses would hold them
  too, such as the traces the core sends from the pilot on ([TS §16][TS-16]). ASVS item 14.2.1, which
  the self-check reaches before the pilot ([ADR-070]), also wants no sensitive data in a URL, which
  [ADR-223] settles for the client API alone.
- **Risk:** an OSRM that crashes may leave its memory, addresses included, in a dump on its host, as
  WSL does on a Windows laptop. That is no log, and this decision doesn't prevent it.

## Alternatives considered

- **Send the points in the body of a `POST`,** which OSRM 26.11.0 accepts. The warnings then hold no
  point and stay on: this was run too, and a 256-point table came back the same as by `GET`. But every
  client must do it and go on doing it, two of the three are still being built, and one `GET` brings
  the leak back. It would keep the short text that names the failure, and take the points out of the
  address for every other reader. That is worth doing before the pilot, and doesn't replace this.
- **Take the addresses out of the log on its way,** with a filter around `osrm-routed`. It keeps the
  warnings, but it puts a shell between Docker and OSRM, which then has to pass on the stop signal,
  the exit code and the last lines of a crash.
- **Turn the container's log off,** with Docker's `none` driver. It would hide the errors too, such
  as a missing road file at the start.

## Revisit when

- the core gets its tracing agent, or the ASVS self-check reaches item 14.2.1, whichever is first: move
  the calls to `POST`, or record why a call inside our own network is exempt; or
- `osrm_image` moves to another version: read again what OSRM logs at `ERROR`, since the check holds
  the option and not what OSRM prints; or
- a failure inside OSRM can't be explained without its warning.

[ADR-070]: ADR-070-security-and-accessibility-standards.md
[ADR-223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
[NFR-19]: ../requirements/requirements.md#nfr-19
[TS-16]: ../architecture/tech_stack.md#16-observability-and-alerting
[ISSUE-250]: https://github.com/NaimElijah/DispatchFlow/issues/250
[ISSUE-479]: https://github.com/NaimElijah/DispatchFlow/issues/479
