# ADR-224: OSRM logs only errors, so no customer's coordinates reach its log

- **Status:** Accepted
- **Date:** 2026-12-25

## Context

The core asks our own OSRM about customers' places, and OSRM's API takes the points in the address of
the call. Coordinates are personal data, which never appears in logs ([NFR-19]). The `osrm` service
set `DISABLE_ACCESS_LOGGING`, which stops the line OSRM writes for each request. The review of #476
found that two other lines remain ([#479][ISSUE-479]).

What OSRM 26.11.0's source and runs of its pinned image showed on 2026-12-25, with made-up points:

- **When a request fails inside OSRM, it logs a warning with the request's whole address.** Both
  lines were seen. With a road dataset switched off, a `route` call logged
  `[disabled dataset error] … uri: /route/v1/driving/<both points>`. With no memory left, a `table`
  call over 256 points logged `[server error] … code: std::bad_alloc, uri: /table/v1/driving/<all 256
  points>`, a line of 9,577 characters.
- **While it serves requests, OSRM warns of nothing else.** The other text in those lines names the
  failure or the dataset, never a point, and the one error it can log holds only an exception's text.
- **A level OSRM doesn't know counts as `INFO`**, and OSRM doesn't say so: with `--verbosity ERRORS`
  it logged each request, coordinates included.

## Decision

Decided on 25 December 2026.

1. **The `osrm` service runs with `--verbosity ERROR`.** Neither warning is printed, whichever client
   made the call and whatever it put in the address.
2. **`DISABLE_ACCESS_LOGGING` stays**, although `ERROR` already leaves out the line for each request.
   It keeps that line out when someone raises the level to look into a failure.
3. **`just infra-check` fails unless the service's command holds `--verbosity ERROR`**, written
   outright: any other level, a misspelt one and a variable all fail.
4. **The deployed Compose file does the same** when it is written ([#250][ISSUE-250]).
5. **The core's calls to OSRM stay `GET`.** The core logs each failed call itself, with OSRM's status
   and no point.

## Consequences

- **Easy:** one setting covers every client of OSRM, those still being built included (#178, #221),
  and a check keeps it.
- **Easy:** a healthy OSRM's log is empty, so any line in it is worth reading.
- **Hard:** OSRM no longer says why a request failed inside it, such as `std::bad_alloc`. The core's
  own line gives the status alone. To see the reason, repeat the call with made-up points on an OSRM
  started without the option.
- **Hard:** the start-up lines are gone, and so are the names of missing road files. OSRM still says
  `Required files are missing, cannot continue`, and its health check says whether it serves.

## Alternatives considered

- **Send the points in the body of a `POST`,** which OSRM 26.11.0 accepts. The warnings then hold no
  point and stay on: this was run too, and a 256-point table came back the same as by `GET`. But every
  client must do it and go on doing it, two of the three are still being built, and one `GET` brings
  the leak back. What it would keep is the short text that names the failure.
- **Take the addresses out of the log on its way,** with a filter around `osrm-routed`. It keeps the
  warnings, but it puts a shell between Docker and OSRM, which then has to pass on the stop signal,
  the exit code and the last lines of a crash.
- **Turn the container's log off,** with Docker's `none` driver. It would hide the errors too, such
  as a missing road file at the start.

## Revisit when

- a failure inside OSRM can't be explained without its warning; or
- an OSRM release leaves the address out of its warnings, or lets it be left out; or
- the core's calls all send their points in a body, for a reason of their own.

[NFR-19]: ../requirements/requirements.md#nfr-19
[ISSUE-250]: https://github.com/NaimElijah/DispatchFlow/issues/250
[ISSUE-479]: https://github.com/NaimElijah/DispatchFlow/issues/479
