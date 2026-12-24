# ADR-221: `just seed` loads a development day through the client API, from the research project

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

`just dev` starts with an empty database ([ADR-042], [ADR-156]). To plan a day on it, a developer
needs a depot, vehicles, drivers, a date's roster, customers with locations, and orders: 72 writes
through the client API for a day of 5 vehicles and 20 orders. Every teammate who opens the planning
screen needs one ([#243][ISSUE-243]).

- Fleet and Customers & Orders now serve the reads a solve plans from (#447, #465). The stand-ins
  that served a day from a test file (#427) are deleted. They lived in the core's test code, so
  `just dev` never had a day.
- The demo's day isn't this one. The Alpha's demo types its fleet into the forms and imports its
  orders from a file (ARD §5.2, [#179][ISSUE-179]).
- An account has at most one driver record ([FR-06]), and only five seeded accounts hold the Driver
  role ([ADR-147]). So a database can hold one day that gives five drivers their records.
- Until sign-in exists, a development core signs in the laptop's own calls as the seeded Dispatcher
  ([ADR-140] decision 4).
- [ADR-043] has code generated on both sides of every contract, so that no hand-written type crosses a
  boundary, and [ADR-159] decision 3 gives a consumer its generator with the first operation it calls.

## Decision

Decided on 24 December 2026. This extends [ADR-042]'s local runs and [ADR-219] decision 4's count, and
amends [ADR-043] and [ADR-159] decision 3 for this one consumer.

1. **The day goes in through the client API**, by the operations the web app's forms call. The core
   checks it by the same rules, writes the same audit records and queues the same geocoding, so a
   seeded day is one that a dispatcher could have entered.
2. **The command lives in `src/research`**, in `dispatchflow_research.seed`, beside the demo day's
   command, and `just seed [YYYY-MM-DD]` runs it. It is the one part of that project that calls the
   core. The benchmarks still call the optimizer's code directly, with no HTTP and no core.
3. **It loads a database with no fleet, no driver and no order on the date.** It stops before it
   writes anything when it finds one. It never finishes a run that stopped halfway, and never deletes:
   `just db-reset` does.
4. **It asks the core for the driver accounts** (`listUnlinkedDriverAccounts`), as the driver form
   does, and holds no copy of their IDs.
5. **It places each customer by hand**, so the day never waits for a geocoder. The geocoding job may
   answer for a customer first, which makes the placing stale. The command then reads the new version
   from the flagged list and tries once more. The list holds the customer because the fake geocoder
   knows none of the day's addresses. The real one may match an address exactly, which flags nothing,
   and then this refusal, like every other, stops the command.
6. **It writes its requests by hand, and generates nothing from the contract.** `day.json` holds each
   request's body as the contract shapes it, and Python's standard library sends about 76 calls, 72 of
   them writes. It is a development tool that is never deployed, and the core validates every request
   it sends. This holds for the seed alone: any other consumer gets its generator, as [ADR-159] says.
7. **Its customers are 20 public places, never a home**, each at its own point on OpenStreetMap, as the
   demo day's are. The farthest lies 63 m from a road OSRM routes on. The depot's point was chosen by
   hand. So the seed takes 20 features against [ADR-219] decision 4's limit of 100, and with the demo
   day's 61 that makes 81.

## Consequences

- **Easy:** a day to plan is one command after `just dev`, or after `just core-run`.
- **Easy:** a rule or a contract that changes refuses the seed's call, and the command names the
  operation, the code and the trace ID.
- **Hard:** nothing in CI runs the seed against a core, so a contract change that breaks `day.json`
  shows at the next `just seed`, not in the pull request that makes it.
- **Cost:** the demo day's room for other OpenStreetMap features falls from 39 to 19. Drawing it again
  whole would pass the limit, as it would have before the seed.
- **Risk:** a seeded database can't hold the demo, whose drivers need the same five accounts. The
  README and the recipe's comment say that the demo starts from `just db-reset`.

## Alternatives considered

- **SQL, or a Flyway migration under `dev`.** Rejected: it skips the rules, the audit records and the
  geocoding outbox, and it breaks at every schema change.
- **A seeder in the core, under the `dev` profile**, as the accounts have ([ADR-133]). Rejected: the
  deployed image would carry a day of invented records, and one more way to write them.
- **Keep the test stand-ins and serve them under `dev`.** Rejected: the day would be in no table, so
  no screen could change it.
- **A script beside the Compose file, or in the web app's workspace.** Rejected: `src/research`
  already holds the demo day's command, its checks of a date, and the lint, types and tests a script
  needs.
- **Generate a client, or the requests' models, from the contract**, as [ADR-043] asks of every
  consumer. Rejected for this one: it adds a generator and a generation step to the research project's
  setup and check, for 12 operations that one developer's command calls. What it would catch is a
  request that no longer fits the contract, and the core refuses that at the first call.
- **`httpx2`.** Rejected: it is no dependency of the research project, and nothing here needs more
  than the standard library.
- **Add what is missing to a database that holds something.** Rejected: the command would have to
  tell its own records from a developer's, for a database that one command empties.

## Revisit when

- Sign-in replaces the stand-in session ([#215][ISSUE-215]): the seed must then sign in as the seeded
  Dispatcher, and its sender must stop following redirects, which a credential must never do.
- The client API gains an operation that opens an account: the seed could then make its own drivers.
- A contract change breaks the seed unnoticed twice: then check `day.json` against the contract in CI,
  for example with a test in the core that reads its bodies as the generated request models.
- [#222][ISSUE-222] draws the demo day again, or either day needs more OpenStreetMap places.

[ADR-042]: ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md
[ADR-043]: ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-133]: ADR-133-a-startup-step-is-a-job-and-access-declares-one.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-147]: ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md
[ADR-156]: ADR-156-just-dev-waits-for-a-healthy-stack-then-watches-and-the-stack-outlives-the-watch.md
[ADR-159]: ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-219]: ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
[FR-06]: ../requirements/requirements.md#fleet-depots-and-shifts
[ISSUE-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[ISSUE-215]: https://github.com/NaimElijah/DispatchFlow/issues/215
[ISSUE-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[ISSUE-243]: https://github.com/NaimElijah/DispatchFlow/issues/243
