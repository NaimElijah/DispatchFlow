# ADR-225: The core asks OSRM by `POST`, so no address holds a customer's coordinates

- **Status:** Accepted
- **Date:** 2026-12-25

## Context

[ADR-224] keeps customers' coordinates out of OSRM's own log, and names the risk it leaves: a `GET` to
OSRM holds the points in its address, so anything else that records addresses records them too. The
traces the core sends from the pilot on would ([TS §16][TS-16]): OpenTelemetry's conventions require
the whole URL, `url.full`, on the span of every call an HTTP client makes. Coordinates are personal
data, which never appears in logs ([NFR-19]), and ASVS 5.0 item 14.2.1 wants no sensitive data in a URL.
[ADR-223] settled that for the client API alone.

What runs of the pinned `26.11.0-debian` image showed on 2026-12-25, with made-up points:

- **OSRM answers `nearest`, `table` and `route` by `POST`**, with the points and the options in a JSON
  body. The answers were those of the `GET`: 100 of 100 `nearest` calls, tables of 3, 216 and 256
  points, and a route through 5. With our `--max-table-size` of 256, OSRM says at its start that a body
  may be 1 MiB, and 256 points take a few KiB.
- **At `INFO`, OSRM's line for each request prints a `POST`'s body**, coordinates included. Its two
  warnings for a request it fails on print the address alone ([ADR-224]).
- **The JDK's HTTP client sends a `GET` again when a kept-alive connection turns out to be closed, and
  not a `POST`.** OSRM closes an idle connection after 5 seconds. A second call after 4.9 to 5.1 seconds
  failed 0 of 600 times, by either method.

## Decision

Decided on 25 December 2026.

1. **Every call the core makes to OSRM is a `POST` with its points in the JSON body,** but for the one
   exception of decision 2. The address holds the service, the version and the profile, and nothing
   else. This replaces [ADR-224]'s decision 5.
2. **Orders' `OsrmRoadSnap` does so now, and Planning's calls with [#221][ISSUE-221].** Neither its
   `table` nor its `route` call is on `dev` yet, and one shared class will make both, so they change
   there, once. The `table` call may merge before it as a `GET` ([#178][ISSUE-178]), and stay one until
   then: every customer is made up until the pilot.
3. **[ADR-224]'s settings stay.** `POST` doesn't replace them: `--verbosity ERROR` is what keeps the
   body out of OSRM's log, and a `GET` by hand still puts its points in a warning.
4. **A test of each client holds its address free of coordinates.** `OsrmRoadSnapTest` does for
   `nearest`. Nothing checks that a new client has one: `src/backend/core/CLAUDE.md` states the rule, and
   review applies it.

## Consequences

- **Easy:** a trace, a proxy or a client's error message that records OSRM's address records no
  customer, with nothing to configure in any of them.
- **Hard:** a call is no longer one address to paste into a browser. To look into one, send its body
  with `curl`, with made-up points.
- **Hard:** a call that meets a connection OSRM has just closed fails instead of being sent again. A
  geocoding request is tried again 15 minutes later, and asks the geocoder a second time, which in
  `real` mode is a second paid lookup. A solve would fail, and the dispatcher starts it again. A
  route's shape would answer 503, and the web app may ask again.
- **Risk:** until [#221][ISSUE-221] merges, a client on `dev` may still ask by `GET`.

## Alternatives considered

- **Keep `GET`, as a call inside our own network.** ASVS's reason is that addresses get recorded, and
  the core's own traces record them wherever the call goes.
- **Take the points out of the traces,** in the tracing agent or in the OpenTelemetry Collector's
  redaction processor ([TS §16][TS-16]). That processor is a backstop: it needs a pattern for each
  address, and a proxy or an error message never passes through it.
- **Send a call again when its connection was closed,** with a retry in the adapter. It is safe, since
  these calls only read, but nothing needs it at 0 failures in 600. The JDK's own switch for it covers
  every client of the core, the optimizer's included, whose calls are never sent twice.
- **One OSRM client in the kernel, for Orders and Planning.** It would hold the rule in one place. The
  two share a method and a header, and differ in their timeouts, their failures and their answers, and
  no module uses another's classes ([DL §2.3][DL-2-3]).
- **Refuse every `GET` in front of OSRM,** with a proxy. It would enforce the rule, for one more service
  on every call.

## Revisit when

- `osrm_image` moves to another version: check that it still answers these calls by `POST`, and what
  it logs; or
- a client outside the core asks OSRM; or
- calls to OSRM fail with a lost connection, which one retry would then answer; or
- the tracing agent, the ASVS self-check or a real customer's data arrives while a call is still a
  `GET`.

[ADR-223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
[ADR-224]: ADR-224-osrm-logs-only-errors-so-no-customers-coordinates-reach-its-log.md
[DL-2-3]: ../architecture/domain_layer/domain_layer_design.md#23-rules-between-contexts
[NFR-19]: ../requirements/requirements.md#nfr-19
[TS-16]: ../architecture/tech_stack.md#16-observability-and-alerting
[ISSUE-178]: https://github.com/NaimElijah/DispatchFlow/issues/178
[ISSUE-221]: https://github.com/NaimElijah/DispatchFlow/issues/221
