<div align="center">

# DispatchFlow

**Daily delivery-route planning and live re-planning for one delivery company with 2–15 vehicles.**

[![CI](https://github.com/NaimElijah/DispatchFlow/actions/workflows/ci.yml/badge.svg)](https://github.com/NaimElijah/DispatchFlow/actions/workflows/ci.yml)

[Requirements](docs/requirements/requirements.md) · [Architecture](docs/architecture/architecture.md) · [Domain design](docs/architecture/domain_layer/domain_layer_design.md) · [Tech stack](docs/architecture/tech_stack.md) · [Roadmap](docs/roadmap.md) · [ADRs](docs/ADRs/README.md) · [Board](https://github.com/users/NaimElijah/projects/9)

</div>

## What and why

DispatchFlow is built for one delivery company currently. Planning routes by hand, in spreadsheets or in the
dispatcher's head costs extra kilometres and missed delivery windows, with no way to adapt when a
vehicle breaks down at 10:00. DispatchFlow assigns the day's
orders to vehicles and orders each route so that deliveries land in their time windows and no
vehicle exceeds its capacity or its driver's shift. During the day it re-plans the remaining
stops when something goes wrong. Underneath, this is the Vehicle Routing Problem with Time
Windows, solved with Google OR-Tools and with our own Clarke-Wright + ALNS solver as a measured
research track.

It deliberately does not use live traffic data, handle payments, provide turn-by-turn navigation
(both apps hand off to Waze or Google Maps), or serve more than one company or
enterprise-scale fleets.

> [!IMPORTANT]
> **Pre-alpha: the repository holds working skeletons, the domain layer, the core's persistence and a
> declared application layer, not features yet.**
> Every component builds and passes its tests with `just check`, and CI runs the same recipes on
> every pull request into `dev` or `main` and every push to them. The application layer is declared but
> not built, beyond the audit log, a few use cases and what they call: opening a date's plan, requesting
> its solve and the planning screen's reads, and placing a customer's location, registering a customer,
> searching customers, listing every customer, finding the ones a new customer likely duplicates, listing the flagged addresses and counting the geocoding lookups waiting, placing an order, listing a date's orders and finding orders of every date, previewing an order file and confirming or discarding it, reading the fleet register, adding and changing depots and vehicles, listing, registering and changing drivers, and reading, filling and changing a date's roster, which the core serves as thirty-five API operations, and the daily solve a worker
> sends to the optimizer. The web app's planning
> page opens a date's plan, requests its solve, follows it, draws its routes along the roads on the map and lists the orders it dropped with their
> reasons, its page of all customers lists and searches them, its page of all orders lists, searches and narrows them, its flagged-addresses page lists the flagged customers and says how many lookups still wait, its location page puts
> one's location into place, by a drag, a click or the keyboard, its customer form registers a customer, its depots, vehicles and
> drivers pages list the depots, the vehicles and the drivers and add or change one, its roster page shows
> who drives what on a date and fills it from the drivers' defaults, its order form finds a
> customer and places an order, and its import screen uploads an orders file, shows its
> rejected rows with their reasons, and confirms or discards it. A solve plans the orders placed on a date with the depots and vehicles
> in the fleet register and the drivers on that date's roster (#210, #211). Under `just dev` a solve
> takes its travel times from the stack's OSRM; `just core-run`, with `just optimizer-run` beside
> it, solves on straight-line times.
> What the system must do is in [requirements.md](docs/requirements/requirements.md); what exists
> today and what comes next are under [Status and limitations](#status-and-limitations).

This README is ordered for contributors, so Quick start comes before Architecture.

## Quick start

**Prerequisites**

| Tool | Version | Used for |
|---|---|---|
| Git | 2.36 or later, whose `--diff-merges=remerge` `just secrets` reads merges with; on Windows, Git for Windows, whose `sh` runs the git hooks | |
| mise | 2026.12.0 or later | installs every other tool the repository needs, at the version `mise.toml` pins |
| Docker | Docker Desktop on Windows and macOS; on Linux, Engine 28.3.3 or later, whose fix keeps a port published on `127.0.0.1` off the network after a firewalld reload (CVE-2025-54388) | core's integration tests, `just core-run`, `just audit`, `just infra-check`, the whole stack |
| unzip | any, on Linux and macOS | the Maven wrapper, which checks Maven's zip against its pinned SHA-256 and, without unzip, fetches a .tar.gz that fails the check |

`mise.toml` pins the rest, and `mise.lock` holds each download's checksum: Temurin JDK 25.0.5.1,
Node.js 26.14.0, Python 3.14.10, uv 0.12.7, just 1.59.0, pnpm 12.23.0, lefthook 2.3.1 and Gitleaks
8.30.1 ([ADR-038](docs/ADRs/ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md),
[ADR-182](docs/ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)).

Install mise:

- **Windows:** `winget install jdx.mise`, then add `%LOCALAPPDATA%\mise\shims` to your user `Path`
  and open a new terminal. Windows puts the system `Path` before yours, so a JDK or Node.js
  installed for every user still comes first in a plain shell. `just` and the git hooks run each
  tool through `mise exec`, so they always get the pinned one. For your own shell, put
  `mise activate pwsh | Out-String | Invoke-Expression` in PowerShell 7's profile, or type
  `mise exec -- java -version`. Windows PowerShell 5.1 can't follow a `cd` with activation, so
  keep to the shims there.
- **macOS:** `brew install mise`, then add `eval "$(mise activate zsh)"` to `~/.zshrc`.
- **Your IDE:** point its JDK at the folder `mise where java` prints, and its Node.js at
  `mise where node`.

Then, from a clean clone:

```bash
git clone https://github.com/NaimElijah/DispatchFlow.git && cd DispatchFlow
mise install  # every tool, at the pinned versions
just setup    # the git hooks, every component's dependencies and the browser tests' Chromium
just check    # everything CI checks
```

Before each commit, the hooks scan the staged files for secrets, format them (and stage the fix)
and lint them, and they refuse a message that isn't a Conventional Commit (`lefthook.yml`). The
message check uses `src/frontend`'s packages, so in a new clone or worktree run `just setup` (or
`just web-setup`) before the first commit. The hooks run the checked-out branch's own settings: to
commit on a branch you don't trust, such as a fork's pull request, turn them off for that commit,
with `LEFTHOOK=0 git commit …` in bash or zsh, or in PowerShell with `$env:LEFTHOOK = '0'` before
`git commit` and `Remove-Item Env:LEFTHOOK` after it. A shell where mise is activated runs the
checked-out branch's `mise.toml` too, in any folder mise has run in before or a git worktree of
one, so review such a branch in a separate clone where no mise command has run.

Start a component:

```bash
just core-run         # core backend on 127.0.0.1:8080, against a throwaway PostgreSQL container
just optimizer-run    # optimizer on :8000, reloading on change
just web-run          # web app (Vite dev server; it prints the URL)
just mobile-run       # phone app (Expo dev server for phones and the browser)
```

Success looks like this:

```bash
curl http://localhost:8080/actuator/health   # {"groups":["liveness","readiness"],"status":"UP"}
curl http://localhost:8000/health/liveness   # {"status":"UP"}
```

To solve a day's plan, run `just core-run`, `just optimizer-run` and `just web-run`, each in its own
terminal. A solve plans the orders stored on its date with the fleet stored for it, and `just
core-run` starts with neither, so store them first. `just seed` stores a whole day in that empty
database, for tomorrow or the date you give it: a depot, 5 vehicles with their drivers on the date's
roster, and 20 customers in Be'er Sheva with an order each
([ADR-221](docs/ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md)).

Or store a day of your own. It needs a depot, a vehicle that starts and ends there, a driver for one of
the seeded Driver accounts with that vehicle by default, and the date's roster, filled from the
drivers' defaults. Do all four in the web app, under *Fleet*, or with the API:

```bash
# A depot: the answer's depotId is its ID, and its ETag, "0", the fleet register's version.
curl -i -X POST http://localhost:8080/api/v1/fleet/depots -H 'Content-Type: application/json' \
  -H 'If-None-Match: *' \
  -d '{"name":"North","location":{"latitude":31.2518,"longitude":34.7913},"hours":{"opens":"06:00","closes":"20:00"}}'
# A vehicle, sending the register's ETag back; the answer's vehicleId is its ID.
curl -i -X POST http://localhost:8080/api/v1/fleet/vehicles -H 'Content-Type: application/json' \
  -H 'If-Match: "0"' -d '{"name":"Van 1","plate":"1234567","capacityKg":1000,"capacityLitres":5000,
       "startDepotId":"<depotId>","endDepotId":"<depotId>"}'
# A driver for the seeded account driver-2@dispatchflow.test, with that vehicle by default.
curl -i -X POST http://localhost:8080/api/v1/fleet/drivers -H 'Content-Type: application/json' \
  -d '{"accountId":"0198c3a0-5d1e-7a01-8a00-00000000e002","name":"Omer Cohen","phone":"050-0012346",
       "defaultShift":{"start":"08:00","end":"16:00"},"defaultVehicleId":"<vehicleId>"}'
# Tomorrow's roster, filled from every driver's default shift and vehicle.
curl -i -X POST http://localhost:8080/api/v1/fleet/rosters/<YYYY-MM-DD>/fill
```

Then place a few orders on that date. Each needs a customer, placed on the map inside Be'er Sheva,
near the depot. The web app registers a customer under *Customers*, then *New customer*, but it
doesn't show the ID that the next commands need, so use the API here too; a customer whose
address is then flagged can be placed on the map from *Place location* on the flagged addresses.
The web app also places an order, under *Orders*, then *New order*, for a customer found by name. With the API:

```bash
# A customer: the answer's customerId is its ID, and its ETag, "0", its version.
curl -i -X POST http://localhost:8080/api/v1/customers -H 'Content-Type: application/json' \
  -d '{"name":"Dana Levi","phone":"050-0012345","address":"Herzl 1, Beer Sheva",
       "defaults":{"window":{"start":"08:00","end":"18:00"},"serviceTimeMinutes":5}}'
# Its location, placed by hand, sending that ETag back. The geocoding job may record its answer
# first, within about 10 seconds, which moves the version to 1: on a 412, send "1".
curl -i -X PUT http://localhost:8080/api/v1/customers/<customerId>/location \
  -H 'Content-Type: application/json' -H 'If-Match: "0"' -d '{"latitude":31.2530,"longitude":34.7880}'
# Its order on tomorrow's date, which takes the customer's window and service time.
curl -i -X POST http://localhost:8080/api/v1/orders -H 'Content-Type: application/json' \
  -d '{"customerId":"<customerId>","date":"<YYYY-MM-DD>","weight":10,"volume":50}'
# The date's orders, each with its address, window, kg, litres and location.
curl "http://localhost:8080/api/v1/orders?date=<YYYY-MM-DD>"
```

However you stored the day, open http://localhost:5173/plans, which shows tomorrow's date. Press
**Open a plan**, then **Plan routes**. The solve takes about as long as its time limit, 60 seconds,
and the page then says "The plan is ready.", with the plan's figures, a card for each route, and the
orders the solve dropped and why. Press a route's card to see its stops under the map. The map draws
each route along the roads, with its stops, while OSRM answers, as `just dev`'s does; without it the
page names the routes it could not draw and offers *Try again*. The core answers the same plan:

```bash
curl "http://localhost:8080/api/v1/plans?date=<YYYY-MM-DD>"   # the date's plan, with its planId
curl http://localhost:8080/api/v1/plans/<planId>              # its routes, stops and dropped orders
```

A date with no orders ends its solve as *no orders*. With no optimizer running, the solve ends as *optimizer unavailable*,
and the plan keeps the routes it had, if any. The map has no streets, because only `just dev` serves
its tiles, and stopping `just core-run` deletes its database, plans included.

`just core-run` and `just optimizer-run` print readable lines, each carrying its request's trace
ID. They write the same lines as JSON, the deployed format, to `logs/core.log` and
`logs/optimizer.log`, which hold every field and which git ignores
([ADR-164](docs/ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md)).
`src/backend/CLAUDE.md` says how to log.

Or start the whole stack, each service in its container, every port on `127.0.0.1`
([ADR-151](docs/ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md)):

```bash
cp infra/deploy/.env.example infra/deploy/.env    # then fill in its three passwords
just data                                         # once per checkout: Be'er Sheva's map into data/tiles/ and road network into data/osrm/ (about 150 MB with the download)
just dev                                          # build, start, wait until healthy, then watch
just seed                                         # in another terminal: a day to plan, for tomorrow
```

The three passwords must each be filled in, and the two roles' passwords must differ; make all
three differ, as `.env.example` says. A first start that stopped on them leaves the database
without its roles, so run `just db-reset` before `just dev` again.

Geocoding runs against a fake Esri, the stack's `wiremock` service, unless `DISPATCHFLOW_GEOCODER_MODE`
is `real` in `.env`; real lookups are charged to a team member's card, so keep the fake
([`infra/deploy/wiremock/README.md`](infra/deploy/wiremock/README.md), ADR-200).

| Command | What it does |
|---|---|
| `just dev` | Builds and starts every service, waits until each one is healthy and the migrate step has finished, prints where each listens, then watches for edits |
| `just dev-down` | Stops the stack and removes its containers; the database stays for the next `just dev`. Stop the watch first |
| `just db-reset` | Stops the stack and deletes its database, after asking, so the next `just dev` migrates an empty one. A password changed in `.env` needs it |
| `just seed [YYYY-MM-DD]` | Loads a day to plan into the running core's empty database: a depot, 5 vehicles with their drivers on the date's roster, and 20 customers with an order each. The date is tomorrow in Israel unless given, from today to a year ahead. It stops without writing when the database holds a fleet, a driver or an order on the date, so it loads one date per database. It calls the core at `http://127.0.0.1:8080`, or where `DISPATCHFLOW_CORE_URL` says, which `just web-run` reads too: always a loopback name, since a development core signs in no other call. Run it with the fake geocoder, because with the real one a customer may be looked up, and paid for, before the seed places it. Never seed the demo's database: the seed uses the five Driver accounts the demo's own drivers need, so the demo starts from `just db-reset` |

`just dev` and `just dev-down` stop with a message while `infra/deploy/.env` is missing, `just dev`
also while `data/osrm/` holds no road network or one prepared from other pins, and
`just db-reset` does once you've answered its question. Every checkout and worktree of the
repository runs the same stack and database, so `just db-reset` in any of them deletes it.

The web app is on http://localhost:5173, and proxies `/api/` to the stack's core, which the
laptop also reaches on 127.0.0.1:8080, and `/map/` to the tiles service, which the laptop reaches
on 127.0.0.1:8090. The tiles service serves what `just data` built in the checkout that ran
`just dev`: run it once in each checkout before its first `just dev`, or every `/map/` file
answers 404. OSRM answers on 127.0.0.1:5000 (`table`, `route` and `nearest`) from the road
network `just data` prepared; a Mac whose AirPlay Receiver holds port 5000 sets
`DISPATCHFLOW_OSRM_HOST_PORT` in that `.env`, and then sets `DISPATCHFLOW_OSRM_BASEURL` to that port
for `just core-run`. OSRM loads the road network at start, so after a new
`just data`, which prints this command at its end, restart it:
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml --profile data restart osrm`. `just data` needs Docker Desktop, on Windows or macOS; a native Linux Docker is
untested. `just dev` starts the tiles and osrm services under the `data` profile, and
`just infra-check` doesn't, because their files are git-ignored (ADR-152). The
optimizer is on 127.0.0.1:8081, and PostgreSQL on 127.0.0.1:5432. A laptop that runs a PostgreSQL
of its own on 5432 sets
`DISPATCHFLOW_POSTGRES_HOST_PORT` in that `.env`. While `just dev` watches, an edit to the web app
or the optimizer is copied into its container, which reloads it. Ctrl+C stops the watch, which just
reports as a failed recipe, and leaves the stack running; a change to the core needs Ctrl+C, then
`just dev` again. Stop the watch before `just dev-down`: one left running rebuilds and starts a
service again when its lockfile or manifest changes. Compose watches a project once, so a
second `just dev` beside a running one rebuilds, runs the migrate step and restarts the core,
then stops with an error at its watch.
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml logs -f core` follows one service's
log, one JSON object per line. The stack
starts with no fleet and no orders, until `just seed` or your own calls store them, and its core's
stand-in session signs the laptop's own calls in as the seeded Dispatcher (see
[Configuration](#configuration)). Checked on Windows with Docker
29.9.3 and Compose v5.7.1.

```bash
curl http://localhost:8080/actuator/health   # the stack's core: {"groups":["liveness","readiness"],"status":"UP"}
curl http://localhost:8081/health/liveness   # the stack's optimizer: {"status":"UP"}
```

The stack and `just core-run` or `just web-run` share ports 8080 and 5173, so run one or the other.
To debug the core in the IDE, stop the stack's two with
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml stop core web`, then run
`TestDispatchFlowApplication`
(what `just core-run` starts) and `just web-run` on the laptop.

> [!NOTE]
> The first `just core-check` or `just core-run` pulls the PostgreSQL 18.7 image, which can take a
> few minutes. On Windows, `just` runs recipes in Windows PowerShell, so
> `C:\Windows\System32\WindowsPowerShell\v1.0` must be on your `PATH`. It is by default; if `just`
> reports that it cannot find `powershell.exe`, restore Windows' default `PATH` entries.

## Architecture

```mermaid
flowchart LR
    Web[Web app<br/>React] -->|client-api v1| Core[Core backend<br/>Spring Boot]
    Mobile[Phone app<br/>Expo] -->|client-api v1| Core
    Core --> DB[(PostgreSQL)]
    Core -->|optimization-api v1| Optimizer[Optimizer<br/>FastAPI]
    Research[Research harness] -.->|imports| Optimizer
    Research -.->|just seed, client-api v1| Core
```

- **Core backend** (`src/backend/core`) is the system of record and the only API the clients
  call. It holds one module per bounded context: Access, Fleet, Customers & Orders, Planning,
  Live Operations, Recipient Messaging, Reporting and Audit
  ([domain design](docs/architecture/domain_layer/domain_layer_design.md#1-subdomains-and-bounded-contexts)).
  Each module's domain is built. Its application layer is declared, with bodies that throw, but
  for those built so far: among them, Audit's audit log and its refusal helper, and the use cases behind
  every client API operation, which Customers & Orders, Fleet and Planning serve in eleven controllers
  ([ADR-119](docs/ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md); the conventions are in
  [ADR-120](docs/ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)), and its built adapters store each module's aggregates in its own PostgreSQL schema
  ([data model](docs/architecture/data-model.md)), and the kernel's give the clock, new IDs,
  the error bodies, the event registry's retry job and the client of the optimizer's
  `POST /v1/solve`, which Planning's adapter wraps; the packages of unbuilt adapters are declared, empty
  ([ADR-130](docs/ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md)). A folder that passes
  20 files splits wherever four of its files can move, a domain by aggregate
  ([ADR-118](docs/ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md),
  [ADR-125](docs/ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)).
- **Optimizer** (`src/backend/optimizer`) turns a routing problem into routes. Every solver sits behind
  one `Solver` port and is chosen by name; every solution passes a shared feasibility validator
  before it leaves the service ([ADR-004](docs/ADRs/ADR-004-pluggable-solver-port.md)).
- **Web app** (`src/frontend/web`) and **phone app** (`src/frontend/mobile`, iOS and
  Android from one codebase) each serve Admins, Dispatchers and Drivers
  ([ADR-035](docs/ADRs/ADR-035-both-apps-serve-every-role.md)). A driver in the web app works
  online only.
- **Research** (`src/research`) benchmarks the solvers against each other. It is never deployed,
  and it is the only place PyVRP is installed.

Components meet only at the versioned OpenAPI contracts in `contracts/`. Inside each service,
dependencies point one way: the domain imports no framework, I/O or transport types, and
adapters depend on the domain.

The core's optimizer client calls the optimizer's `POST /v1/solve`, and the web app's planning screen,
its list of every customer, its list of every order, its list of flagged addresses, its location page,
its customer form, its depots page, its vehicles page, its drivers page, its roster page, its order form and its import screen call the core.
Today the optimizer answers its two health probes, and solves a day at `POST /v1/solve`, in a worker process of its own, with an OR-Tools
solver for daily capacity and time, whose solution its `Solve` use case judges; the core its health probe and the client API's first thirty-five operations: `listPlansOnDate`, `openPlan`,
`getPlan`, `requestSolve`, `getSolveProgress`, `getRouteShape`, `placeCustomerLocation`, `registerCustomer`, `searchCustomers`, `listCustomers`, `findLikelyDuplicateCustomers`, `listFlaggedCustomers`, `getGeocodingBacklog`, `placeOrder`, `listOrdersOnDate`, `searchOrders`, `getFleetRegister`, `addDepot`, `changeDepot`, `changeDepotHours`, `addVehicle`, `changeVehicle`, `listDrivers`, `registerDriver`, `changeDriverDetails`, `listUnlinkedDriverAccounts`, `getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle`, `unassignVehicle`, `previewOrderImport`, `getOrderImport`, `confirmOrderImport` and `discardOrderImport`; the web app its shell (a top bar, routes, and English, or Hebrew right to left
at a switch in the bar, and a map of Be'er Sheva from our own tiles on the planning screen), where that screen opens a date's plan, requests its solve, follows it and shows its figures, its routes with their stops, drawn along the roads on the map, the orders it dropped and the vehicles it left out, the list of every customer, the list of every order, the list of flagged addresses, the location page that puts a
flagged customer's location into place, the customer form, the depots, vehicles and drivers pages that list the depots, the vehicles and the drivers and add or change one, the roster page that shows a date's roster, sets its drivers' shifts and vehicles and fills it from the drivers' defaults, the order form, and the import screen that uploads an orders file, shows its preview and confirms or discards it, all twelve through
a client of the core generated from the contract; and the phone app a heading. The domain layers, in the core and in the optimizer, are
built and tested; their application layers are declared, and only the use cases
[architecture.md](docs/architecture/architecture.md) names are built.
The core's persistence adapters store every module's aggregates in PostgreSQL, and Planning's read
side reads its own for the planning screen, Customers & Orders' its own for the customer search and list, the flagged addresses, the geocoding backlog, a date's orders and the search of every order, and Fleet's its own for the register and the drivers.
[architecture.md](docs/architecture/architecture.md) describes that system as it is, and
[code-structure.md](docs/architecture/code-structure.md) the repository layout.

The decided design is the domain document, the tech stack and the ADRs, which the team builds
from, with the [roadmap](docs/roadmap.md) for dates:

- [domain_layer_design.md](docs/architecture/domain_layer/domain_layer_design.md): the bounded
  contexts, aggregates, events and the rules between them. Where the tech stack disagrees with
  it, it wins.
- [tech_stack.md](docs/architecture/tech_stack.md): every tool and version, why it won, and the
  milestone it is adopted at.
- [docs/ADRs/](docs/ADRs/README.md): each decision and its reasons.

The main path: a dispatcher requests a solve, the core queues a solve job, sends the whole
problem with its travel-time matrix to the optimizer, keeps only a validated result, and pushes
progress to the web app over server-sent events, which the web app polls for until they are built
([ADR-052](docs/ADRs/ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md),
[ADR-044](docs/ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md),
[ADR-026](docs/ADRs/ADR-026-server-sent-events-and-push-for-live-updates.md),
[ADR-202](docs/ADRs/ADR-202-the-web-app-polls-a-solve-until-the-event-stream-is-built.md)).

## Tech stack

| Layer | Technology | Version | Why |
|---|---|---|---|
| Core backend | Java, Spring Boot, Spring Data JPA, Spring Modulith; libphonenumber, JTS, JSpecify; uuid-creator | 25, 4.1.4, version from the Spring Boot parent, 2.1.3; 9.0.46, 1.20.0, version from the Spring Boot parent; 6.1.1 | The team's strongest stack; mature ecosystem for the adapters. Spring Modulith checks the modules' boundaries and keeps each event with the change that published it until its listener completes. libphonenumber parses phone numbers and JTS checks the service area, both in the pure domain; JSpecify marks null-safe packages; uuid-creator makes the UUIDv7 IDs, which the JDK can't |
| Database | PostgreSQL 18.7; Flyway (version from the Spring Boot parent) | 18.7 | Relational data with real constraints; versioned SQL migrations |
| Optimizer | Python, FastAPI, NumPy, OR-Tools | 3.14, 0.162, 2.5.4, 9.15 | OR-Tools' richest bindings; algorithm work iterates apart from the backend; NumPy holds the validator's arrays |
| Web app | React, TypeScript, Vite; TanStack Router, Query and Table, Mantine, i18next; React Hook Form, Zod, libphonenumber-js; openapi-fetch | 19.3, 6.0, 8.4; 1.171, 5.108, 9.3, 9.9, 27.2; 7.94, 4.6, 1.13; 0.17 | Web app for every role; its driver screens also work in a phone's browser. Typed routes, an in-memory server cache, right to left through one provider, one strings package for both apps, and forms whose schemas both apps share |
| Phone app | React Native, Expo | 0.88, SDK 58 | One codebase for iOS and Android, for every role |
| Contracts | OpenAPI, Redocly CLI; openapi-generator (core), openapi-typescript (apps), datamodel-code-generator (optimizer) | 3.1, 2.72; 7.28, 7.13, 0.115 | Each side is built against the contract, not against the other side |
| Tests | JUnit + Testcontainers, ArchUnit, Spring Modulith's test support, WireMock, pytest + Hypothesis, vrplib, import-linter, Vitest, MSW, user-event, Jest | ArchUnit 1.5.1, WireMock 3.13.3, Hypothesis 6.170, vrplib 2.2.0, import-linter 2.16, MSW 3.0, user-event 14.6 | Real PostgreSQL in tests, never an in-memory stand-in; WireMock stubs the optimizer on loopback; ArchUnit, import-linter and ruff keep each domain pure, and Spring Modulith's `verify()` keeps the core's modules apart; vrplib reads the Solomon instances the validator is checked against |
| Tooling | mise, just, uv, pnpm (web app), npm (phone app), lefthook, commitlint, Gitleaks, OSV-Scanner | 2026.12, 1.59, 0.12, 12.23, 11, 2.3, 21.3, 8.30, 2.7 | One file of tool versions for every laptop and CI; one command set locally and in CI; each commit checked before it is made; one audit across every ecosystem |

TypeScript is held at 6.0 because typescript-eslint does not support 7 yet
([ADR-039](docs/ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md)).

This table is what the code uses today. [tech_stack.md](docs/architecture/tech_stack.md) decides
the stack for the Alpha and after, and ADR-038 to ADR-047 (Accepted, in the
[ADR index](docs/ADRs/README.md)) record where it departs from today's: the phone app's move to
pnpm. ADR-038's mise pins every toolchain
([ADR-182](docs/ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)). ADR-040's
Spring Modulith is in the tree
([ADR-166](docs/ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)). ADR-039's pnpm workspace in `src/frontend` already holds the
web app and the shared packages, and the phone app joins it at M10. ADR-038's Java 25 is already in the tree, and
[ADR-123](docs/ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md)
keeps the layout and renames three components, which the tree already uses.

## Configuration

`just core-run` needs no configuration: it starts its own database, and runs the `dev` profile,
whose stand-in session signs in as the seeded Dispatcher every call to `localhost` or `127.0.0.1`
from the web app's own origin or from a client that is no browser, until sign-in exists
([ADR-147](docs/ADRs/ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md),
[ADR-148](docs/ADRs/ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md)).
It listens on `127.0.0.1` alone, so the phone app reaches it as `localhost`: the iOS simulator does
so itself, and an Android emulator or device through `adb reverse tcp:8080 tcp:8080`.
Once started, the core stores each account on `src/backend/core/src/main/resources/seeded-accounts.properties`
that its database lacks: an Admin, a Dispatcher and the demo day's five Drivers. It adds only
what is missing, so on `just dev`'s database, which outlives a restart, an account you changed
stays changed until `just db-reset`
([ADR-133](docs/ADRs/ADR-133-a-startup-step-is-a-job-and-access-declares-one.md)).
To try another role for one run, set the stand-in's entry on that command alone, as
`DISPATCHFLOW_STANDIN_ACCOUNT=driver just core-run`, or `admin`: don't export it, because the core
refuses to boot with it set under any other profile. To run the core jar against a real database, the database needs the two roles that `infra/deploy/postgres/initdb/create-roles.sql`
creates from `DISPATCHFLOW_OWNER_PASSWORD` and `DISPATCHFLOW_APP_PASSWORD`
(`infra/deploy/.env.example`). First run the `migrate` command with the variables below set to
`dispatchflow_owner`: it applies the migrations and exits, non-zero when one fails. Then start the
core with them set to `app`
([ADR-145](docs/ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md)).
Under `dev`, the core also stores the seeded accounts in whatever database it connects to
([ADR-133](docs/ADRs/ADR-133-a-startup-step-is-a-job-and-access-declares-one.md)): never point a
`dev` core at a database whose accounts you keep.
Keep the two in separate files, so the core never gets the owner's password: with the image that
`src/backend/core/Dockerfile` builds (its context is the repository's root), `docker run --ulimit core=1 --env-file migrate.env <image> migrate`, then
`docker run --ulimit core=1 --env-file core.env <image>`; the limit keeps a crash from saving the
process's memory on the host ([ADR-226](docs/ADRs/ADR-226-a-service-that-crashes-leaves-no-copy-of-its-memory-on-its-host.md)). The image holds no service-area boundary, so add
`-v <repo>/infra/osrm/beer-sheva.geojson:/app/service-area/beer-sheva.geojson:ro` to that run and set
`DISPATCHFLOW_SERVICEAREA_BOUNDARY=/app/service-area/beer-sheva.geojson` in `core.env`, as
`infra/deploy/compose.dev.yaml` does. With a jar that `./mvnw package` builds, load each file in
a subshell, for example `(set -a; . ./migrate.env; java -jar target/core-<version>.jar migrate)`,
rather than typing a password into an `export`. Until the adapter its stand-in holds the place of
is built (#193), the core starts only under the `dev` or
`test` profile, and refuses to start under any other
([ADR-140](docs/ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md), decision 10): put
`SPRING_PROFILES_ACTIVE=dev` and a `DISPATCHFLOW_STANDIN_ACCOUNT` in `core.env`, as
`infra/deploy/compose.dev.yaml` sets them for its core.
`src/backend/core/.env.example` lists the core's; Spring Boot does not read a `.env` file itself, so
export them, or pass the file to Docker with `docker run --env-file .env`.

| Variable | Purpose | Default | Required |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL of the PostgreSQL database | none | Yes |
| `SPRING_DATASOURCE_USERNAME` | Database user: `app` for the core, `dispatchflow_owner` for `migrate` | none | Yes |
| `SPRING_DATASOURCE_PASSWORD` | That user's password | none | Yes |
| `DISPATCHFLOW_SOLVE_DOORWINDOWRATE` | The cost of a minute outside an order's door window, as a multiple of a minute's travel (BR-120) | `5` | No |
| `DISPATCHFLOW_SOLVE_LATENESSRATE` | The cost of a minute late, as a multiple of a minute's travel (BR-115) | `5` | No |
| `DISPATCHFLOW_SOLVE_MOVEDSTOPCOST` | What moving a planned stop costs a re-optimization, with its unit (BR-115) | `5m` | No |
| `DISPATCHFLOW_SOLVE_BREAKSRESERVED` | Whether routes reserve time for drivers' breaks (FR-81) | `false` | No |
| `DISPATCHFLOW_OPTIMIZER_BASEURL` | Where the optimizer answers, an `http` or `https` URL with a host; the core refuses to start without it | none | Yes |
| `DISPATCHFLOW_OSRM_BASEURL` | Where our own OSRM answers, which the core asks how far a geocoded point is from a road (ADR-085), a solve's travel times and a route's line, an `http` or `https` URL with a host; the core refuses to start without it. Never a public OSRM: every call carries customers' points (NFR-209) | none | Yes |
| `DISPATCHFLOW_OPTIMIZER_GRACE` | How long past a solve's limit the core waits for the optimizer's answer, with its unit; a bare number or a negative value is refused | `30s` | No |
| `DISPATCHFLOW_OSRM_TIMEOUT` | How long the core waits for OSRM's whole answer to a solve's travel times or a route's line, with its unit (the road snap waits a fixed 5 seconds); a bare number, zero or a negative value is refused | `10s` | No |
| `DISPATCHFLOW_GEOCODER_MODE` | `fake` asks the fake Esri, `real` asks Esri on a team member's card, with no cap; the `test` profile refuses `real` | `fake` | No |
| `DISPATCHFLOW_ESRI_FAKEBASEURL` | The fake Esri's geocode service, an `http` or `https` URL ending in `/arcgis/rest/services/World/GeocodeServer`; `fake` mode refuses to start without it | none | In `fake` mode |
| `DISPATCHFLOW_ESRI_API_KEY` | Esri's key, a secret: only in a git-ignored `.env` | none | In `real` mode |
| `DISPATCHFLOW_SERVICEAREA_BOUNDARY` | The GeoJSON file of the service area's boundary (FR-320); the core refuses to start if it holds no valid area in degrees | The committed clip, `../../../infra/osrm/beer-sheva.geojson`, reached only from `src/backend/core` | When run from any other folder, such as the image |

The four `DISPATCHFLOW_SOLVE_` values default in the core's `application.properties`; a variable set
empty hides its default and stops the start, so leave one unset rather than empty
([ADR-187](docs/ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)).

The optimizer's address has no default. `just dev` sets `http://optimizer:8000` for its core, and
`just core-run` reads `http://localhost:8000`, where `just optimizer-run` listens, from
`src/backend/core/src/test/resources/core-run.properties`; a variable you export for that run
overrides it. While no optimizer answers there, a solve that reaches it ends as *optimizer
unavailable*.

The fake Esri's address has no default either. `just dev` sets
`http://wiremock:8089/arcgis/rest/services/World/GeocodeServer` for its core, and `just core-run` reads
`http://127.0.0.1:8089/arcgis/rest/services/World/GeocodeServer`, the port the dev stack's `wiremock` service publishes,
from the same file.

OSRM's address has no default either. `just dev` sets `http://osrm:5000` for its core, and
`just core-run` reads `http://127.0.0.1:5000`, the port the dev stack's osrm service publishes, from
the same file, though `just core-run` still solves on made-up straight-line times. While no OSRM
answers there, a found point waits, and the geocoding job tries it again 15 minutes later (FR-64),
and a solve under `just dev` fails as *road network unavailable*.

The optimizer reads six optional variables: three about its logs, of which `just optimizer-run` sets
the first two, and three about its solves. An empty log variable counts as unset. Its grace is its
own, apart from the core's `DISPATCHFLOW_OPTIMIZER_GRACE`:

| Variable | Purpose | Default | Required |
|---|---|---|---|
| `DISPATCHFLOW_LOG_FORMAT` | The console's format: `json`, or `console` for readable lines | `json` | No |
| `DISPATCHFLOW_LOG_FILE` | A file that also receives every line as JSON | none | No |
| `DISPATCHFLOW_LOG_LEVEL` | The lowest level written, uvicorn's lines included: `DEBUG`, `INFO`, `WARNING` or `ERROR` | `INFO` | No |
| `DISPATCHFLOW_SOLVER_GRACE_SECONDS` | How long past its time limit a solve may run before it is stopped | `30` | No |
| `DISPATCHFLOW_SOLVER_LONGEST_LIMIT_SECONDS` | The time limit a solve under a solution or iteration budget counts as | `60` | No |
| `DISPATCHFLOW_SOLVER_RESTART_PAUSE_SECONDS` | How long after a solver worker fails to load the next is started | `30` | No |

`.env` files are ignored by git. Never commit real values.

## Development

**Branches and pull requests.** `main` is production and `dev` is development. Branch off `dev`
as `type/short-kebab-description` (for example `feat/order-csv-import`) and open the pull request
back into `dev`. Pull requests are squash-merged, so the title is the commit: write it as a
[Conventional Commit](https://www.conventionalcommits.org/), `type(scope): imperative subject`, of
about 64 characters at most, since GitHub adds ` (#N)` to it.
Fill in the template and link the issue with `Closes #N`. `dev` reaches `main` through a merge
commit, never a squash or a rebase: GitHub's contribution graphs count only commits on `main`, and
only a merge commit brings every author's commits there unchanged
([ADR-191](docs/ADRs/ADR-191-dev-reaches-main-by-a-merge-commit-and-the-root-claude-md-holds-12500-characters.md)).

**Every component has the same verbs:**

| Command | What it does |
|---|---|
| `just <component>-setup` | Install that component's dependencies |
| `just <component>-check` | Everything CI checks for it |
| `just <component>-format` | Reformat its code |
| `just <component>-run` | Start it (core, optimizer, web, mobile) |

The components are `core`, `optimizer`, `research`, `web` and `mobile`. `just` lists every
recipe; `just check` and `just format` run them all. `just e2e-setup`, `just e2e-check` and
`just e2e-format` do the same for the browser tests in `tests/e2e`. The `web` recipes run from the pnpm
workspace in `src/frontend`, so they also set up and check the shared packages. `just infra-check`
and `just infra-format` cover the development stack in `infra/deploy`, which `just dev`,
`just dev-down` and `just db-reset` run, whose map files `just data` builds, and whose empty database
`just seed` gives a day to plan. `just gen`
regenerates the code built from the contracts, which is never committed: the core's interfaces and
models, which every core build writes into `src/backend/core/target/generated-sources/openapi` too,
its optimizer client, which every core build writes into
`src/backend/core/target/generated-sources/optimization-api` too, the optimizer's models, which
`just optimizer-setup`, `just optimizer-check` and `just optimizer-run` write into
`src/backend/optimizer/src/dispatchflow_optimizer/adapters/inbound/http/generated` too, and the
apps' client types, which
`just web-setup` and `just web-check` write into
`src/frontend/packages/api-client/src/generated` too.

**Adding a feature end to end:** start from the requirement it delivers in
[requirements.md](docs/requirements/requirements.md), the aggregate that owns its rule in the
[domain design](docs/architecture/domain_layer/domain_layer_design.md#4-aggregates-context-by-context),
and the milestone it belongs to in the
[roadmap](docs/roadmap.md#2-milestones);
change the contract in `contracts/` first;
implement the domain, then the use case, then the adapter in `src/backend/core` (and in the optimizer
if it needs new solving behaviour); then the client screens; tests at each layer; and update the
requirements, architecture and ADRs in the same pull request.

Rules for code, tests and commits are in [.claude/CLAUDE.md](.claude/CLAUDE.md), with backend and
frontend specifics in `src/backend/CLAUDE.md` and `src/frontend/CLAUDE.md`, and each component's
own rules and commands in a `CLAUDE.md` inside it. `.claude/agents/` holds four team agents, for
code review, security review, debugging and tests. `.claude/skills/` holds three team skills for the
branch workflow: finishing work into a pull request, syncing with `dev`, and acting on review
comments. The rules apply to people and to coding assistants alike.

## Testing

| Layer | Covers | Command |
|---|---|---|
| Core unit (`*Test`) | Domain and use cases, no I/O. Today: the shared kernel's values, the eight modules' domains, the ArchUnit rules (purity, shape, package structure, the application layer's shape and the JPA mapping), Spring Modulith's module check (`ModularityTest`), the event registry's retry rule, the clock and ID adapters, the problem factory, `web`'s trace filter, log scrubber, error handlers and call wrapper, Audit's audit log and refusal helper, and each use case that is built, against in-memory fakes of its ports; the others are declared, not built, so none has a behaviour test yet | `just core-check` |
| Core integration (`*IT`) | Against a real PostgreSQL in a container. Today: the application starts, each module's aggregates are saved and loaded, with a damaged stored value refused, the shared version helper's saves, conflicts and storing of the kernel's values are checked, each module of the graph has exactly one schema of its name and Flyway has nothing pending or failed, the audit trail is append-only for `app` and its purge deletes nothing a year old or younger, the audit log's records commit or roll back with their transaction, the event registry stores a publication with its change and the kernel's job resubmits and purges publications, `web`'s pieces are wired in the whole application, Planning's read side gives each plan, route and solve job as it is stored, and each client API operation answers through its generated interface | `just core-check` |
| Optimizer | The domain (the validator's crafted-violation catalogue, Hypothesis properties, Solomon best-known solutions accepted), the OR-Tools solver, the `Solve` use case and solver registry on fake solvers, the stopwatch, the HTTP adapter, the dependency boundary and import-linter | `just optimizer-check` |
| Research | Its environment, with the optimizer and PyVRP installed, the order generator, and `just seed`'s day and command, against an in-memory core | `just research-check` |
| Web app | Components in jsdom (Vitest + Testing Library), with MSW failing any request no handler answers; the shared packages' lint, format and tests | `just web-check` |
| Phone app | Components (Jest + React Native Testing Library) | `just mobile-check` |
| Browser | The web app's production build in Chromium (Playwright): the map draws under the Content Security Policy, loads nothing from another origin and shows its credits; a customer's location is placed by the keyboard alone and by a click ([ADR-232](docs/ADRs/ADR-232-the-map-worker-loads-from-our-own-origin.md)) | `just e2e-check` |
| Contracts | Both OpenAPI documents lint clean | `just contracts-check` |
| Dependencies | Known vulnerabilities in every lockfile and the pom | `just audit` |
| Secrets | Gitleaks over the checked-out branch's whole history, with `.gitleaks.toml`'s accepted findings | `just secrets` |
| Commit messages | A Conventional Commit, first line under 72 characters: each commit in the `commit-msg` hook, each pull request's title with the ` (#N)` GitHub adds in CI (`pr-title.yml`) | `just commit-message-check <file>` |
| Development stack | The checker's own rules; then the Compose file publishes only on `127.0.0.1`, gives each service only its own secrets, hardens every service, every capability dropped and no copy of its memory left by a crash ([ADR-226](docs/ADRs/ADR-226-a-service-that-crashes-leaves-no-copy-of-its-memory-on-its-host.md)), puts any profiled one under `data`, as `user: "<uid>:<gid>"` with both numbers non-zero, any added group a non-zero number too, and no capabilities, runs each hook, and each step another service waits on, as a numeric non-root `"<uid>:<gid>"`, runs no hook privileged, sets no key of the file, a service, a build or a volume that no rule reads (ADR-167), such as `jobs:` or `pre_start`, uses only the default network under the project's name, with no `network_mode`, names a logging driver that keeps its lines on the laptop, names `include` or `extends` on no line but a comment, reads nothing from outside the repository and binds nothing writable, sets no user, group, power, limit, image, log driver or mount through a variable, and creates no volume but the database's; the tiles service runs the justfile's Caddy image, and its Caddyfile sends `nosniff` and a sandboxing policy on every answer, gives `.pmtiles` and `.pbf` a binary type, and lists no folder; the osrm service logs only errors, since a warning of OSRM's holds the coordinates of a failed `GET` ([ADR-224](docs/ADRs/ADR-224-osrm-logs-only-errors-so-no-customers-coordinates-reach-its-log.md)); the whole stack starts healthy with no main process or health check as root or in root's group, by any of its ids; `migrate`, the roles, #250's server settings, the JVM zone and the web app's proxy check out | `just infra-check` |

Test names follow Given/When/Then. CI runs every row above on every push to `dev` and `main`, and
every row but the secret scan on every pull request into them; the secret scan runs on every push
to any branch
([ADR-206](docs/ADRs/ADR-206-ci-builds-a-branch-through-its-pull-request-and-scans-every-push-for-secrets.md)).
Any red job fails its check. `toolchain.yml` also runs `just setup` and
the checks that need no Docker on Windows and macOS, and commits through the git hooks there,
whenever a toolchain file or a hook's tool or settings change. The end-to-end flows on the whole stack
(`tests/e2e`) and the load tests (`tests/load`) are not written yet. There is no coverage threshold.

## Project structure

```text
src/
  backend/core/        REST API and system of record (Spring Boot)
  backend/optimizer/   optimization service (FastAPI)
  frontend/web/        web app (React + Vite)
  frontend/mobile/     phone app (Expo)
  frontend/packages/   shared TypeScript packages: eslint-config, tsconfig, i18n, formatters, schemas, map-style and api-client
  research/            benchmarks, simulation, order generator, and the day `just seed` loads; never deployed
contracts/             versioned OpenAPI contracts between the components
tests/                 cross-component tests only: e2e/, load/
infra/                 the map's boundary and the osmium image (osrm/), deployment (deploy/) and, from M13, terraform/
data/                  built map, routing and benchmark data; git ignores its contents
logs/                  local runs' JSON logs; git ignores its contents
docs/                  requirements, architecture and design, ADRs, the roadmap, presentations
justfile               every command, the same locally and in CI
mise.toml, mise.lock   every toolchain's exact version, and each download's checksum
lefthook.yml           the git hooks: secrets, format and lint before a commit, then its message
.lefthook/             the script that hands a commit's message to its check
.gitleaks.toml         the secret scan's rules and accepted findings
```

[ADR-123](docs/ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md) (Accepted) decides this tree and its component names.

## Design decisions

**Domain-driven design, built as ports and adapters**
([ADR-001](docs/ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md)): business
rules import no framework, database or network call, so they are tested without any of them; the one
exception is the persistence annotations that [ADR-126](docs/ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md)
allows on the domain classes, in place of a second set of entity classes. Cost: mapping between domain
objects and API types, and a domain that carries annotations.

**A Java core and a separate Python optimization service**
([ADR-002](docs/ADRs/ADR-002-core-backend-and-separate-optimization-service.md)): the solvers run
in Python, beside OR-Tools' richest API and the research tooling, while the core keeps the data.
Cost: two languages, and one more service to run.

**Every solver behind one port** ([ADR-004](docs/ADRs/ADR-004-pluggable-solver-port.md)): solvers
are chosen by name and judged by one validator and one objective, so OR-Tools and our solver are
compared on equal terms. Cost: the shared problem model must fit both solvers.

**OR-Tools first, our own solver as research**
([ADR-005](docs/ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md)): the product
never waits on research. Cost: the research solver must earn its place in measured benchmarks.

**One command runner, the same recipes in CI** ([ADR-009](docs/ADRs/ADR-009-just-as-the-single-entry-point.md),
[ADR-015](docs/ADRs/ADR-015-ci-one-workflow-one-job-per-component.md)): CI calls the same `just`
recipes developers run, and jobs are never skipped by path filters, so a required check never
hangs. All ten jobs, the secret scan among them, and the pull request title's check are required
checks on `dev` and `main`
([ADR-135](docs/ADRs/ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md),
[ADR-151](docs/ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md),
[ADR-182](docs/ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md),
[ADR-232](docs/ADRs/ADR-232-the-map-worker-loads-from-our-own-origin.md)).
Cost: every contributor installs mise, and CI builds every component on every pull request.

The other decisions, including the repository layout, the two clients and the tooling, are in
the [ADR index](docs/ADRs/README.md). It also lists ADR-037 to ADR-047, accepted in this round, on
2026-11-13 and 2026-11-14 (ADR-123 has since superseded ADR-037), and ADR-048 to ADR-093, which record the rest of the decisions. Each
supersedes, amends or extends the ADRs its status names, to match the design documents. The code
does not follow them yet. ADR-094 to ADR-096 settle three points found open afterwards: the
contract check's base branch, the zod and deepmerge advisories, and the root `CLAUDE.md`. ADR-097
to ADR-118 record decisions taken while the domain layer was built, reviewed and split into packages,
ADR-119 and ADR-120 the declaration of the application layer, ADR-121 its review, ADR-122 the
finish skill without an agent review, ADR-123 the grouped layout with three renamed components,
ADR-124 what a `CLAUDE.md` holds, and ADR-125 when a folder splits into subfolders.

## Status and limitations

**Pre-alpha.** Shipped: a skeleton for each of the five components, with its build, formatter,
linter, tests and CI job; the two contracts; the optimizer's and the core backend's health probes; and
the Compose development stack, which `just infra-check` checks.
The domain layer is being built ahead of its milestones: the core's shared kernel with its purity
rules, the domains of `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning` and
`reporting`, the core's persistence (Flyway migrations, mapped aggregates and a PostgreSQL adapter
for each of those eight modules, with the two database roles and the `migrate` command that applies
the migrations), and the optimizer's domain for daily solves and re-optimizations
(the validator, the objective and the drop reasons). The optimizer's OR-Tools solver routes a daily
problem within capacity and time, honours its pins, and drops what doesn't fit. The optimizer's `Solve` use case calls it and judges
what it returns, and `POST /v1/solve` runs it. The application layer is declared ahead too, in the core and in
the optimizer: every use case, query, port and module API has its signature, and every body that would
do work throws "To Be Implemented." ([ADR-119](docs/ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md), [ADR-132](docs/ADRs/ADR-132-unbuilt-bodies-say-to-be-implemented.md)), but for the audit log, wired to record a changing call's refused 401, a lost race and a request that breaks the contract, and every changing use case's outcome as each is built, and its `Refusals` helper, beside the database function that will delete the records older than a year once the nightly retention run calls it ([ADR-149](docs/ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md)), and for Planning's `OpenPlan` and `RequestSolve`, the first use cases a controller serves, through the client API's `openPlan` and `requestSolve`, the planning screen's reads in `PlanQueries`, `SolveQueries` and `RouteQueries`, and `RunSolveJob`, which the daily lane's worker runs on each queued job, with the daily request `SolveRequestAssembler` builds ([ADR-187](docs/ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)), and `ApplySolveResult` and `RecordSolveFailure`, which give a job's end to its plan, and the first use cases of Access, Customers & Orders and Fleet, which [bounded-contexts.md](docs/architecture/bounded-contexts.md) lists with the rest.

Planned: the [roadmap](docs/roadmap.md) has the course calendar, the milestones M0 to M13, and the
definition and demo script of the Alpha (M0 to M5).

Known limitations:

- Nothing is deployed; there is no staging or production environment yet.
- Seven vulnerabilities in the phone app's build, lint and test tooling are ignored by the audit
  until 2027-01-31. All seven were accepted: one minimatch and one glob advisory in ADR-023, a
  second of each in ADR-163, the parse5 advisory in ADR-208, and two more glob advisories in
  ADR-241. The reasons are in `src/frontend/mobile/osv-scanner.toml`
  ([ADR-016](docs/ADRs/ADR-016-dependency-audit-with-osv-scanner.md),
  [ADR-023](docs/ADRs/ADR-023-accept-minimatch-and-glob-advisories.md),
  [ADR-163](docs/ADRs/ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md),
  [ADR-208](docs/ADRs/ADR-208-take-spring-boot-4-1-4-and-accept-the-parse5-and-plist-advisories-until-2027-01-31.md),
  [ADR-241](docs/ADRs/ADR-241-accept-two-more-glob-advisories-and-drop-the-plist-exception.md)).

## Contributing

Work starts from an issue on the [board](https://github.com/users/NaimElijah/projects/9). Use the
issue templates (feature, bug, spike) and the pull request template. Before you push, run the
[checks of what the push changes](.claude/skills/finished-work-on-branch-and-making-pr-to-dev/checks-before-a-push.md);
CI runs the rest on the pull request. A pull request into `dev` or `main` merges once all eleven required checks pass and one other person
approves it; a push after the approval, a merge of `dev` included, needs a new one. An Admin can
merge past both
([ADR-135](docs/ADRs/ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md)).

## Licence

Proprietary, all rights reserved. See [LICENSE](LICENSE)
([ADR-017](docs/ADRs/ADR-017-proprietary-licence.md)).
