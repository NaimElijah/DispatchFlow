# DispatchFlow — Code structure

Where each kind of code and test lives, and which way dependencies point. It describes the
repository as it is today. What the system must do is in
[requirements.md](../requirements/requirements.md); why the repository is laid out this way is in
[ADR-008](../ADRs/ADR-008-monorepo-layout-under-src.md) and
[ADR-123](../ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md), why
every folder the design draws is declared ahead is in
[ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md), and why it is built and checked the way
it is in [ADR-009](../ADRs/ADR-009-just-as-the-single-entry-point.md) to
[ADR-016](../ADRs/ADR-016-dependency-audit-with-osv-scanner.md).

ADR-123 (Accepted) keeps this tree and gives three components the names they have today:
`src/backend/optimizer`, `src/frontend/web` and `src/frontend/mobile`.

Also Accepted and not in the tree yet:
[ADR-046](../ADRs/ADR-046-renovate-replaces-dependabot-and-targets-dev.md) (Renovate replaces
Dependabot).
[ADR-039](../ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md) (one pnpm
workspace for both apps) is in the tree for the web app and the shared packages; the phone app
joins it at M10. These two, with ADR-038 (in the tree since
[ADR-182](../ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)) and ADR-042, supersede or amend some of ADR-009 to ADR-016
above: ADR-010, ADR-012 and ADR-014 are superseded; ADR-009, ADR-013 and ADR-015 are amended.

> [!NOTE]
> Most folders below are still empty. A folder listed as a placeholder holds only a `.gitkeep`
> file. A package that is declared, empty holds only a `package-info.java` (Java) or an `__init__.py`
> with a docstring (Python) ([ADR-130][ADR-130]). What is real today is the skeleton, the domain
> layer of `core` and `optimizer`, and the persistence of every `core` module: each component builds,
> passes its own checks and runs a first test.

## Top level

| Path | Holds |
|---|---|
| `src/backend/core/` | The REST API and system of record: Java 25, Spring Boot 4.1.4, Maven |
| `src/backend/optimizer/` | The optimization service: Python 3.14, FastAPI, NumPy, uv |
| `src/frontend/` | The pnpm workspace's root, over `web/` and `packages/*` ([ADR-039](../ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md)): `package.json`, `pnpm-workspace.yaml` and its one lockfile, `pnpm-lock.yaml`; `.prettierrc.json`, Prettier's one file for both apps and the packages ([ADR-141](../ADRs/ADR-141-prettiers-settings-live-in-one-file-in-src-frontend.md)); `commitlint.config.mjs`, the rule for commit messages and pull request titles, with commitlint, Prettier and ESLint as the root's own development dependencies for the git hooks ([ADR-182](../ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)); and `.dockerignore`, for the web app's dev image |
| `src/frontend/web/` | The web app, for every role: React, TypeScript, Vite, pnpm |
| `src/frontend/mobile/` | The phone app, for every role: React Native, Expo SDK 58, TypeScript |
| `src/frontend/packages/` | The shared TypeScript packages ([ADR-039](../ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md)): `eslint-config`, `tsconfig`, `i18n`, `formatters`, `schemas`, `map-style` and `api-client`, all workspace packages |
| `src/research/` | Benchmarks, simulation, the order generator and the day `just seed` loads: Python, uv. Never deployed |
| `contracts/` | `client-api/v1` and `optimization-api/v1` (OpenAPI), and the Redocly lint setup |
| `tests/` | Tests that span components: `e2e/`, the Playwright tests, a package of its own on npm, and `load/`, a placeholder |
| `infra/` | `osrm/`, `deploy/` and `terraform/`. `deploy/compose.dev.yaml` runs the development stack, and `deploy/check_dev_stack.py`, with its `ruff.toml` and its tests in `deploy/test_check_dev_stack.py`, is `just infra-check` ([ADR-151](../ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md), [ADR-152](../ADRs/ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md)). `deploy/postgres/initdb/create-roles.sql` creates the two database roles in a new PostgreSQL, and `deploy/.env.example` lists the keys Compose reads ([ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md)); `deploy/tiles/Caddyfile` configures the stack's `tiles` service; `osrm/beer-sheva.geojson` is a rectangle around Be'er Sheva, Omer and Lehavim (it also covers Tel Sheva, Laqiya and the edge of Rahat), shared by the tile cut and the road network's clip (both `just data`) and #209's service area: changing it means re-running `just data`, committing the new `israel_tiles_sha256` and restarting the `osrm` service; `osrm/Dockerfile` builds the osmium image that clips the road network ([ADR-185](../ADRs/ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md)); `deploy/backup/` and `deploy/observability/` are placeholders |
| `data/` | The OSM extract, OSRM files, PMTiles and benchmark instances, once built. Git keeps the folder and ignores everything in it |
| `logs/` | Local log output. Git keeps the folder and ignores everything in it |
| `docs/` | `CLAUDE.md`, `requirements/` (with `ARD/`), `architecture/` (with `domain_layer/` and `tech_stack.md`), `ADRs/`, `roadmap.md`, `operations/` (with `data-inventory.md`), `research/usability/` (the usability study's plan, task scripts and forms' text), `presentations/`, `design/` (the web app's design: pictures of its screens and how to build one) and `brand/` (the logo files); the placeholders are `guides/he/`, `guides/en/` and `architecture/generated/` |
| `.claude/` | Claude Code's context: the root `CLAUDE.md`, the team agents (`agents/`), the team skills (`skills/`), `settings.json`, and an empty `rules/` folder ([ADR-018](../ADRs/ADR-018-ai-assistant-context-in-the-repository.md), [ADR-020](../ADRs/ADR-020-team-subagents-in-the-repository.md), [ADR-025](../ADRs/ADR-025-team-skills-in-the-repository.md)) |
| `.github/` | The CI workflow, the secret scan, the pull request title's check and the toolchain's check on Windows and macOS, Dependabot configuration, and issue and pull request templates |
| `justfile` | Every command. CI runs the same recipes. `dev`, `dev-down` and `db-reset` start, stop and reset the development stack on a laptop, `seed` loads a day to plan into its empty database, and `gen` regenerates the code built from the contracts |
| `README.md`, `.editorconfig`, `.gitattributes`, `.gitignore` | The readme, and the editor, line-ending and ignore settings |
| `mise.toml`, `mise.lock` | Every toolchain's exact version, which `mise install` installs, and each download's checksum ([ADR-182](../ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)) |
| `lefthook.yml` | The git hooks: a secret scan, and the format and lint of the staged files, before each commit; commitlint on its message |
| `.lefthook/commit-msg/commitlint.sh` | The commit-msg job's script, which passes git's message file to `just commit-message-check` whole, a path with a space included ([ADR-183](../ADRs/ADR-183-the-audit-of-adr-180-to-182-tightens-the-hooks-the-title-check-the-secret-scan-and-the-schema-tests.md)) |
| `.gitleaks.toml` | Gitleaks' rules, and each finding accepted as no secret, with its reason |
| `LICENSE` | Proprietary, all rights reserved ([ADR-017](../ADRs/ADR-017-proprietary-licence.md)) |

Each component has its own manifest, and each except `core` (Maven) has a lockfile. The web app's
lockfile is the workspace's, `src/frontend/pnpm-lock.yaml`, which it shares with the packages. The
one link at build time is `research`'s path dependency on `optimizer`, below.

`src/backend`, `src/frontend`, each component, `contracts/`, `contracts/client-api/`, `docs/`,
`infra/` and `.github/` also hold a `CLAUDE.md` with the rules for that folder, and a few narrower
folders hold one of their own.

## How the components depend on each other

```mermaid
flowchart LR
    web["web"] -->|"client API"| core["core"]
    mobile["mobile"] -.->|"client API"| core
    core -->|"optimization API: solve"| optimizer["optimizer"]
    research["research"] -->|"editable path dependency"| optimizer
    research -->|"client API: just seed"| core
```

A dotted arrow is a contract that is defined but that no code calls yet. A solid arrow exists today:
the web app's calls to `core`, the core's call to the optimizer's `solve`, and `research`'s
build dependency and its `just seed`.

- The two frontends talk only to `core`, through `contracts/client-api/v1`. `core` serves that
  contract. `research`'s seed is its one other client, and calls a development core alone
  ([ADR-221](../ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md)).
- `core` is the only client of `optimizer`, through `contracts/optimization-api/v1`. `optimizer` serves
  that contract.
- Neither side owns a contract, so the contracts sit at the root, outside every component.
- Today `contracts/client-api/v1`, served under `/api/v1`, declares thirty-five operations, Planning's
  `listPlansOnDate`, `openPlan`, `getPlan`, `requestSolve`, `getSolveProgress` and `getRouteShape` and
  Customers & Orders' `registerCustomer`, `searchCustomers`, `listCustomers`, `findLikelyDuplicateCustomers`, `listFlaggedCustomers`, `getGeocodingBacklog`, `placeCustomerLocation`, `placeOrder`, `listOrdersOnDate`, `searchOrders`, `previewOrderImport`, `getOrderImport`, `confirmOrderImport` and `discardOrderImport` and Fleet's `getFleetRegister`, `addDepot`, `changeDepot`, `changeDepotHours`, `addVehicle`, `changeVehicle`, `listDrivers`, `registerDriver`, `changeDriverDetails`, `listUnlinkedDriverAccounts`, `getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle` and `unassignVehicle`, which `core` serves, and `contracts/optimization-api/v1` declares three: `GET /health/liveness`,
  `GET /health/readiness` and `POST /v1/solve`. `optimizer` serves them, and `core` calls the last
  through the client it generates at every build (#198).
- `research` installs `optimizer` from `../backend/optimizer` as an editable path dependency, and adds
  PyVRP. The optimizer's environment never contains PyVRP:
  `src/backend/optimizer/tests/test_dependency_boundary.py` fails if PyVRP is installed there or locked
  in its `uv.lock` ([ADR-004](../ADRs/ADR-004-pluggable-solver-port.md)).
- A change to `src/backend/optimizer/pyproject.toml` also needs `uv lock` in `src/research`.

## Inside each component

### `src/backend/core`

```text
src/backend/core/
  pom.xml, mvnw, mvnw.cmd, .mvn/   Maven and its wrapper
  CLAUDE.md                        the rules for this folder
  Dockerfile, Dockerfile.dockerignore   the image, built from the repository's root so the build
                                   sees contracts/client-api/v1 (ADR-160) and
                                   contracts/optimization-api/v1; the ignore file binds this
                                   image only
  .env.example                     the database connection keys, app's, with no values
  src/main/java/com/dispatchflow/
    DispatchFlowApplication.java   the Spring Boot entry point: it hands a first `migrate` or
                                   `schema-draft` to its command and refuses any other argument
                                   that isn't an option (ADR-146, ADR-162)
    MigrateCommand.java            the migrate step: the data source and Flyway alone, run as
                                   dispatchflow_owner before the core starts (ADR-145)
    SchemaDraftCommand.java        `just core-schema-draft`: the data source and JPA alone, which
                                   write the DDL draft and exit (ADR-126, ADR-162)
    DatabaseSessionGuard.java      refuses to start as a superuser, an owner, a member of any
                                   role, a login that switched role, or on a server whose
                                   lc_messages isn't C or POSIX (ADR-151, ADR-152)
    SchedulingConfiguration.java   @EnableAsync always, @EnableScheduling behind
                                   dispatchflow.scheduling.enabled, and the executor's cap
    MdcTaskDecorator.java          copies the caller's MDC to an asynchronous listener's thread
    StandInProfiles.java           the stand-ins' condition, exactly dev or exactly test, and what
                                   marks a deployed environment; @StandInOnly (StandInOnly.java)
                                   carries it (ADR-147)
    shared/                        the shared kernel: the typed IDs, the shared values, their
                                   errors, and the building blocks every module's domain uses
      application/                 the ports every module uses: Clock, IdGenerator,
                                   ProcessedEvents (declared), NotFound, StaleVersion, and
                                   ApplicationRefusal, which Audit's Refusals records
      adapter/out/persistence/     the persistence adapter every module shares: VersionedSave, the
                                   converters and instantiators that store the kernel's values,
                                   and id/ with the 14 typed-ID converters; an adapter, not the
                                   kernel
      adapter/out/clock/           SystemClock, the adapter of Clock
      adapter/out/uuid/            UuidV7Generator, the adapter of IdGenerator (uuid-creator)
      adapter/out/optimizer/       the client generated from optimization-api at every build
                                   into target/, and OptimizerJson, the mapper it sends with;
                                   Planning's optimizer adapter wraps it, and Reporting's will
      adapter/in/web/              Problems, the factory of every error body, ProblemItem,
                                   TraceIds, which makes a fresh trace ID, ValueFreeException,
                                   which stands in for an exception on a log line, every type
                                   and stack frame of its chain and no message (ADR-170,
                                   ADR-187), HandlerOrder,
                                   FilterOrder, the core's own filters' order, ReadsOnly, the mark
                                   of a POST that changes nothing (ADR-223), and ClientApi, the
                                   base path /api/v1 and the generated package; api/ and model/
                                   hold the code generated from client-api, which every build
                                   writes into target/generated-sources/openapi and never commits
                                   (ADR-160), beside a hand-written package-info each that names
                                   it a Spring Modulith interface (ADR-166); @RequiresCapability
                                   will join them; every module's controllers and handlers use it
                                   (ADR-140)
      adapter/in/schedule/         EventPublicationRetries, which resubmits each failed event
                                   publication every minute, at most 5 times, and purges the
                                   completed ones after 7 days (ADR-064, ADR-166)
      adapter/out/sse/             declared, empty: the registry of open event streams, which
                                   Planning's and Live Operations' sse adapters send through
                                   (ADR-140)
    access/                        a bounded context's module: domain/ (account, session,
                                   companyprofile), events/, application/ (declared, but for
                                   AccountsService, SeedAccounts and CompanyService) and adapter/ (below); at
                                   its root only package-info.java and AccessConfiguration, the
                                   @Import list of its built use cases;
                                   every module's root holds the same, as <Module>Configuration
    fleet/                         domain/ (register, roster, driver), events/, application/ and
                                   adapter/
    orders/                        domain/ (flat), events/, application/, with the geocoder's
                                   ports in port/out/geocoding/, and adapter/, with converter/
                                   and geocoding/ under out/persistence/
    planning/                      domain/ (plan, solution, drop, basis, revision,
                                   reconciliation, settings), events/, application/ and
                                   adapter/, with plan/ and matrix/ under out/persistence/ for
                                   Plan and the stored matrices, and
                                   PlanController, SolveJobController and
                                   RouteController in in/web/, three of the core's eight
                                   controllers of the client API
    audit/                         domain/ (flat), application/ and adapter/; it raises no event
    reporting/                     domain/ (baseline), application/ and adapter/; it raises no
                                   event
    messaging/                     domain/ (message, rating, settings), events/, application/ and
                                   adapter/
    liveops/                       domain/ (delivery, outcome, proof, alert,
                                   routerun), events/, application/ and adapter/
    web/                           application-wide web concerns, above the modules: nothing depends
                                   on it, and it uses only their api and events (ADR-140)
      TraceIdFilter.java           each request's trace ID, from traceparent (Traceparent.java)
                                   or made fresh, in the MDC; hands an escaped exception to
                                   Tomcat's error dispatch; refuses with 400 a path Spring
                                   can't parse
      LogScrubber.java             masks every JSON log member whose name is on its list or ends
                                   in a personal stem, registered in META-INF/spring.factories
                                   (ADR-164)
      CallWrapper.java             the handler adapter that runs every handler through CallRetry,
                                   and binds CurrentCall and CurrentActor around a call under
                                   /api
      AggregateRecords.java        the record a race's audit record names for each aggregate:
                                   a closed table, which its test holds to every root (ADR-162)
      CallRetry.java               re-runs a call that lost a race, and audits the race it answers,
                                   naming its caller and the record whose version moved; after a
                                   commit it audits nothing and answers 500
      CommitWatch.java             marks a try committed, so it isn't re-run
      Race.java                    what a lost race answers: 412, 409 or a retry, then 503
      ContractErrorHandler.java    400, 404, 405, 406, 413 and 415, Spring MVC's other errors and
                                   Tomcat's parameter refusals, and the refused audit record of a
                                   changing call refused before its handler starts;
                                   ContractBreaks.java builds the failing items
      KernelErrorHandler.java      the kernel's errors: 401, 403, 404, 409, 412, 422 and 503, and
                                   500 for a damaged stored value, a race after a commit and a
                                   refusal that is only another exception's cause
      UnexpectedErrorHandler.java  answers an unhandled exception with a 500 problem body
      ErrorEndpoint.java           the last resort: answers as a problem an error no handler
                                   answered, or that a servlet filter raised
      WebCodes.java                the codes web answers of its own, 401 ACCESS_TOKEN_REFUSED
                                   among them
      ClientApiPaths.java          serves a class that implements a generated interface under
                                   the literal prefix /api/v1, with no Spring API versioning
                                   (ADR-160)
      NoStoreFilter.java           Cache-Control: no-store, no-transform on every /api/ answer
                                   (ADR-157, ADR-160)
      ServedJson.java              the served JSON converter refuses unknown and duplicate keys
                                   and a value in another form than the contract's (ADR-212),
                                   leaves absent values out, and writes each instant in UTC
                                   to the millisecond (ADR-155)
      ServedParameters.java        reads a path's, a query's and a header's values only in the
                                   contract's form (ADR-212)
      ContractForms.java           the contract's form of a date, an ID and a parameter's whole
                                   number, which those two read
                                   through
      BodySizeLimit.java           caps at 1 MiB what a converter reads of a request body
      security/                    who the caller is (ADR-140, ADR-147): StandInSession, the
                                   filter that signs a request in as a seeded account under dev or
                                   test alone; StandInGuard, which refuses to boot with it
                                   anywhere else; AccessInterceptor, which builds the Caller
                                   of each call under /api/ or answers 401, by throwing
                                   NotSignedIn, which
                                   NotSignedInHandler answers; AccessInterceptorRegistration puts
                                   it in front of /api/**; Caller, who makes a call: its
                                   CallContext and, when signed in, its Actor; SignedInCaller, the
                                   request's principal; SeededAccounts, the shared list as the
                                   stand-in reads it
      stream/                      declared, empty: the event stream's endpoint, its heartbeat and
                                   the SessionsRevoked listener
      e2e/                         declared, empty: the end-to-end tests' control endpoints, under
                                   the e2e profile
      package-info.java
  src/main/resources/
    application.properties         Flyway off: the core never migrates; the solve worker on, and
                                   the solve's four configured values (ADR-187)
    application-schema-draft.properties  the profile the schema-draft command runs under
    application-dev.properties     the dev profile: the seeded list's import and the loopback
                                   address; never Flyway, and no stand-in account (ADR-147)
    seeded-accounts.properties     the one shared list of seeded accounts, which dev and test
                                   import (ADR-133, ADR-147)
    META-INF/spring.factories      registers LogScrubber, so no customizer setting can remove it
                                   (ADR-164, ADR-165)
    db/migration/                  Flyway migrations: V1 creates the eight schemas, then one per
                                   module, V2 access, V3 audit, V4 fleet, V5 liveops, V6
                                   messaging, V7 orders, V8 planning and V9 reporting; V10 refuses
                                   a negative list position on every list table; V11 grants app
                                   what each adapter runs; V12 adds the audit purge and its
                                   cutoff; V13 creates the events schema and Spring Modulith's
                                   event publication table (data-model.md, ADR-166); V14 adds
                                   orders.import_rejected_row (ADR-172); V15 adds a solve job's
                                   objective and stats (ADR-187); V16 inserts the one
                                   access.company_profile row (ADR-190); V17 keeps a job's seed
                                   within 0 to 2,147,483,647; V18 lets a job's stats come with
                                   or without a replay count; V19 adds orders.geocode_cache
                                   (ADR-173); V20 adds orders.customer_order.placed_at, the time
                                   an order joined its date (BR-71); V21 adds
                                   orders.geocode_request and orders.geocode_tries, the geocoding
                                   outbox and its daily count (ADR-204); V22 lets an audit record
                                   name a date's roster (ADR-220); V23 adds
                                   orders.import_row.cell_texts (ADR-228); V24 adds
                                   planning.plan_matrix (ADR-231)
  src/test/java/com/dispatchflow/
    shared/                        the kernel's tests, and DomainAssertions, the refusal helper
                                   every module's domain tests use; AsSaved, which does to an
                                   aggregate in memory what a save does (it publishes and clears
                                   the events and moves the version), so that a domain test
                                   reaches a saved state through commands; SaveEvents, the
                                   helper that in-memory fakes use to publish events as a save
                                   does; application/ holds FixedClock and SequentialIds, which the
                                   use case tests share, and SettableClock, the clock every
                                   @IntegrationTest runs on, which starts each test at one instant
                                   and moves only forward;
                                   adapter/out/persistence/ holds the shared adapter's tests and
                                   the test-only entities Ledger and its child LedgerEntry, and
                                   EventPublicationRegistryIT, the event registry beside JPA;
                                   adapter/in/schedule/ holds the registry job's tests
    architecture/                  the JPA mapping rules and the transaction rules (ArchUnit),
                                   the error-code, event-name and refusal-test checks, and the
                                   helpers the rule tests share (ADR-125):
      application/                 the application rules, the application-refusal check, Spring
                                   Modulith's verify() and its lists' check (ModularityTest),
                                   and each module's one schema (ModuleSchemasIT)
      domain/                      the domain purity, shape and package rules
      schema/                      the database's schema against the mapping: each value its
                                   CHECKs, partial indexes and defaults name in an enum column
                                   against the enum (EnumChecksIT, with KnownCheck and
                                   CheckedValues, ADR-180, ADR-183), and the personal columns
                                   against the data inventory (PersonalColumnsIT, with
                                   DataInventory, ADR-181), both read through MappedColumns,
                                   which MappedColumnsTest holds to refuse a column no
                                   attribute maps
    archfixture/                   deliberately wrong classes that each rule must flag, one
                                   subpackage per rule under alpha/domain/ (split by kind above
                                   20 files), epsilon/ for the package rules, zeta/ for the
                                   application rules, entity/, mapping/, schema/, enumstorage/
                                   and relationship/ under alpha/domain/ and
                                   adapter/out/persistence/ for the mapping rules (the
                                   stored-form rules add a reader in each layer that may or may
                                   not hold one), theta/ for the transaction rules, and
                                   mappedcolumns/, one entity for each kind of column
                                   MappedColumns refuses, and a plain one
    access/                        that module's domain tests, in the package of the type each
                                   tests, and its adapter/out/persistence/ tests: a *PersistenceIT
                                   for each aggregate or record, and the converters' tests; and,
                                   its own beyond those, application/ holds its use cases' tests
                                   and the in-memory accounts they use, and adapter/in/job/ its
                                   seed trigger's tests
    fleet/                         the same as access/, and application/api/ FixedFleetFacts, the
                                   register and roster a solve's tests read; application/service/
                                   FleetQueriesTest, FleetFactsServiceTest and FleetDesk, which
                                   stores a depot, vans, drivers and a roster through the use cases
                                   for an IT that solves (#210), with register/ the depot and
                                   vehicle use-case tests, driver/ the driver ones and roster/ the
                                   roster ones, application/port/out/ InMemoryFleetRegisterRepository,
                                   InMemoryDriverRepository, InMemoryDayRosterRepository and
                                   FixedFleetViews, the in-memory register, driver and roster
                                   fakes and the fixed read model,
                                   adapter/in/web/ the controllers' integration tests and
                                   out/persistence/ the view's
    orders/                        the same as access/, application/api/ FixedOrdersForDate, the
                                   orders a solve's tests read, application/service/order/
                                   OrderDesk, which places a solve's orders through the use cases,
                                   and FixedOrdersViews, the views' fake, application/port/out/ the in-memory
                                   customer, order and import-batch fakes the use cases' tests use,
                                   adapter/in/web/importfile/ ImportRowParserTest, the geocoder's
                                   tests under adapter/out/geocoding/, the geocoding schedule's
                                   under adapter/in/job/, the import previews' sweep schedule's
                                   under adapter/in/schedule/, OSRM's road snap's under
                                   adapter/out/osrm/, and the cache's and the outbox's tests under
                                   adapter/out/persistence/geocoding/
    planning/                      the same as access/; the Plan's is in
                                   adapter/out/persistence/plan/, the stored matrices' in
                                   adapter/out/persistence/matrix/, and its read side's
                                   PlanningViewsPersistenceIT in adapter/out/persistence/;
                                   adapter/in/web/ holds PlanControllerIT, PlanReadsIT and
                                   the mappers' tests, adapter/in/job/ the solve worker's tests,
                                   adapter/in/listen/ the tests of a solve job's end,
                                   application/port/out/ the in-memory fakes that the use cases'
                                   tests use and the tests' straight-line travel times, which
                                   TestcontainersConfiguration imports, and application/service/ DayToSolve, the facts of
                                   a day to solve, beside SolveRequestAssemblerTest;
                                   solvejob/ holds RunSolveJobTest, RunSolveJobChangeIT, RunSolveJobIT
                                   and RunSolveJobDefectIT, and
                                   plan/reaction/ the tests of what a job's end does to its plan
    audit/                         the same as access/
    reporting/                     the same as access/
    messaging/                     the same as access/
    liveops/                       the same as access/
    shared/adapter/in/web/         the problem factory's tests, ErrorParamsTest among them:
                                   every production error's params have a mapping; and
                                   TraceIdsTest, a fresh trace ID is never all zeros; and
                                   ValueFreeExceptionTest, no message survives the stand-in
    shared/adapter/out/            the clock's and the ID generator's tests, in clock/ and uuid/
    web/                           a test per class: the handlers, the error endpoint, the trace
                                   filter and the call wrapper through MockMvc; WebIT checks them
                                   wired in the whole application, and WebOverTomcatIT behind a
                                   real Tomcat; security/, the stand-in, its guard under each set
                                   of profiles, and the access interceptor over a test-only
                                   controller
    SchedulingConfigurationTest.java     the executor, its MDC copy and the scheduling property
    TransactionalBeanTest.java           a final transactional bean fails the context
    IntegrationTest.java                 the annotation every *IT uses but the OSRM ITs, which
                                         start a real OSRM alone, and one that needs a real
                                         Tomcat: the whole app as app and PostgreSQL, under the
                                         test profile, on SettableClock
    SettableClockReset.java              puts SettableClock back at its start before each test
                                         method; SettableClockResetIT shows it does
    TomcatIntegrationTest.java           the same on a random port, in a context of its own
    CapturedLogs.java                    a unit test's view of a logger's events, read from logback
    DispatchFlowApplicationIT.java       the health probe answers UP against PostgreSQL
    DispatchFlowApplicationTest.java     the jar refuses a bare word, and `migrate` misplaced or
                                         misspelt
    DatabaseRolesIT.java                 the two roles, the migrate command and the grants' guard
    DatabaseSessionGuardIT.java          each session the core refuses to start on, against PostgreSQL;
                                         DatabaseSessionGuardTest, the messages settings
    TestcontainersConfigurationIT.java   the container and Testcontainers' own Ryuk are published on
                                         loopback alone, and its superuser's password is random
                                         (#434, #441)
    TestDispatchFlowApplication.java     what `just core-run` starts: the dev profile, Flyway on,
                                         Israel's zone set by its own main, a text console with
                                         the trace ID and JSON in logs/core.log (ADR-164)
    TestActors.java                      the Actor of any seeded entry, read from the shared list
    DaysAhead.java                       the days after SettableClock's day that each
                                         @IntegrationTest placing orders takes (BR-141); a
                                         @TomcatIntegrationTest keeps the real clock, so it never
                                         takes them
    TestcontainersConfiguration.java     the PostgreSQL container with both roles and the dev
                                         stack's server settings, the core's connection as app and
                                         the owner's pool, which Flyway runs on; it imports the
                                         tests' straight-line travel times (#197)
    LoopbackPortPublisher.java           publishes every port of every container Testcontainers
                                         starts on 127.0.0.1 alone, Ryuk's included (#441)
    DatabaseRoles.java                   the roles' names and a run's passwords, from the init script
    DatabaseOwner.java                   the qualifier of the owner's pool and JdbcClient, which a
                                         test's own damage SQL runs on
    Transactions.java                    the ITs' shared transaction helper: it runs work in a
                                         transaction of its own, as a use case would, so a test
                                         can hold two copies of an aggregate and prove a conflict,
                                         or in one it rolls back, so a test can change a seeded
                                         account and leave it as it was
    TestPersistenceConfiguration.java    what the persistence tests add: the test-only Flyway
                                         location, no archfixture in Hibernate's scan, the
                                         Transactions bean, a recorder of published events,
                                         which is a registry listener too, and the event
                                         registry's test probe, its listener and a reader of its
                                         rows (ADR-166)
  src/test/resources/
    application-test.properties    the test profile: the seeded list's import, the stand-in's
                                   account, the loopback address, Flyway in the JVM, and the
                                   scheduled jobs and the solve worker off
    core-run.properties            `just core-run`'s stand-in account, below the environment
    META-INF/services/             org.testcontainers.core.CreateContainerCmdModifier, which
                                   registers LoopbackPortPublisher (#441)
    db/fixture/                    V0_1__persistence_fixture.sql, the test-only schema
                                   persistence_fixture and its two tables behind Ledger and
                                   LedgerEntry, V0_2, app's grants on them, and V0_3, a ledger's
                                   status named in a CHECK, a partial index and an unmapped
                                   copy's default, which EnumChecksIT reads (ADR-183; migration
                                   versions V0_* are reserved for tests)
    import/                        table-a1.csv, Table A.1's columns with Hebrew sample rows,
                                   which OrderFileReaderTest and ImportRowParserTest read (#141,
                                   #183); demo-day.csv, a copy of the demo day's CSV, which they
                                   and FakeEsriStubsTest read (#179)
    orders/geocoding/              beer-sheva-public-places.csv, 111 public places with known
                                   locations, which PublicPlacesListTest checks and
                                   EsriMatchRateMeasurement, run by hand alone, sends to Esri,
                                   and a README with their source (#155, #175)
    osrm/                          test-roads.osm, a road map written by hand, whose one-way
                                   street and street joined to nothing OsrmTravelTimesIT's
                                   and OsrmRouteShapesIT's answers are read from, served by
                                   TestRoadsOsrm; invented roads, so no OpenStreetMap data
                                   (#178, #221)
    postgres-test-initdb/          isolation-default.sql, which makes the test database default
                                   to REPEATABLE READ, so the login's READ COMMITTED is what
                                   holds (ADR-162)
```

The shared kernel exists
([ADR-097](../ADRs/ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md)), and so do the
`domain` packages of `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning` and
`reporting`, and the `events` packages of the six that raise events. A domain package of more than 20
files splits into one package per aggregate, over a root that holds the module's error, then into
concept packages, wherever a group of 4 files can move
([ADR-118](../ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md),
[ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)): `access`,
`fleet`, `liveops`, `messaging`, `planning` and `reporting` are split, `orders` and `audit` are flat,
and so are the kernel's domain types and every `api`, `spi` and `events` package.
`shared/application/` is a package of its own, beside them
([ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)).
The 20-file threshold applies to every source folder, so an application package above it splits by
aggregate too, and an aggregate's package by a concept beneath it: Planning's `service` and
`port/out`, Access's `service` and `port/out`, Live Operations' `service` and `port/out`, Customers
& Orders' `service` and `port/out`, and Fleet's `service` are split. A test sits in the package of the type it tests, and a refusal
test may sit anywhere under its error's package.

Each module also has an `application` package, declared ahead of its milestone and, but for Audit's
`AuditLogService` and `Refusals`, Planning's `OpenPlan`, `RequestSolve`, `RunSolveJob`,
`SolveRequestAssembler`'s daily request, `ApplySolveResult` and `RecordSolveFailure`, Access's
`CompanyService`, and Orders'
`PlaceCustomerLocation`, `ServiceAreaCheckService`, `PreviewOrderImport`, `ConfirmOrderImport`, `DiscardOrderImport`, `ExpireImportPreviews`, `ImportQueries`' `preview` and `show`, `RegisterCustomer`, `PlaceOrder`, `CustomerQueries`, `OrderQueries`' `ofDate` and `search`, and `OrdersForDateService`'s `uncancelledOn`, and Fleet's
`FleetQueries`, `AddDepot`, `ChangeDepot`, `ChangeDepotHours`, `AddVehicle`, `ChangeVehicle`,
`RegisterDriver`, `ChangeDriverDetails`, `FillDayRoster`, `ChangeShift`, `AssignVehicle`,
`UnassignVehicle`, `RosterQueries` and `FleetFactsService`'s `register`, `rosterOn` and `driverOn`, not built ([ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md)).
It holds whichever of `api`, `spi`, `port/out` and `service` the module has something for: `access`,
`audit` and `liveops` have no `spi`, and `messaging` and `reporting` have neither `api` nor `spi`.
Every body that would do work throws `UnsupportedOperationException("To Be Implemented.")`, but for
Audit's `AuditLogService`, which appends through `AuditRecords`, Planning's `OpenPlan` and
`RequestSolve`, each with its `Change`, `RunSolveJob` and the daily bodies of
`SolveRequestAssembler` and their `Change`s, `ApplySolveResult` and `RecordSolveFailure`, each with
its `Change`, Access's `AccountsService` and `SeedAccounts`,
with its `Change`, and `CompanyService`, and Customers & Orders' `PlaceCustomerLocation`, with its
`Change`, `ServiceAreaCheckService`, `PreviewOrderImport`, `ConfirmOrderImport`, `DiscardOrderImport`, `ExpireImportPreviews`, `RegisterCustomer` and `PlaceOrder`, each with its `Change`, `ImportQueries`' `preview` and `show`, `CustomerQueries`' search, `flagged` and `geocodingBacklog`, `OrderQueries`' `ofDate` and `search`, and `OrdersForDateService`'s `uncancelledOn`, and Fleet's `FleetQueries`, and `AddDepot`, `ChangeDepot`, `ChangeDepotHours`, `AddVehicle`, `ChangeVehicle`, `RegisterDriver`, `ChangeDriverDetails`, `FillDayRoster`, `ChangeShift`, `AssignVehicle` and `UnassignVehicle` with their `Change`s, `RosterQueries`, and `FleetFactsService`'s `register`, `rosterOn` and `driverOn`, which are the wired use cases, and the `Refusals` helper in Audit's `api`, which runs a use case's own checks and `Change` and records the
domain or application refusal that leaves them ([ADR-150](../ADRs/ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md)). A use case
is wired in its module's package-private `<Module>Configuration`, at the module's root, by joining
its `@Import` list in the pull request that builds its body ([ADR-140][ADR-140]), but for the classes
a built use case needs whole, which join it before their bodies are built: Fleet's
`FleetFactsService`, Customers & Orders' `OrdersForDateService` and `ServiceAreaCheckService`, and
Live Operations' `ExecutionFactsService` ([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md), decision 9),
and, under [ADR-214](../ADRs/ADR-214-a-class-a-built-use-case-needs-is-wired-before-its-bodies-are-built-and-two-unbuilt-reads-answer-no-entry.md),
Customers & Orders' `StopOrdersService`, Planning's `OrderPlacementService` and
`PublishedRoutesService`, and Live Operations' `StopProgressService`, whose `placementsOn` and
`statesOn` answer no entry until they are built,
and the query services wired once the first body an adapter calls is built, whose other bodies
still throw: Customers & Orders' `CustomerQueries`, whose `search`, `flagged` and `geocodingBacklog` are built, and
`OrderQueries`, whose `ofDate` and `search` are built (ADR-203);
`MessagingConfiguration`'s and `ReportingConfiguration`'s lists are still empty, and `ApplicationRules` rule 15 keeps the root to that class and its `package-info`. The layer's one Spring
annotation is `@Transactional`: on every service's class, and on the read-only reads of a
`<UseCase>Change`. A use case with outside calls, one transaction per item, or a transaction that
can refuse, holds its transactional `Change`, and it carries no transaction itself; nor does a
service that calls such a use case
([ADR-129](../ADRs/ADR-129-transactions-start-only-in-the-service-layer.md),
[ADR-149](../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md)). The ports every module uses sit in `shared/application`, and the caller is an `Actor`
and a `CallContext`
([ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)).

Each module's `adapter/` holds its persistence adapter, which is built, and packages declared
ahead, empty ([ADR-130][ADR-130]). Every declared package holds a `package-info.java`, and nothing
else until its first class (a stand-in, which arrives with its issue): its Javadoc says what goes
in the package and which ports it implements, and it carries `@NullMarked`. 39 of them are still
empty, 38 in the eight modules and 1 beside the kernel — every package under a module's or the
kernel's `adapter/` whose only file is `package-info.java`, which leaves out the kernel's
generated-code packages `in/web/api`, `in/web/model` and `out/optimizer`'s `api`, `model` and
`auth`. The adapter classes beyond the persistence
adapters are the kernel's: `in/web`'s problem factory, `in/schedule`'s `EventPublicationRetries`,
`out/clock`'s `SystemClock`, `out/uuid`'s `UuidV7Generator` and `out/optimizer`'s `OptimizerJson`, Planning's: `in/web`'s `PlanController`, `SolveJobController` and `RouteController`, with `PlanMapper`, `SolveProgressMapper` and `ContractTimes`, which write Planning's views as the contract's types, and `PlanningErrorHandler`, which answers its application exceptions, `out/random`'s `RandomSeeds` and
`out/sse`'s `LiveUpdatesStandIn`, the stand-in for the event stream, `in/job`'s `SolveLaneWorkers`,
the solve lanes' worker, `in/listen`'s `ApplySolveResultListener` and `RecordSolveFailureListener`,
which hear a solve job's end, with their `ListenerRetry`, `out/config`'s `BoundSolveConfiguration`, `out/optimizer`'s
`OptimizerRouteOptimizer`, the optimizer client's adapter, with `OptimizerConnection`, its bound
address and grace (#198), `out/osrm`'s `OsrmTravelTimes` and `OsrmRouteShapes`, with their shared `OsrmClient`, its connection settings and the `polyline6` decoder, and `out/persistence/matrix`'s `JpaStoredMatrices`, which keeps each plan's matrix (ADR-231) ([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)), Access's: `in/job`'s
`SeedAccountsAtStartup`, which stores the seeded accounts at startup under exactly `dev` or `test`,
and Orders': `in/web`'s `CustomerController` and `OrderController`, `in/job`'s
`GeocodeCustomersSchedule`, which runs the geocoding job every 10 seconds, `in/schedule`'s
`ExpireImportPreviewsSchedule`, which runs the import previews' sweep every hour, `out/osrm`'s
`OsrmRoadSnap`, which asks OSRM's `nearest` how far a found point lies from a road, with
`RoadSnapConnection`, its bound address, `in/web/importfile`'s `OrderFileReader` with its `ColumnAliases` table and `ImportRowParser`, the CSV import's
file reader and row parser, which `in/web`'s `OrderImportController` uses, `out/persistence`'s `JpaOrdersViews`, the read adapter whose customer search, flagged customers, geocoding backlog, a date's orders, the search of every order, an import's preview and a confirmed import's rejected rows are built (#196, #219, #396, #211, #533, #213, ADR-178), `out/persistence/geocoding`'s `JpaGeocodeCache`, the geocode cache's adapter, and `JpaGeocodeRequests`, the geocoding
outbox's (ADR-204), `out/geocoding`'s `GeocodingAdapter`, which cuts an address's door details with `AddressDetails` and asks the cache then Esri, with `GeocoderProperties`, its mode and startup guards, and `out/geocoding/esri`'s `EsriClient`, `EsriCandidates` and `EsriProperties` (#165, ADR-173),
and `out/roaddata`'s `BoundaryFileServiceAreas`, which reads the service area's
boundary from a GeoJSON file at startup, and Fleet's: `in/web`'s `FleetDepotController`,
`FleetVehicleController`, `FleetDriverController`, `FleetRosterController` and `FleetRegisterController`, and `out/persistence`'s `JpaFleetViews`, the
read adapter whose `register`, `drivers` and `roster` read the depots, vehicles, drivers and a
date's roster without loading an aggregate (ADR-178, #210).
The names follow two rules:

- An inbound adapter is `adapter/in/<kind>`, of six kinds: `web` (a screen calls the client API),
  `listen` (an event arrives, its module's own or another's), `schedule` (the clock says so), `job`
  (a worker takes queued work, or a step runs once at startup), `callback` (an outside service
  calls in) and `cli` (a person runs a server step).
  There is no `in/sse`: the stream's endpoint is app-wide, in `web.stream`, and the registry of open
  streams is the kernel's `shared/adapter/out/sse` ([ADR-140][ADR-140]).
- An outbound adapter is `adapter/out/<name>`: named for the outside system or channel it talks to
  (`osrm`, `geocoding`, `sms`, `disk`), `persistence` for the module's own database, or for the
  technology it wraps when it calls nothing outside the process (`crypto`, `config`, `random`,
  `resources`, `roaddata`). Several systems behind one port are one adapter, named for its job,
  with a subpackage per system: `geocoding/esri` and `geocoding/nominatim` ([ADR-173][ADR-173]).

ADR-130 decision 4 and [ADR-131][ADR-131] decision 4 list each module's packages and the ports they
implement, [ADR-133][ADR-133] adds Access's `in/job`, ADR-140 adds the kernel's `in/web`, the code
generated from `client-api`, and `out/sse`, and [ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md) the kernel's `in/schedule`,
the event registry's job. Every module also has an `in/cli` for its
part of the server steps that span the modules (ADR-131 decision 5). Adapters meet only through
ports: no adapter uses another adapter of its module or an adapter of another module, no shared
adapter uses anything outside the kernel, and only Planning's and Reporting's optimizer adapters use
the generated optimizer client (`ApplicationRules`, rules 9 to 12). The kernel's `in/web` and `out/sse`
sit below `web`, so every module's controllers and `sse` adapter reach them without depending on it.

Each of the eight modules has an
`adapter/out/persistence/` package ([ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md), [ADR-127](../ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md)). A module's package holds:

- the `Jpa…` classes, which implement the module's repository and record ports, and
  `Jpa<Module>Views`, the module's query-port adapter, which reads through a package-private Spring
  Data interface of its own into package-private records (`JpaOrdersViews` through
  `CustomerSummaries` into `StoredCustomerSummary` and `FlaggedCustomerRow`, and straight into the
  port's `GeocodingBacklog`, which holds counts alone, through
  `OrderCustomerFlagRows` into `OrderCustomerFlagRow` and `OrderFactFlagRow`, and through
  `ImportBatchRows` into `ImportBatchHead` and the domain's public stored row forms, `JpaFleetViews` through
  `FleetRegisterRows`, and through `DriverRows` into `StoredDriverRow` and `StoredWeeklyShiftRow`);
- a package-private Spring Data interface for each root, named for its collection (`Customers`,
  `ImportBatches`, `AllStopMessages`), which declares only `save` and the lookups its port needs;
- the module's converters (`…Converter`, auto-applied) and its embeddable instantiators
  (`…Instantiator`, registered in `package-info.java`), which store the module's single-column and
  multi-column values, beside the entities; Customers & Orders, whose persistence package passed 20
  files, keeps its eleven converters and their tests in a `converter/` subpackage, and its geocode
  cache and geocoding outbox, with their tests, in a `geocoding/` subpackage
  ([ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md));
- a `Stored…` entity for each record it keeps: `StoredAuditRecord`, `StoredPosition`, `StoredReply`,
  `StoredOptOut` and `StoredBaselineOutcome`;
- for Planning only, a `plan/` subpackage that holds `Plan`'s adapter (`JpaPlanRepository`,
  `Plans`) and the `@Immutable` entity a plan's revisions are appended as, `StoredPlanRevision`,
  with its embeddables `StoredRevisionRoute` and `StoredRevisionStop`, and a `matrix/` subpackage
  that holds the stored matrices' adapter, `JpaStoredMatrices`, with its entity `StoredMatrix` and its
  repository `StoredMatrixRows`. `JpaPlanningViews`, the module's read
  side, is in the parent package, because it reads plans and solve jobs, and so are Planning's converters, which serve it
  too ([ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)).

The migration for each of these modules is in `src/main/resources/db/migration/`, and
[data-model.md](data-model.md) describes its tables. An adapter reads and writes only its own
module's schema and entities (`PersistenceRules`).

The decided design is the domain document, the tech stack and the ADRs:
see the [domain layer
design](domain_layer/domain_layer_design.md#1-subdomains-and-bounded-contexts). How a context is
laid out inside is in [tech stack §4](tech_stack.md#4-repository-layout) and [domain layer design
§13](domain_layer/domain_layer_design.md#13-inside-each-module-hexagon) (the hexagon). New contexts
are written to tech stack §4.
[ADR-040](../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md)
(Accepted) makes each context a Spring Modulith module, and
[ADR-041](../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md)
(Accepted, amended by [ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md), [ADR-127](../ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md) and [ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md)) gives each module its own schema, accessed through JPA with the
mapping on the domain classes. ADR-040's module packages and adapter layout are in the tree
(ADR-130 declared them), and so is Spring Modulith, which it also adopts ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)). ADR-041 and ADR-126 are, for every
module: their schemas, tables, mapped aggregates and persistence adapters exist, and so do the two
database roles and the `migrate` step.
[ADR-001](../ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md)'s layout (one package
per context, split into `api`, `domain`, `application` and `adapter`) is amended by ADR-040, which
is accepted.

### `src/backend/optimizer`

```text
src/backend/optimizer/
  pyproject.toml, uv.lock           pyproject.toml also holds datamodel-codegen's options (ADR-195)
  Dockerfile, Dockerfile.dockerignore   the image, built from the repository's root so its gen
                                   stage sees the contract
  CLAUDE.md                        the rules for this folder
  src/dispatchflow_optimizer/
    __init__.py                    the package marker; every package below has one
    py.typed                       marks the package as typed
    domain/                        Problem (validate, cost, explain_drop), ProblemFactory, Solution,
                                   TravelTimeModel, PenaltyScale, RuleId; problem_parts (the parts a
                                   problem holds) and problem_view (the protocol the validator, the
                                   objective and the drop reasons read a problem through)
    application/                   declared ahead (ADR-119): the Solver port, the registry, the
                                   requests and outcomes, and five use cases; Solve and the
                                   registry are built
    adapters/inbound/http/         app.py, create_app(): the FastAPI app, with the two health
                                   probes and POST /v1/solve; mapping.py and responses.py, the contract's
                                   request and answer; problems.py, every error as a Problem;
                                   body_limit.py, the cap on a body's size (ADR-199);
                                   settings.py, the service's settings; trace.py, each request's
                                   trace ID and its one line (ADR-164); generated/, whose
                                   models.py `just optimizer-gen` writes from the contract and git
                                   ignores (ADR-195)
    adapters/inbound/logs.py       the JSON logs in the core's fields and the trace ID's binding,
                                   importing no FastAPI or Pydantic code, so the worker can use
                                   them too (ADR-165)
    adapters/inbound/worker/       the solver worker per lane (ADR-051): target.py, what the worker
                                   process runs; lanes.py, the HTTP process's side of it;
                                   messages.py, what crosses the pipe between them
    adapters/outbound/solvers/     one package per solver
      ortools/                     solver.py: the OR-Tools solver, routing within capacity and time
                                   and dropping what doesn't fit
      alns/                        declared, empty: the DispatchFlow solver
      nearest_neighbour/           declared, empty: the baseline's solver, which the registry does
                                   not hold
    adapters/outbound/clock/       stopwatch.py: the Stopwatch adapter
  tests/                           mirrors the package path
    domain/                        the catalogue, properties, Solomon acceptance (data/solomon/)
    adapters/inbound/http/         the probes, the solve, the contract's examples, the lane's
                                   answers, the errors, the logs and the trace, through the test
                                   client; clients.py gives one with a loaded worker
    adapters/inbound/worker/       test_target.py and test_lanes.py, on targets.py's fake workers;
                                   targets.py also has OR-Tools with no time limit
    adapters/outbound/solvers/ortools/
                                   test_solver.py: capacity, rounding, arcs, routes, budgets
    adapters/outbound/clock/       test_stopwatch.py
    application/                   test_solve.py and test_ports.py, on fakes.py's solver,
                                   clock and stopwatch
    test_dependency_boundary.py
```

The roles follow [ADR-004](../ADRs/ADR-004-pluggable-solver-port.md): every solver sits behind
one `Solver` port and is chosen by name. The port's call is `solve(problem, start, budget, seed)`
([ADR-044](../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md),
Accepted).
[ADR-040](../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md)
puts the solvers under `adapters/outbound/solvers/`, and [ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md) declares them there.
`nearest_neighbour` is the baseline's solver, which the registry does not hold
([ADR-121](../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md),
P16). The OR-Tools solver implements the port, routing within capacity and time and dropping what doesn't fit; the other two are
declared, empty.

```mermaid
flowchart TD
    http["adapters/inbound/http"] --> application["application"]
    http --> worker["adapters/inbound/worker"]
    worker --> application
    worker --> solvers
    solvers["adapters/outbound/solvers"] --> application
    application --> domain["domain"]
```

Everything may use `domain`. `domain` uses nothing else in the package.
The solver registry is a type in `application`; the solver worker in `adapters/inbound/worker` fills
it with the solvers as it loads
([ADR-199](../ADRs/ADR-199-a-lanes-backstop-covers-every-budget-a-busy-lane-answers-503-and-readiness-waits-for-the-worker.md)).
`application` therefore never imports the solver adapters, and the two cannot form a cycle. The research harness builds its own registry.
No outbound adapter imports an inbound one, and no solver imports another: two import-linter
contracts check it ([ADR-131][ADR-131]). The workers sit apart from `http` because `spawn` mode
re-imports the worker's module in each process, so FastAPI never loads in a solver process.

### `src/research`

```text
src/research/
  pyproject.toml, uv.lock
  CLAUDE.md       the rules for this folder
  src/dispatchflow_research/
    __init__.py   the package marker
    benchmark/    the benchmark harness (declared, empty)
    simulation/   the disruption simulation (declared, empty)
    generator/    the order generator: addresses.py reads the houses, day.py draws a day, csv_file.py
                  writes its orders, and __main__.py is the command; the depot, the vehicles and the
                  drivers are Python values only. demo_day.py is the Alpha demo's day and its
                  command, fake_esri.py writes the fake Esri's stubs for its addresses, and
                  demo_solve.py writes the day's OSRM matrix and solves the day
    seed/         just seed: day.json is the day, load_day.py the command that loads it into an empty
                  core, and core_client.py sends its calls to the client API
    order_dates.py  the dates the core takes an order on, which the demo day's command and the seed check
    solvers/      the harness's own solvers: pyvrp/, the PyVRP adapter (declared, empty)
  demo/           the demo day, committed: orders.csv, orders-fix.csv (its bad row, fixed), fleet.json
                  (the values the fleet's and the typed-in customer's forms take), locations.json
                  (where each address stands, for the stubs) and matrix.json (the day's OSRM matrix)
  results/        benchmark results (placeholder)
  studies/        the YAML study files, validated by Pydantic (placeholder)
  tests/generator/  the generator's tests, on tiny extracts that extracts.py writes
  tests/seed/     the seed's tests, against fake_core.py, an in-memory core
  tests/test_order_dates.py, tests/test_environment.py
```

`test_environment.py` checks that the research environment holds both `dispatchflow_optimizer` and
`pyvrp`, and that `pyvrp` solves a small problem without the matplotlib it declares
([ADR-209](../ADRs/ADR-209-research-drops-the-matplotlib-that-pyvrp-declares-until-the-study-draws-figures.md)).
Benchmark instances live in the git-ignored `data/` at the repository root, not here
([ADR-123](../ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md),
[ADR-130][ADR-130]).

### `src/frontend/web`

A Vite project in the pnpm workspace ([ADR-143](../ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md)):

```text
src/frontend/web/
  index.html             <html lang="en" dir="ltr">, until DocumentLanguage sets the chosen language
  vite.config.ts         Vite and Vitest; ADR-069's policy, as ADR-232 amends it, on `vite
                         preview`; the /api/ proxy;
                         __APP_VERSION__, from package.json
  Dockerfile.dev         the dev server's image for compose.dev.yaml, built from src/frontend
  src/
    main.tsx             reads the language setting, then builds i18next, the query cache and the router
    App.tsx              the last error boundary over AppProviders, then the router
    AppProviders.tsx     the providers the app and the component tests share: i18next, TanStack
                         Query, Mantine's direction and theme, SavedNotices, DatesLanguage
    SavedNotices.tsx     where the notices useNotifySaved raises show, away from a save button
    DatesLanguage.tsx    the date pickers' language and Israel's week; the one file that imports Day.js
    AppErrorBoundary.tsx the last error boundary, around the whole app
    router.ts            createAppRouter, over routeTree.ts
    routeTree.ts         gathers every area's routes under the shell's layout route
    i18n.ts              createI18n, over @dispatchflow/i18n
    i18next.d.ts         types t() keys against the strings
    appVersion.d.ts      types __APP_VERSION__, the release every call names
    react.d.ts           adds a form's writingsuggestions attribute to React's types
    DocumentLanguage.tsx keeps <html lang> and the direction in step with the language
    styles/theme.css     the design's colours, under our names and Mantine's, and what Mantine
                         would inject as <style>: the font and the hiddenFrom rules
    assets/              the logo, cut from docs/brand/
    routes/              the shell: the root route, shellRoute and its layout, the menu (areas.ts),
                         the bar's delivery date and language switch, /, the not-found
                         route and page, the error page
    features/<context>/  each area's pages and its routes.ts;
                         planning/ the /plans and /plans/$date routes and the planning screen:
                         its frame (PlanningScreen.tsx) and what acts on the plan (PlanOnDate.tsx),
                         its solve in solve/, its heading, figures and verdict in summary/, the
                         route cards and the stop table in routeList/, the dropped orders and
                         excluded vehicles in dropped/, the map and what is on it in map/ (the
                         routes' lines, their stops and a stop's popup in map/routeLines/), the one
                         selection they share (selectionStore.ts), and the calls behind them
                         (planQueries.ts, usePlanDetails.ts, useOrdersOnDate.ts), fleet/
                         a date's roster in roster/, with its calls (rosterQueries.ts), what
                         joins it to the drivers and vehicles it names (rosterRows.ts), the
                         versions its own changes made (rosterVersions.ts) and, in roster/row/, a
                         driver's row, which is a form (RosterRow.tsx, RowForm.tsx), and what a
                         save of one sends (rosterChanges.ts), and
                         the depots page in depots/, the vehicles page in vehicles/ and the
                         drivers page in drivers/, each with the form that adds and changes
                         one and its calls (depotQueries.ts, vehicleQueries.ts,
                         driverQueries.ts), over what they share: which form is open and
                         where focus goes when it closes (useOpenForm.ts), the save that reads
                         what it changed again (useRegisterSave.ts), the form in its card, with
                         its reload (RegisterForm.tsx, FormCard.tsx, and useFormReload.ts, which a
                         roster's row shares), its cancel button and, for
                         the vehicles and the drivers alone, what stands in its place when a
                         choice has nothing to offer (NothingToChoose.tsx), and a vehicle's name in
                         a list (VehicleName.tsx), orders/
                         over what its lists share: the end of a list read a page at a
                         time (PagedListEnd.tsx), the next offset and one row per ID
                         (offsetPages.ts), and a search's text and its wait (searchText.ts),
                         the flagged-addresses list, the line of geocoding lookups waiting and
                         their queries in flagged/, with the filter
                         the location page shares (flagFilter.ts, FlagFilterControl.tsx), and
                         the location page in location/, with its marker, its controls for
                         choosing on the map (ChooseOnMapControls.tsx) and its save,
                         the customer form and its page in customers/, with its save
                         (registerCustomer.ts), its check for likely duplicates
                         (likelyDuplicates.ts) and their warning
                         (LikelyDuplicatesWarning.tsx), the customer picker with its search
                         (searchCustomers.ts), and the list of every customer
                         (CustomersPage.tsx) with its pages (listCustomers.ts), the order
                         form and its page in orders/,
                         with its save (placeOrder.ts), and the list of every order
                         (AllOrdersPage.tsx) with its pages and filters (listOrders.ts), and the import screen in import/,
                         with its upload step and the chosen file, which the screen
                         keeps (useFileUpload.ts), its preview table, the row errors'
                         words (rowErrorText.ts), the confirm and discard buttons
                         (ConfirmStep.tsx), the preview's countdown (useMinutesLeft.ts),
                         the confirmation whose end nobody saw yet, kept while the screen
                         is left (unseenConfirmation.ts, AwaitedConfirmation.tsx),
                         and the upload, its cached preview, the confirmation and the
                         discard (orderImport.ts)
    components/          the UI no area owns: the design's PageHeader, Card, StatusBadge and
                         NumberTiles, DeliveryDateText, TextLink, usePageTitle, ProblemMessage,
                         DataTable, CalendarDateInput, useNotifySaved, useLanguage; form/, the form, how one is
                         sent whatever is drawn around it (useFormSending.ts), its save button and
                         the summary's placing of a refusal, with the fields in form/fields/;
                         map/, BaseMap, the map every screen draws on, loadMapLibre, which
                         loads MapLibre once and sets up its tiles protocol and worker,
                         mapViews.ts, the views a map opens at, such as Be'er Sheva's centre,
                         and themeColour, which gives a map layer one of the theme's colours
    lib/                 the code no layer owns: the language setting, the delivery date's type
                         and arithmetic (deliveryDate.ts), the refusal reader
                         (problems.ts), the refusal texts (problemText.ts), the one fetch and
                         answer reader of every call (coreCalls.ts), the one client of the core
                         (coreClient.ts), the one query cache
                         (queryClient.ts), the versioned save (versionedSave.ts) and the
                         reads of the fleet register (useFleetRegister.ts) and of the
                         company's drivers (useDrivers.ts), and the key of the route shapes, which a
                         placed location or a saved depot or vehicle marks stale (routeShapesKey.ts)
    test/                Vitest's setup, renderApp, renderComponent, the one MSW server, the <style>
                         check; lint/, the tests of the lint rules and the linter they share (lintAs.ts);
                         planningCore.ts, a fake core over the planning operations,
                         fleetCore.ts, one over the fleet register, the drivers and the rosters,
                         importCore.ts, one over an orders file's upload, confirmation and discard,
                         rosterFleet.ts, the fleet the roster's tests share,
                         flaggedCore.ts, the location page's customers and the answers to its
                         calls, contractTable.ts, the codes a table of the contract lists,
                         the example form, and mapLibreStub.tsx and useMapStub.ts, react-map-gl's
                         MapLibre components and hook as every test sees them, with drawnMaps.ts,
                         the props of each map drawn, of what is drawn on it and of the markers
                         on a map now, and dragMarker.ts, which drops a marker as a drag ends and
                         clicks the map
```

Imports point one way, from `src/` itself to `features/`, `routes/`, `components/` and `lib/`:
a feature parents its routes on the shell's `shellRoute`, the shell imports no feature, no feature
imports another, nothing below `src/` imports the modules that assemble the app, and only tests
import `src/test/`. Only `components/map/` imports react-map-gl's `Map` or MapLibre itself, so every
map goes through `BaseMap`. `eslint.config.js` refuses each static import that breaks these, and
`src/test/lint/importDirection.test.ts` pins them
([ADR-144](../ADRs/ADR-144-the-web-apps-features-stay-apart-and-its-lower-folders-never-import-upward.md)).
`src/features/` holds one folder for each
bounded context ([TS §10](tech_stack.md#10-web-app)): `fleet`, `orders` and `planning`
hold their routes and pages, and `access`, `audit`, `liveops`, `messaging` and `reporting` are placeholders
([ADR-130][ADR-130]). `src/test/setup.ts` starts the
tests' one MSW server, `src/test/server.ts`, over the handlers in `src/test/handlers.ts`; a
request no handler answers fails its test, and so does a `<style>` element left in the document.
The configuration files (`vite.config.ts`, `tsconfig*.json`, `eslint.config.js`) sit at the project
root: the two `tsconfig` files extend `@dispatchflow/tsconfig`, and `eslint.config.js` uses
`@dispatchflow/eslint-config`. Prettier reads `src/frontend/.prettierrc.json` ([ADR-141](../ADRs/ADR-141-prettiers-settings-live-in-one-file-in-src-frontend.md)).

### `src/frontend/mobile`

An Expo project. `src/index.ts` registers `src/App.tsx`, which renders a heading. `app.json`
and `assets/` hold the Expo configuration and icons. `osv-scanner.toml` lists the vulnerabilities
the audit ignores, each with a reason and an expiry date. The minimatch and glob entries were
accepted in [ADR-023](../ADRs/ADR-023-accept-minimatch-and-glob-advisories.md) and
[ADR-163](../ADRs/ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md),
and the parse5 and plist entries in
[ADR-208](../ADRs/ADR-208-take-spring-boot-4-1-4-and-accept-the-parse5-and-plist-advisories-until-2027-01-31.md). Its
`src/features/` holds eight placeholder folders, one per bounded context, named as the web app's
are. It has no route folder:
that comes with `expo-router` at M10 ([ADR-130][ADR-130]).

The two apps share no code. `src/frontend/packages/` holds seven workspace packages, which only
the web app uses so far: `eslint-config` (`@dispatchflow/eslint-config`, the
ESLint 10 flat configs), `tsconfig` (`@dispatchflow/tsconfig`, the `base`, `app` and `node`
presets), `i18n` (`@dispatchflow/i18n`, the English and Hebrew strings as TypeScript, one
namespace per area in `src/en/` and `src/he/`, with `common` for the shared components and
`problems` for every refusal's text and next step), `formatters` (`@dispatchflow/formatters`,
dates, times and quantities as Israel reads them) and `schemas` (`@dispatchflow/schemas`, the
building blocks of every form's Zod schema, and each form's own) ([ADR-153](../ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md)), `map-style`
(`@dispatchflow/map-style`: `buildMapStyle`, the MapLibre style both apps draw their maps
with, [ADR-084](../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md), `routeColour`,
each route's one colour, and `mapBackgroundColours`, the basemap's colours what is drawn on it
must stand out from, [ADR-216](../ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md)) and `api-client`
(`@dispatchflow/api-client`, the client of the core: `createCoreClient`, whose answers keep the
contract's types ([ADR-217](../ADRs/ADR-217-the-client-types-each-answer-from-the-contract-so-a-list-stays-a-list.md)), the problem types and the
patterns they can't carry, over the types generated into its git-ignored `src/generated/`,
[ADR-161](../ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md)). Each ships its source, which the app compiles, and its `build` script is its type check;
`api-client` generates its types before lint and test, through openapi-typescript's Node API in `generate.ts`, which types a `format: binary` part as a `Blob` so an upload takes a `File` ([ADR-162](../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md) decision 8). `contracts/client-api/v1` declares thirty-five operations: `core` generates its
interfaces from them and the web app its client, and the phone app has none yet.
[ADR-043](../ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md)
(Accepted) generates code from the contracts on both sides: `core`'s, the web app's and the
optimizer's are built from the tree, never committed.

## Where the tests live

| Kind of test | Location | Run by |
|---|---|---|
| `core`, unit (`*Test`) | `src/backend/core/src/test/java` | Maven Surefire |
| `core`, integration (`*IT`) | `src/backend/core/src/test/java` | Failsafe, with a PostgreSQL container |
| `optimizer` | `src/backend/optimizer/tests`, mirroring the package path | pytest |
| `research` | `src/research/tests` | pytest |
| `web` | next to the code, in `src/` (`App.test.tsx`, `test/setup.test.ts`, and `test/workspace.test.ts`, which checks the workspace's lockfile) | Vitest, in jsdom, with MSW and user-event |
| Shared TypeScript packages | next to the code, in each package's `src/` | Vitest |
| `mobile` | next to the code, in `src/` (`App.test.tsx`) | Jest, through `jest-expo` |
| Browser | `tests/e2e`, one folder per suite: `map/` runs the web app's production build under the Content Security Policy ([ADR-232](../ADRs/ADR-232-the-map-worker-loads-from-our-own-origin.md)) | Playwright, in Chromium |
| Load | `tests/load` | No tool is configured yet |

Unit and integration tests stay inside their component, where each tool looks for them. Root
`tests/` holds only tests that span components. The end-to-end flows on the whole stack are not
written yet, and [NFR-10] calls for k6 for load tests ([tech stack §17](tech_stack.md#17-testing)).

The rule is that each side of a contract is tested against it ([NFR-162]). Both sides of the
optimization API are, through the examples the contract gives for `POST /v1/solve`: the core's
`OptimizationApiExamplesTest` reads and writes them through the generated client, and the
optimizer's `test_contract_examples.py` reads and writes them through its generated models, posts
each request, and checks that the service sends the 400 and the 422 as they are shown. The two meet
in the request example `threeOrdersWithPins`: the core's `OptimizerRouteOptimizerTest` asserts that
its adapter sends exactly that day, and the optimizer solves it. Neither side of the client API is
tested against its contract yet.

`just <component>-check` runs a component's tests with its format and lint checks, and
`just check` runs every component's, plus the contract lint and the dependency audit.
`just gen` generates the code built from the contracts, which is never committed: the core's
interfaces and models and its optimizer client, which every core build writes too, the optimizer's
models, which `just optimizer-setup`, `just optimizer-check` and `just optimizer-run` write too, and
the apps' client types, which `just web-setup` and `just web-check` write too. See the [`justfile`](../../justfile).

## Dependency rules

These follow from
[ADR-001](../ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md).

- **Domain code imports no framework, I/O or transport type.** Adapters depend on the domain,
  never the reverse. There are no cycles between modules or packages.
- **In `core`, a context reaches another only through that context's `api`, `spi` and `events`
  packages** ([domain layer design §2.3](domain_layer/domain_layer_design.md#23-rules-between-contexts)).
  ADR-001 names `api` only.
- **In `optimizer`, every solver implements the one `Solver` port** and is chosen by name. The
  registry has no default, and a name it does not hold is rejected.
- **PyVRP is never a dependency of `optimizer`.** Only `src/research` installs it.
- **The frontends talk only to `core`,** through `@dispatchflow/api-client`. Its types in
  `src/generated/` are generated and never edited or committed.

Four sets of rules are checked automatically today:
- the PyVRP rule;
- in `core`, the domain's purity rules, the shape rules, the package rules, the application
  rules, the JPA mapping rules, the transaction rules and Spring Modulith's module check
  (`ModularityTest`);
- in `optimizer`, the import-linter contracts in `pyproject.toml`: the domain imports no framework,
  solver or standard-library module that reads a clock, draws randomness or does I/O; the validator,
  the objective and the drop reasons never import `problem`; `application` imports no FastAPI,
  Starlette, Uvicorn, Pydantic, OR-Tools, Numba, `alns`, `concurrent`, `multiprocessing` or
  `subprocess`; only the OR-Tools solver adapter imports OR-Tools; the layers
  point one way; and the product never imports PyVRP. In the
  domain, ruff's `TID251` also bans `numpy.random`, `datetime64`, `timedelta64`, `numpy.load`,
  `fromfile`, `loadtxt` and `importlib.import_module`, and `PTH123`, `T20`, `S102` and `S307` ban
  `open()`, `print()`, `exec()` and `eval()`
  ([ADR-113](../ADRs/ADR-113-route-stability-is-its-own-cost-the-rules-read-a-problem-through-a-protocol-and-untimed-outputs-are-documented.md));
- in the web app and its packages, the ESLint rules that [architecture.md](architecture.md) lists
  with the tests that pin them: the folders' import direction, the one way to the server, the
  types-only use of the generated file and the exhaustive `switch`.

The purity rules are ArchUnit tests in `src/test/java/com/dispatchflow/architecture/domain/`, over
`shared` and every module's `domain` and `events` packages
([domain layer design §3.9](domain_layer/domain_layer_design.md#39-purity)). The shape rules cover
who may construct a restricted type, including that only a root's own class calls a root's
constructors and that no class extends a root, and what an error or an event may carry. The package rules are
four: no cycle between a module's domain packages, a domain root that imports none of its own
subpackages, `@NullMarked` on the kernel and on every domain and events package
([ADR-118](../ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md)), and no package
below a module's `api`, `spi` or `events` or below the kernel, except `shared.adapter.in.<x>` and `shared.adapter.out.<x>`
([ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md),
widened by [ADR-130][ADR-130]). The purity rules also forbid any pure class a dependency on `shared.adapter`. The eleven JPA mapping rules
(`PersistenceRules`, [ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md)) are
separate. The rest are conventions that review enforces.

The application rules are ArchUnit tests too, in `ApplicationRules`, numbered in
[the Javadoc of its rule methods](../../src/backend/core/src/test/java/com/dispatchflow/architecture/application/ApplicationRules.java); rules 1 to 7 are
[ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)'s
decision 10, with rule 4 extended and rule 8 added by [ADR-121](../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md),
and rule 7 widened to every application package by [ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md).
Rules 9 to 11 are [ADR-130][ADR-130]'s, and rule 12 is [ADR-131][ADR-131]'s: the adapters of a
module stay apart, no adapter uses another module's adapter, no shared adapter uses anything
outside the kernel, and only the optimizer adapters use the generated optimizer client. Rule 5's
`@NullMarked` check covers the adapter packages too, and a test holds the tree to the adapters
ADR-130, ADR-131 and ADR-140 declare.

Rule 13 is [ADR-140][ADR-140]'s. `web` is no module: rule 2 refuses every module a dependency on it, so
it sits above them, and rule 13 limits it to the modules' `application.api` and `events`, besides the
kernel and the frameworks. Rule 14, also ADR-140's, keeps the two holders of a web call's caller, `CurrentActor` (in
Access's `application.api`) and `CurrentCall` (in Audit's), to `web` and the modules' `adapter.in.web`:
a use case takes its `Actor` and `CallContext` as parameters. Rule 15,
also ADR-140's, keeps each module's root to its `package-info` and a package-private
`<Module>Configuration` that declares no `@Bean` and no scan, and imports only its own module's
`application.service` classes. Rule 17, also ADR-140's, lets only `web.security` build an `Actor`,
or a `CallContext`, beside the context's own `serverStep` ([ADR-148][ADR-148]),
and rule 18 lets only `web`'s call wrapper bind the holders, through any method of a holder but
`get()`. A test checks that each holder rules 14 and 18 name exists. Rules 19 and 20 are
[ADR-147][ADR-147]'s: no class directly in the root package uses a class below it, so the modules'
stand-in adapters may use its `StandInProfiles` and `@StandInOnly` without a cycle, and
`web.security` uses no class
directly in `web`. Rule 21, also ADR-147's, lets no handler take an `Actor` or a `CallContext`,
alone, as a type argument or in an array, which Spring would build from the request's parameters.
Rule 22, [ADR-140][ADR-140]'s decision 2, is the twin of rule 12 for the code generated from
`client-api`: only `web` and the modules' `adapter.in.web` use its types, a class that implements a
generated `<Tag>Api` lies in the `adapter.in.web` of the module its tag starts with, and every
generated interface has exactly one implementation there, so an operation with no controller fails
the build. Rule 23, [ADR-168][ADR-168]'s, applies rule 1's `spi` check to every class of a module,
its adapters and root included: Spring Modulith's `"orders :: spi"` opens the whole package, so
without it a Planning adapter could hold `StopProgress`, which only Liveops implements.

Rule 16 is [ADR-142][ADR-142]'s: no request handler, a method of a `@Controller` or one annotated
`@RequestMapping` or a variant, declares a streaming parameter (`InputStream`, `Reader`,
`OutputStream`, `Writer`, or a servlet request or response), because the call wrapper re-invokes a
handler with the arguments it already read.

Spring Modulith's `verify()` runs in `ModularityTest`, as [tech stack §2.2](tech_stack.md#22-enforcement)
and [ADR-040](../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md) have
it ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)): no cycle between the modules, the kernel and `web`, and no module using
another's internals, from an adapter as much as from its application layer. Each module's
`application.api`, `application.spi` and `events` are named interfaces, and each module's root
lists the ones it may use; the same test derives those lists and names from `ApplicationRules`'
graph and fails when they drift.

[ADR-130]: ../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-131]: ../ADRs/ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md
[ADR-133]: ../ADRs/ADR-133-a-startup-step-is-a-job-and-access-declares-one.md
[ADR-140]: ../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-142]: ../ADRs/ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md
[ADR-147]: ../ADRs/ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md
[ADR-148]: ../ADRs/ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md
[ADR-168]: ../ADRs/ADR-168-every-layer-of-a-module-keeps-to-the-spi-its-arrows-name-and-the-registry-job-is-tested-as-scheduled.md
[ADR-173]: ../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[NFR-10]: ../requirements/requirements.md#nfr-10
[NFR-162]: ../requirements/requirements.md#nfr-162
