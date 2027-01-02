# DispatchFlow — Architecture

How DispatchFlow is built, as it is today. What it must do is in
[requirements.md](../requirements/requirements.md); why each decision was taken is in the
[ADRs](../ADRs/README.md). Where each file lives is in [code-structure.md](code-structure.md).

> [!NOTE]
> DispatchFlow is built in part: a dispatcher can enter the fleet, the customers and the orders and
> plan a day in the web app, and nothing after that, from publishing on, is built. This note says
> what exists. The phone app renders only a heading. The domain layers of `core` and
> `optimizer` are built and tested. The persistence of `access`, `audit`, `fleet`, `liveops`,
> `messaging`, `orders`, `planning` and `reporting` is built: a migration, mapped aggregates and a
> persistence adapter each. The web plumbing is built: the `Clock` and `IdGenerator` adapters,
> `web`'s trace-ID filter, error handlers, call wrapper and error endpoint, the JSON logs with their
> scrubber, and `SchedulingConfiguration`. The optimizer's JSON logs and its trace ID are built,
> its OR-Tools solver routes a daily problem within capacity and time and drops what doesn't fit, and
> its `Solve` use case judges what a solver returns, run by `POST /v1/solve`.
> The web app's shell is built: its routes, top bar, theme and languages, with its shared
> form, refusal, table and design pieces and its client of the core, generated from the contract. Twelve screens
> call the API: the planning screen, which opens a date's plan, requests its solve, follows it and
> shows what it gave: the plan's figures, its routes with their stops, drawn along the roads on the map, and what it leaves out; the list of every customer, which searches it too; the list of every order, which searches
> and narrows it; the list of flagged addresses, which shows its answer in the table,
> how many address lookups still wait in a line above it, and a failed read in the refusal message; the location page, where a dispatcher drags a flagged
> customer's location into place, or chooses the place on the map, and saves it at the version it was moved on; the customer
> form, which registers a customer and shows each refusal on its field; the depots page and
> the vehicles page, which list the fleet register's depots and vehicles and add or change one at the
> register's version; the drivers page, which lists the drivers and adds one, or changes one at
> the driver's own version; the roster page, which shows a date's roster, sets each
> driver's shift and vehicle at the version their row was edited at, and fills it from the
> drivers' defaults; the order form, which finds a customer and places an order for it; and the
> import screen, which uploads an orders file, shows its preview and confirms or discards it. The
> application layers are declared, not built, but for Audit's `AuditLogService`, wired to record a
> changing call's refused 401, a lost race and a request that breaks the contract, and every
> changing use case's outcome as each is built, Audit's static `Refusals` helper, Planning's
> `OpenPlan` and `RequestSolve`, each with its `Change`, the planning screen's reads, `PlanQueries`'
> `listForDate` and `getWorkspace`, `SolveQueries` and `RouteQueries`' `getShape`, `RunSolveJob` with its
> `Change`, which the daily lane's worker runs, the daily request of `SolveRequestAssembler` and its `Change`,
> `ApplySolveResult` and `RecordSolveFailure`, each with its `Change`, which a job's end calls,
> and Access's `AccountsService`, which
> answers whether accounts may drive and lists the active Driver accounts, `SeedAccounts`, with
> its `Change`, which stores the seeded accounts at startup under exactly `dev` or exactly `test`,
> and `CompanyService`, which answers the company's profile from the one row the migration creates,
> and Customers & Orders' `PlaceCustomerLocation`, `RegisterCustomer`, `PlaceOrder` and
> `GeocodeCustomers`, the geocoding job, each with its `Change`, `CustomerQueries`, of which the search, the list, the likely duplicates, the flagged customers and the geocoding backlog are built,
> `OrderQueries`, of which a date's orders and the search of every order are built, `OrdersForDateService`, of which a date's
> uncancelled orders are built,
> `ServiceAreaCheckService`, `PreviewOrderImport`, which checks an uploaded order file's rows
> and keeps it as an hour-long preview, `ConfirmOrderImport` and `DiscardOrderImport`, each with
> its `Change`, `ExpireImportPreviews`, the hourly sweep of previews past their hour, with its
> `Change`, and `ImportQueries`, of which a preview and a confirmed import's rejected rows are
> built, and Fleet's `AddDepot`, `ChangeDepot`,
> `ChangeDepotHours`, `AddVehicle`, `ChangeVehicle`, `RegisterDriver`, `ChangeDriverDetails`, `FillDayRoster`, `ChangeShift`, `AssignVehicle` and `UnassignVehicle`, each with its `Change`, `FleetQueries`, `RosterQueries` and `FleetFactsService`'s `getFleetRegister`, `getRosterOn` and `findRosteredDriver`, and the optimizer's `Solve` and solver registry: every other body that would do work throws,
> and `core` serves thirty-five operations of the client API, `listPlansOnDate`, `openPlan`, `getPlan`,
> `requestSolve`, `getSolveProgress`, `listFlaggedCustomers`, `getGeocodingBacklog`, `placeCustomerLocation`, `listOrdersOnDate`, `searchOrders`,
> `getFleetRegister`, `listDrivers`, `registerCustomer`, `searchCustomers`, `listCustomers`, `findLikelyDuplicateCustomers`, `placeOrder`, `addDepot`, `changeDepot`,
> `changeDepotHours`, `addVehicle`, `changeVehicle`, `registerDriver`, `changeDriverDetails`, `listUnlinkedDriverAccounts`, `previewOrderImport`, `getOrderImport`, `confirmOrderImport`, `discardOrderImport`, `getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle`, `unassignVehicle` and `getRouteShape`,
> and calls the optimization API's `solve`,
> which the optimizer serves. The design the team is heading for is in [Target design](#target-design); this file
> describes none of it as built beyond that.

## Architecture overview

DispatchFlow is five components in one repository: a Java core backend, a Python optimization service,
two TypeScript frontends and a Python research harness. Two OpenAPI contracts define how they
meet. The core is the system of record, with PostgreSQL as its database, and the
only client of the optimizer ([ADR-002](../ADRs/ADR-002-core-backend-and-separate-optimization-service.md)).
Today the core and the optimizer each start and answer a health probe, and the core's persistence
adapters store every module's aggregates in PostgreSQL. The optimizer's OR-Tools solver routes a
daily problem within capacity and time and drops what doesn't fit, called by its `Solve` use case,
which `POST /v1/solve` runs. The core's optimizer client calls that operation, its geocoding
job calls OSRM's `nearest`, to measure how far a found point lies from a road, a solve calls
OSRM's `table` for its travel times, and `getRouteShape` calls its `route` for a route's line. The web app calls the
core's client API, and so does `research`'s `just seed`, which loads a day to plan into a development
core ([ADR-221](../ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md)).
`research`'s `demo_solve` calls OSRM's `table` too, for the demo day's matrix. No other component
calls another.

```mermaid
flowchart LR
    web["web"] -->|"client API"| core["core"]
    mobile["mobile"] -.->|"client API"| core
    core -->|"optimization API: solve"| optimizer["optimizer"]
    core -->|"JDBC"| pg[("PostgreSQL")]
    core -->|"HTTP: nearest, table, route"| osrm["osrm"]
    research["research"] -->|"path dependency"| optimizer
    research -->|"client API: just seed"| core
    research -->|"HTTP: table"| osrm
```

A dotted arrow is a contract that is defined but that no code calls yet. A solid arrow exists
today.

## Components

| Component | Is | Does today |
|---|---|---|
| `core` (`src/backend/core`) | Spring Boot 4.1.4, Java 25 | Run as `migrate`, applies the Flyway migrations as `dispatchflow_owner` and exits; run as `schema-draft`, writes the DDL Hibernate would generate and exits. Otherwise starts, connects to PostgreSQL as `app`, which owns no table, answers `GET /actuator/health`, serves the client API's thirty-five operations under `/api/v1`, reads the service area's boundary from the GeoJSON file `DISPATCHFLOW_SERVICEAREA_BOUNDARY` names at startup and refuses to start without a valid area in degrees (`BoundaryFileServiceAreas`), starts only when the active profiles are exactly `dev` or exactly `test` until the adapter its stand-in holds the place of is built: #193's event stream (under any other profile it refuses to start, [ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md), decision 10), runs each queued daily solve job on its lane's worker, a virtual thread, once it has started, unless `dispatchflow.solve-worker.enabled` is off (`SolveLaneWorkers`, [ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)), answers every error that reaches Spring MVC's exception handlers or Tomcat's error dispatch as the client API's `Problem` with a `code` and the request's trace ID, re-runs a call that lost a race, stores an account for each entry of `seeded-accounts.properties` whose ID isn't stored yet once it has started, under exactly `dev` or exactly `test` (`SeedAccountsAtStartup`, [ADR-133](../ADRs/ADR-133-a-startup-step-is-a-job-and-access-declares-one.md)), refuses to start on a database session that could pass its grants or on a server whose messages could be translated, `lc_messages` other than `C` or `POSIX` (`DatabaseSessionGuard`), refuses to start with a geocoder mode it can't run: `real` under the `test` profile, without `DISPATCHFLOW_ESRI_API_KEY` or without an https base URL, and `fake`, the default, under anything but exactly one of `dev`, `test`, `e2e` or `schema-draft`, or without the fake's address (`GeocoderProperties`, [ADR-173](../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md) decision 4), and logs the mode it chose, stores every module's aggregates through its persistence adapters, and keeps each event it publishes in Spring Modulith's registry until its listener completes, resubmitting a failed one at most 5 times ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)) |
| `optimizer` (`src/backend/optimizer`) | FastAPI, Python 3.14, NumPy, OR-Tools 9.15 | Answers `GET /health/liveness` with `{"status":"UP"}`, `GET /health/readiness` once its solver worker has loaded, and `POST /v1/solve` with a daily solve's outcome, run in that worker's own process; answers every error as the contract's `Problem` with a `code` and the request's trace ID. Holds the domain for daily solves and re-optimizations (the validator, the objective and the drop reasons), an application layer declared but for `Solve` and the solver registry, and the OR-Tools solver, which routes a daily problem within capacity and time and drops what doesn't fit. Logs each request in one JSON line carrying its trace ID |
| `web` (`src/frontend/web`) | React 19, Vite 8, TanStack Router and Query, Mantine 9, i18next, MapLibre GL JS 6.23 through react-map-gl 8.1, pmtiles 4.5 and Zustand 5.1 | Renders its shell: a top bar with the logo, the areas *Plan*, *Orders*, *Customers* and *Fleet*, the delivery date on a page whose address holds one, and a switch between English and Hebrew, right to left; a row of the open area's pages when it has several; and pages for planning (`/plans/$date`, where `/` leads to tomorrow's), every order (`/orders/all`, which *Orders* opens), a new order (`/orders/new`), an orders file's import (`/orders/import`), every customer (`/customers/all`, which *Customers* opens), the flagged addresses (`/customers/flagged`), a new customer (`/customers/new`), placing a customer's location (`/customers/$customerId/location`), the depots (`/fleet/depots`), the vehicles (`/fleet/vehicles`), the drivers (`/fleet/drivers`) and a date's roster (`/fleet/roster/$date`, where `/fleet/roster` leads to tomorrow's), with not-found and error pages ([ADR-143](../ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md)). It takes its look from the pictures in `docs/design/`, through one theme and shared pieces ([ADR-216](../ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md)). The planning screen shows its date's plan: it opens one, requests its solve, which takes the planning settings' default time limit, and follows the solve to its end, with the reason when it fails. Once the plan holds a result, a panel at the start side has what the validator says of it, its figures, a card for each route with its driver's name, each dropped order with its reason and fact, and each vehicle the solve left out with its cause (FR-18, FR-144, FR-148, FR-197, FR-232). The map fills the main area, with the plan's depots, its dropped orders and a legend on it (FR-149), and the chosen route's stops stand in a table under it. On the map, each route's line runs along the roads in its colour with its label, read through `getRouteShape` once per route and plan version, and again after a location is placed or a depot or vehicle is saved; its stops are white circles edged in its colour, each with its dark number, placed from `listOrdersOnDate`, and a click on one opens its popup with its planned arrival (FR-24, FR-148, FR-150). A stop whose order has no location is left off the map, and a route whose shape can't be read loses only its line: its stops still show and the other lines draw, and the panel names the route, with the reason and a *Try again*. A development build lists the drawn routes under `window.dispatchflowDrawnRoutes`, for the demo's browser script. The map is of Be'er Sheva, drawn by `BaseMap` from the Protomaps tiles, fonts and sprite under `/map/` on its own origin, labelled in the screen's language, with zoom buttons and the OpenStreetMap and "Powered by Esri" credits ([ADR-084](../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md), [ADR-189](../ADRs/ADR-189-maplibre-draws-hebrew-itself-and-the-web-map-loads-no-right-to-left-plugin.md)). The customer form sends a name, phone, address, notes for drivers and an optional default window with its service time through `registerCustomer`, shows each refusal on the field it names or in a summary, and starts empty again once a customer is saved. Before it registers, *Save* asks `findLikelyDuplicateCustomers`: on a match it saves nothing, lists each likely duplicate by name, phone and address with which of the two it shares, and reads *Save anyway*, which registers as typed; a change to the phone or the address takes the warning away (FR-212). The order form finds its customer through `searchCustomers` as the dispatcher types, showing each one's name, phone and address, a retired one as retired and never to choose, and saying when the list was cut; it offers delivery dates from today to a year ahead, with tomorrow chosen to begin with, and sends the window, weight, volume, service time, priority, by default 3, and the optional delivery details through `placeOrder`, a window or service time left empty taking the customer's. A refusal shows on the field it belongs to, and one that belongs to none, such as a full date, in the summary; once an order is saved, the customer and date stay for the next one. The import screen uploads a CSV file through `previewOrderImport` as `multipart/form-data`, refusing one over 5 MB before sending it, and words a refused file's reason, naming a column by its label; it then shows how many rows should import and how many are rejected, each rejected row by its spreadsheet number with its reasons and what to fix, the rows in a table that marks the cell an error names and opens on the rejected rows alone, and until when the preview is kept, with the minutes left. The preview stays in the query cache with its `ETag`, which *Confirm import* sends through `confirmOrderImport` as `If-Match`: the screen then shows the answer's orders, new customers and left-out rows, never the preview's, and on `NOTHING_TO_IMPORT` keeps the preview with each row's reasons. *Discard* asks first, then sends `discardOrderImport`. Only one of the upload, the confirmation and the discard is on its way at a time. After `STALE_VERSION` the screen reads the import again through `getOrderImport`, and says whether it was confirmed, so its file is not uploaded twice, or is gone. After a confirmation that got no answer it reads the import too, but takes *gone* for no proof, since the core says so past the hour even while that confirmation is being stored. *Try again* then sends the confirmation again, which waits for the first: a success, a moved version or a rule's refusal says what became of it. Until that is known, no file can be uploaded. A confirmation whose end nobody saw stays in the mutation cache after the screen is left ([ADR-230](../ADRs/ADR-230-an-imports-confirmation-is-kept-until-its-end-was-seen.md)), until the screen has shown how it ended: as it opens again, it waits for the answer, or shows it. It holds IDs, a version, an instant, row numbers, and reasons as FR-417 allows them (codes, numbers, dates, times and customers' IDs), never a name, an address or the file's name. A preview that expires, by the hour counted from its arrival, or is discarded, returns the upload step with why, and with the file chosen last or why it was refused, unless the import is in. As the hour ends after a confirmation that got no answer, only *Try again* asks the core. The page of all customers lists `listCustomers`' answer 50 at a time, by name with retired ones marked, adds the next page with *Show more*, and shows `searchCustomers`' matches in place of the list while a text is typed. The page of all orders lists `searchOrders`' answer 50 at a time, the latest delivery date first, each order with its date, window, customer, address, reference, priority, weight and volume, a cancelled one, a customer with no location yet and each flag of its address said in words, and a *Place location* link beside a flag. A text, a first and a last delivery date, *Today* and *Tomorrow* in Israel, and the orders whose address needs checking narrow it, together; each change reads the list again from its start while the last one stays in sight, and none of them goes in the page's address. The flagged-addresses page lists `listFlaggedCustomers`' answer, opening without the customers flagged only for an import, with a filter by flag and a *Place location* link on each customer, and words a failed read with a way to try again. Above the list, a line says how many address lookups wait, from `getGeocodingBacklog`. Once lookups wait at the day's limit, a yellow notice takes the line's place and says that they wait until tomorrow (NFR-135). A screen reader hears the backlog's state from an unseen live region, in words with no count. The page reads the count every 5 seconds while a lookup may end and every minute otherwise, and the list again when the number changed or none waits ([ADR-229](../ADRs/ADR-229-the-flagged-addresses-page-polls-the-geocoding-backlog.md)). A count that can't be read leaves the list in place. The location page lists the same customers as cards beside a map, with the chosen one's location as a marker to drag. Once *Choose on the map* is on, a click on the map moves it too, and so does *Use the map's centre*, for whoever moves the map with the arrow keys. *Save location* sends the point through `placeCustomerLocation` with the list's `etag` as `If-Match`, and a stale version reads the list again and keeps the point for a second save. The depots page lists the register's depots, and its form adds one or changes one's name, location and opening hours, each save at the register's `ETag` as the form opened; a change of both the location or name and the hours is two writes, the second at the version the first answered. The vehicles page lists the register's vehicles with how many of the 15 allowed are active, and its form adds one or changes one's name, plate, capacities and depots in one write at that same version; at 15 it offers no more, and with no depot in use it says to add one first. The drivers page lists `listDrivers`' answer with each default vehicle's name, and its form registers a driver for an account picked from `listUnlinkedDriverAccounts`, or changes one's name, phone, default shift and default vehicle at the driver's own `etag`; it offers only vehicles in use, and says so when no account is free or no vehicle is in use. The roster page shows `getDayRoster`'s drivers with their vehicle, its capacities and depots, their shift, and whether they may be planned, sums up the drivers on shift and the vehicles a solve could use, and lists the active drivers who aren't on the date yet, each with *Add a shift*, which sends `changeShift`. Until the date passes, each driver's row is a form over their shift and vehicle ([ADR-233](../ADRs/ADR-233-a-tables-row-may-be-a-form-and-its-refusal-shows-under-it.md)): one *Save* sends what changed as `changeShift`, `unassignVehicle` and `assignVehicle`, in that order, each at the version the last one answered ([ADR-227](../ADRs/ADR-227-a-form-saves-at-the-version-its-values-were-read-with.md)); *Fill from defaults* sends `fillDayRoster` and lists each driver it skipped with the reason, and a past date is read-only (BR-142). Its shared pieces are form fields over React Hook Form and the shared Zod schemas, one fetch and answer reader for every call, a versioned save that sends the read `ETag`, a message that words the core's refusals for a read, a write or a create, a table over TanStack Table, and save notifications, which stay until closed when they offer an action, and show at the bottom of the end side, or at the top of a narrow window ([ADR-153](../ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md), [ADR-154](../ADRs/ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md), [ADR-222](../ADRs/ADR-222-a-form-that-creates-a-record-never-offers-to-send-it-again-after-a-failure-that-may-have-stored-it.md)). Its one client of the core, `coreClient`, is built from `@dispatchflow/api-client`, typed by the contract ([ADR-161](../ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md)) |
| `mobile` (`src/frontend/mobile`) | React Native, Expo SDK 58 | Renders a heading |
| `osrm` (the development stack's service, in `infra/deploy/compose.dev.yaml`) | OSRM 26.11.0, car profile, contraction hierarchies | Answers `table`, `route` and `nearest` on Be'er Sheva's roads on 127.0.0.1:5000, or the host port `DISPATCHFLOW_OSRM_HOST_PORT` sets, with only errors in its log ([ADR-224](../ADRs/ADR-224-osrm-logs-only-errors-so-no-customers-coordinates-reach-its-log.md)), from what `just data` prepares in `data/osrm/`, with tables of up to 256 locations; Orders' `OsrmRoadSnap` calls `nearest`, Planning's `OsrmTravelTimes` calls `table` and its `OsrmRouteShapes` calls `route` |
| `research` (`src/research`) | Python, uv; never deployed | Installs `optimizer` and PyVRP in one environment. `generator/demo_solve.py` calls the optimizer's `Solve` use case with its OR-Tools solver, and no source module imports PyVRP yet: `tests/test_environment.py` checks that both can be found, and that PyVRP solves a small problem. `generator/` makes a seeded synthetic day, with Faker's `he_IL` names, from the house addresses pyosmium reads in the country's OSM extract, each with the town whose boundary holds it (FR-45). It writes the orders alone as Table A.1's CSV; the depot, the vehicles and the drivers are Python values; `python -m dispatchflow_research.generator` runs it. `generator/demo_day.py` is the Alpha demo's day (#179): `src/research/demo/` commits its orders as Table A.1's CSV with one bad row, that row fixed in a file of its own, its fleet and its typed-in customer as the values the forms take, where each address stands, and the day's OSRM matrix, which `generator/demo_solve.py` writes and solves the day on (#222), and `python -m dispatchflow_research.generator.demo_day` re-dates it for the demo's date and writes the fake Esri's stubs for its addresses into `infra/deploy/wiremock/mappings/demo-day/`. `seed/` is `just seed`: `load_day.py` loads the day in `day.json` into a development core's empty database through the client API ([ADR-221](../ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md)), with the date rules in `order_dates.py` that the demo day's command shares. `benchmark/` and `simulation/` are declared, empty packages, and `results/` holds only `.gitkeep`. Its benchmark instances will live in the git-ignored `data/` |

`core`'s eleven controllers serve the client API's thirty-five operations: Planning's `PlanController`
`listPlansOnDate`, `openPlan`, `getPlan` and `requestSolve`, its `SolveJobController`
`getSolveProgress` and its `RouteController` `getRouteShape`, and Customers & Orders'
`CustomerController` `registerCustomer`, `searchCustomers`, `listCustomers`, `findLikelyDuplicateCustomers`, `listFlaggedCustomers`, `getGeocodingBacklog` and `placeCustomerLocation`, and its `OrderController` `placeOrder`, `listOrdersOnDate` and `searchOrders`, and its `OrderImportController` `previewOrderImport`, `getOrderImport`, `confirmOrderImport` and `discardOrderImport`, and Fleet's `FleetDepotController` (`addDepot`, `changeDepot`, `changeDepotHours`), `FleetVehicleController` (`addVehicle`, `changeVehicle`), `FleetDriverController` (`listDrivers`, `registerDriver`, `changeDriverDetails`, `listUnlinkedDriverAccounts`), `FleetRosterController` (`getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle`, `unassignVehicle`) and `FleetRegisterController` (`getFleetRegister`).

`core`'s `src/main/resources/db/migration/` holds twenty-four Flyway migrations:
`V1` creates the eight module schemas, `V2` to `V9` add one module's tables each, `V10` refuses a
negative position in every stored list, `V11` grants `app` what each adapter runs, and `V12` adds
the audit trail's purge function and its cutoff, owned by `dispatchflow_owner`, of which `app` may
run the purge alone, and `V13` creates the `events` schema with Spring Modulith's event
publication table ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md), [data-model.md](data-model.md)),
and `V14` adds `orders.import_rejected_row`, a confirmed import's rejected rows
([ADR-172](../ADRs/ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md)),
`V15` records a solve job's objective and stats
([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)),
`V16` inserts the company profile's one row, so every database has it from the first boot
([ADR-190](../ADRs/ADR-190-the-migration-creates-the-one-company-profile-and-company-not-set-up-is-dropped.md)),
`V17` keeps a job's seed within 0 to 2,147,483,647, `V18` lets a job's stats come with or
without a replay count, `V19` adds `orders.geocode_cache`, the geocoder's cache
([ADR-173](../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md)),
`V20` adds `orders.customer_order.placed_at`, the time an order joined its date (BR-71), `V21`
adds `orders.geocode_request` and `orders.geocode_tries`, the geocoding outbox and its count of tries
per Israel day (FR-64, NFR-135, ADR-204), `V22` lets an audit record name a date's roster
([ADR-220](../ADRs/ADR-220-a-roster-changes-audit-record-names-the-roster.md)), `V23` adds
`orders.import_row.cell_texts`, an unreadable row's cells, and `V24` adds `planning.plan_matrix`, each
plan's stored matrix.
The 20 aggregate roots are JPA entities: their domain classes carry the mapping, and only Hibernate rebuilds an aggregate, its
`@PostLoad` check refusing a damaged row
([ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md),
[ADR-127](../ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md)).
Each module has an `adapter/out/persistence` package, and beside it declared, empty adapter packages
(see below). The persistence package holds the module's package-private Spring
Data interfaces, the converters and instantiators of its values, and the adapters that implement its
repository ports. 20 of them, one for each root, save it through `VersionedSave`, except that two of
a session's saves write without a version check by design: one that changes only its contact times
([ADR-128](../ADRs/ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md), decision 1),
and its revocation
([ADR-121](../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md),
P20). Four store a record by insert (`audit`'s audit records, `liveops`' kept positions, and
`messaging`'s opt-outs and its SMS replies, whose insert skips a reply already kept), and
`reporting` keeps a baseline's outcome as a record row of its own, so five `@Immutable` `Stored…`
entities keep records. No adapter carries `@Transactional`: each runs in the caller's transaction
([ADR-129](../ADRs/ADR-129-transactions-start-only-in-the-service-layer.md)). The twelve methods that take a lock lasting only as long as that transaction
(the reads `readActiveAdminsUnderLock`, Planning's and Orders' `readCapacityUnderLock`, Planning's
`lockOldestQueued`, Messaging's `readDailyCapUnderLock`, the seed's
`lockSeed`, the import's `lockConfirmations`, the geocoding outbox's `claimDue` and `countTriesUnderLock`, and the
writes `addAnswerIfCapHasRoom`, `addUnlessKeyTaken` and the plan's `add`) call `OpenTransaction.require`
first, as does `deleteEndedUpTo`, whose `DELETE … RETURNING` would otherwise commit on its own.
Each refuses a call outside a read-write transaction. Every connection waits at most 2 seconds for
each lock, through its `lock_timeout`
([ADR-136](../ADRs/ADR-136-the-core-waits-two-seconds-for-a-lock-and-a-lock-it-cannot-get-is-retried.md)).
`Plan`'s adapter sits in a `plan/` subpackage of Planning's, with the `@Immutable` entity its
revisions are appended as. Every root's load check refuses a gap in its stored lists first, and
Hibernate batch-fetches the collections a load reads, 200 roots at a time
([ADR-128](../ADRs/ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md)).
`UserAccountRepository.listActiveAccountsWithRole` reads an account's key and address without building the
account, so it checks the one invariant those columns can break, that an active account holds an
address, and refuses a damaged row with the load check's `StoredStateInvalid`. Each
module's `*PersistenceIT` tests its adapters against PostgreSQL. No aggregate keeps a `restore`
factory or a snapshot record. Some adapter methods still throw
`UnsupportedOperationException("To Be Implemented.")`: the reads of `JpaPlanningViews` and
`JpaOrdersViews` that no built use case calls; `SolveJobRepository`'s two erasing methods, because
nothing stores a job's input yet; `JpaStoredMatrices.eraseLocationsDatedBefore`,
`AuditRecords.purgeExpired` and the geocoder's `forgetUnusedSince`, which wait for the nightly
retention run that calls them; and the optimizer client's `reoptimize` and `listSolvers` and
`OsrmTravelTimes.from`, which wait for re-optimization and the solver choice. `src/test` also holds two
entities that have tables, `Ledger` and its child `LedgerEntry`, and three test-only migrations in
`src/test/resources/db/fixture/`: `V0_1`, which creates their tables, `V0_2`, which grants `app`
what the version helper's tests run, and `V0_3`, which names a ledger's status in a CHECK, a
partial index and an unmapped copy's default, so `EnumChecksIT` proves it reads each place
([ADR-183](../ADRs/ADR-183-the-audit-of-adr-180-to-182-tightens-the-hooks-the-title-check-the-secret-scan-and-the-schema-tests.md)).
Flyway applies them in every integration-test context and under `just core-run`, and only those
tests use their tables. The `@Entity` classes under `archfixture/` are deliberately wrong fixtures
for the mapping rules, and no schema maps them; `MappedColumnsTest` builds a metamodel of those in
`archfixture/mappedcolumns/`, with no database.
`optimizer`'s `adapters/outbound/solvers/ortools` holds the OR-Tools solver, which routes within
capacity and time and drops what doesn't fit. `adapters/outbound/clock` holds the
`Stopwatch` that times a solve, and `application` the built `Solve` use case and solver registry.
Its other solvers, `adapters/outbound/solvers/{alns,nearest_neighbour}`, are declared, empty
packages. Its `adapters/inbound/worker` holds the lane and the solver worker it runs; its `domain`
holds the domain for daily solves and re-optimizations
([ADR-098](../ADRs/ADR-098-the-validator-works-in-double-precision-with-a-tolerance.md) fixes its
numbers), and its `application` package declares the `Solver` port, the registry, the requests and
outcomes and five use cases. `Solve` and the registry are built; each other body raises
`NotImplementedError("To Be Implemented.")`. `core` holds
the shared kernel (`com.dispatchflow.shared`): typed IDs, the shared values and the domain's
building blocks ([ADR-097](../ADRs/ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md),
[ADR-106](../ADRs/ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md)). Beside it,
`shared/adapter/out/persistence` is the persistence adapter every module shares
([ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md)):
`VersionedSave`, which saves an aggregate so that its version moves by exactly 1, the converters
that store the kernel's single-value types (its `id` package has 14 of the 15 typed IDs: no table
points to a roster by its `DayRosterId`), and the instantiators of the embeddable `TimeWindow`,
`GeoPoint` and `DaySeconds`. That package is an adapter, not part of the kernel. Beside it, `shared/adapter/out/clock` holds `SystemClock`, the
`Clock` of production, which reads the system's UTC clock cut to the microsecond and today's date in
Israel, and `shared/adapter/out/uuid` holds `UuidV7Generator`, the `IdGenerator`, which makes UUID
version 7 through `uuid-creator`. `shared/adapter/out/optimizer` holds the client generated from
`optimization-api` at every build, with `OptimizerJson`, the mapper it sends and reads with, which
leaves an optional field with no value out and writes decimals plainly. Planning's `optimizer`
adapter wraps it, and Reporting's will. `shared/adapter/in/web` holds `Problems`, the one factory of every error body, its
`ProblemItem`, `HandlerOrder`, the order of every exception handler, `ClientApi`, the base path
`/api/v1` and the package of the generated interfaces, `ReadsOnly`, the mark of a `POST` that changes
nothing (ADR-223), and `ValueFreeException`, which an adapter
puts on a log line in place of an exception: its chain's types and stack frames, no messages
([ADR-170](../ADRs/ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md),
[ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)). Its `api` and `model` packages are the code
generated from `client-api` by openapi-generator-maven-plugin 7.28.0: one `<Tag>Api` interface per
tag and a `…Dto` class per schema, written into `target/generated-sources/openapi` at every build
and never committed ([ADR-160](../ADRs/ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md)).
Each of the two packages has a hand-written `package-info`, which marks it `@NullMarked` and names
it a Spring Modulith interface of the kernel ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md) decision 6).
`just gen` runs that generation and the optimizer client's, with the apps' client's, which
`just web-gen` runs on its own, and the optimizer's models', which `just optimizer-gen` does.
`@RequiresCapability` will join them.
`shared/adapter/out/sse` is declared, empty: it will hold the registry of open event streams.
`shared/adapter/in/schedule` holds `EventPublicationRetries`, which resubmits every minute each
failed event publication, at most 5 times, and every hour deletes the completed ones older than 7
days ([ADR-064](../ADRs/ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md), [ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)).
`in/web` and `out/sse` sit below `web`, so a module's controllers, handlers and `sse` adapters reach them without
depending on it ([ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md)). `AggregateRoot` is a `@MappedSuperclass` that holds the `@Version`
and publishes the events its methods raised when a repository's `save` runs. Spring Modulith's
registry stores each published event once for every listener bound to the commit, in the same
transaction, and completes it when that listener returns. The production listeners are Planning's two in
`adapter/in/listen`, `ApplySolveResultListener` and `RecordSolveFailureListener`. The `domain` packages
of `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning` and `reporting` are
built ahead of their milestones, with the `events` packages of the six modules that raise events
(not `audit` or `reporting`), and only the use cases named as built below call them, with the web adapter's `ImportRowParser`,
which turns an upload's cells into the domain's values. A use case builds the domain's values from
what it is given, as `AddVehicle` does a vehicle's details from a `ProposedVehicle`, and its `Change`
changes and stores the aggregate.

Each core module also has an `application` package, and the kernel has `shared/application`. They
are declared ahead of their milestones: every use case, query, port and module API has its signature,
and every body that would do work throws `UnsupportedOperationException("To Be Implemented.")`. They are
not built, but for Audit's `AuditLogService`, the `AuditLog` every changing use case will write
through, and its `Refusals` helper, the planning screen's reads in `PlanQueries`, `SolveQueries` and
`RouteQueries`, Planning's `OpenPlan` and `RequestSolve` with their
`Change`s, the first use cases a controller serves, `RunSolveJob` and `RunSolveJobChange`, the
daily lane's worker step, with `SolveRequestAssembler`'s daily request and its `Change`,
`ApplySolveResult` and `RecordSolveFailure` with their `Change`s, the first a listener calls, and
Access's `AccountsService`, the `Accounts`
answer Fleet's `RegisterDriverChange` and `FleetQueries` ask and Planning will ask, `SeedAccounts` with its `Change`, which a startup trigger
calls, and `CompanyService`, which answers the company profile the migration creates, and Customers
& Orders' `PlaceCustomerLocation` with its `Change`, which `CustomerController` serves,
`ServiceAreaCheckService`, `PreviewOrderImport`, which checks an uploaded order file and keeps
it as a preview, `ConfirmOrderImport` and `DiscardOrderImport` with their `Change`s and
`ImportQueries`, which `OrderImportController` serves, `ExpireImportPreviews` with its `Change`, which
`ExpireImportPreviewsSchedule` runs every hour, `GeocodeCustomers` with its `Change`, which
`GeocodeCustomersSchedule` runs, `RegisterCustomer` and `CustomerQueries`, which register a customer, find
and list customers, warn of a likely duplicate, list the flagged ones and count the geocoding lookups waiting, and `PlaceOrder` with its `Change` and `OrderQueries`, whose
`listForDate` lists a date's orders and `search` finds a page of every order, which `OrderController` serves, and `OrdersForDateService`, whose
`listUncancelledOn` answers Planning's solve a date's uncancelled orders, and Fleet's `AddDepot`, `ChangeDepot` and `ChangeDepotHours`, each with its `Change`, which `FleetDepotController` serves, `AddVehicle` and `ChangeVehicle`, each with its `Change`, which `FleetVehicleController` serves, `RegisterDriver` and `ChangeDriverDetails`, each with its `Change`, which `FleetDriverController` serves, and `FleetQueries`, whose `getFleetRegister` and `listDrivers` read through the `JpaFleetViews` adapter (ADR-178), for `FleetRegisterController` and `FleetDriverController`, and whose `listUnlinkedDriverAccounts` leaves the drivers' accounts out of Access's `listActiveDrivers`, and the roster use cases `FillDayRoster`, `ChangeShift`, `AssignVehicle` and `UnassignVehicle`, each with its `Change`, and `RosterQueries`, whose `getRoster` reads a date's roster through `JpaFleetViews`, which `FleetRosterController` serves (#210); marking a driver or a vehicle unavailable, retiring a driver and their weekly shifts are not in the Alpha. `RequestSolve` offers OR-Tools alone and asks
no `RouteOptimizer` anything until the solver choice is built. `RandomSeeds` draws each job's seed,
and `LiveUpdatesStandIn` sends nothing, because no event stream exists yet. The solve path
has no other stand-in: the tests
and `just core-run` get a primary straight-line `TravelTimes` of their own
([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)).
Fleet's `FleetFactsService` reads the fleet register and the date's roster that a dispatcher
stored, through the repositories, inside the solve's read-only transaction (#210, ADR-179): a test
that solves stores its own depot, vehicles, drivers and roster, and under `just core-run` and
`just dev` a dispatcher stores them through the fleet's operations. Its `checkAssignable` and
`changesSince`, which only Live Operations and re-optimization call, still throw. A
date's orders are the ones stored on it, which Customers & Orders' `OrdersForDateService` reads
(#211): a test that solves places its own, and under `just core-run` a dispatcher places them
through `registerCustomer`, `placeCustomerLocation` and `placeOrder`. The service area has no stand-in: under every profile, Orders'
`BoundaryFileServiceAreas` reads it once, at startup, from the GeoJSON boundary that
`DISPATCHFLOW_SERVICEAREA_BOUNDARY` names, by default the committed Be'er Sheva clip (FR-320).
Nor has the optimizer: Planning's `OptimizerRouteOptimizer` asks it to solve a day under every
profile, at the address `DISPATCHFLOW_OPTIMIZER_BASEURL` gives, which the core can't start without. Nor, in
the shipped core, have the travel times: Planning's `OsrmTravelTimes` asks OSRM for a solve's matrix in one `table` call,
rounded up to whole seconds and metres, at the address `DISPATCHFLOW_OSRM_BASEURL` gives. Any
failure fails the solve as *road network unavailable*, its one log line naming no place (NFR-19),
but for the core shutting down mid-call, whose interrupt fails it as *interrupted* (BR-74).
Nor have the route shapes: Planning's `OsrmRouteShapes` asks OSRM's `route` service for a route's
line through its waypoints, one call each time it is read and no cache, and decodes its `polyline6`
in the core (TS §9). Any failure, `NoRoute` and `NoSegment` included, is *road network
unavailable*, which `getRouteShape` answers 503. Both adapters call OSRM through `OsrmClient`,
which reads at most 4 MiB of an answer and keeps every coordinate out of their errors and their
log line.
Planning's `JpaStoredMatrices` keeps each plan's matrix in `planning.plan_matrix`, deflated and found
again by a SHA-256 of its locations, so once a solve of a plan succeeded, its next one over the same
locations asks OSRM for no matrix
([ADR-231](../ADRs/ADR-231-a-plans-matrix-is-deflated-and-found-by-a-sha-256-of-its-locations.md)).
Each module's root package holds only its `package-info` and a package-private
`<Module>Configuration`, whose `@Import` list holds only what is built: `AuditConfiguration`'s names
`AuditLogService`, `PlanningConfiguration`'s names `ApplySolveResult`, `ApplySolveResultChange`,
`OpenPlan`, `OpenPlanChange`, `PlanQueries`, `RecordSolveFailure`, `RecordSolveFailureChange`,
`RequestSolve`, `RequestSolveChange`, `RouteQueries`, `RouteQueriesChange`, `RunSolveJob`,
`RunSolveJobChange`, `SolveQueries`, `SolveRequestAssembler` and `SolveRequestAssemblerChange`, `AccessConfiguration`'s names `AccountsService`, `SeedAccounts`,
`SeedAccountsChange` and `CompanyService`, and `OrdersConfiguration`'s names `PlaceCustomerLocation`,
`PlaceCustomerLocationChange`, `ServiceAreaCheckService`, `PreviewOrderImport`, `ConfirmOrderImport`,
`ConfirmOrderImportChange`, `DiscardOrderImport`, `DiscardOrderImportChange`, `ExpireImportPreviews`,
`ExpireImportPreviewsChange`, `ImportQueries`,
`RegisterCustomer`, `RegisterCustomerChange`, `PlaceOrder`, `PlaceOrderChange`, `GeocodeCustomers`,
`GeocodeCustomersChange`, `CustomerQueries` and `OrderQueries`, and `FleetConfiguration`'s names `FleetQueries` and the depot use cases `AddDepot`, `AddDepotChange`, `ChangeDepot`, `ChangeDepotChange`, `ChangeDepotHours` and `ChangeDepotHoursChange`, the vehicle use cases `AddVehicle`, `AddVehicleChange`, `ChangeVehicle` and `ChangeVehicleChange`, and the driver use cases `RegisterDriver`, `RegisterDriverChange`, `ChangeDriverDetails` and `ChangeDriverDetailsChange`, and the roster's `RosterQueries`, `FillDayRoster`, `FillDayRosterChange`, `ChangeShift`, `ChangeShiftChange`, `AssignVehicle`, `AssignVehicleChange`, `UnassignVehicle` and `UnassignVehicleChange`. A use case and its `Change` join it in the
pull request that builds its body, so no bean wires a throwing one ([ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md),
decision 10), but for the classes a built use case needs whole: `FleetConfiguration` names
`FleetFactsService`, `OrdersConfiguration` `StopOrdersService`, `PlanningConfiguration`
`OrderPlacementService` and `PublishedRoutesService`, and `LiveOpsConfiguration` `ExecutionFactsService`
and `StopProgressService`, whose bodies still throw, `FleetFactsService`'s but for its three built
reads, and the others' but for the two date reads the order list takes,
`OrderPlacementService.listPlacementsOn` and `StopProgressService.listStatesOn`, which answer no entry until
their reads are built and keep their "To Be Implemented." tag; `PublishedRoutesService` is wired only
for `StopProgressService`'s constructor. All but `FleetFactsService` and `ExecutionFactsService` rest on
[ADR-214](../ADRs/ADR-214-a-class-a-built-use-case-needs-is-wired-before-its-bodies-are-built-and-two-unbuilt-reads-answer-no-entry.md).
Also excepted is a query class wired once its first read is built while its others throw,
such as `OrderQueries`' `get` (ADR-203), and `OrdersForDateService`'s
`changesSince`, which only re-optimization calls; Planning's
assembler and `RunSolveJobChange` keep their re-optimization's and evaluation's bodies unbuilt, and
`PlanQueries` and `RouteQueries` the reads outside the planning screen, such as `getPreflight` and `getPrintableRoute`
([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md), decision 9). `AuditLogService` calls the port `AuditRecords.append`, Planning's `Change`s
call the plan, solve-job and planning-settings repositories and `StoredMatrices`, `AccountsService` and
`SeedAccountsChange` call the user-account repository, `CompanyService` the company-profile
repository, `PlaceCustomerLocationChange` the customer repository, `PreviewOrderImport` the
import-batch, customer and order repositories, `ConfirmOrderImportChange` those three and the
geocoding outbox, `DiscardOrderImportChange` and `ExpireImportPreviewsChange` the import-batch repository, `RegisterCustomerChange` the customer
repository and the geocoding outbox, `GeocodeCustomersChange` the customer repository and the
geocoding outbox, and `PlaceOrderChange` the customer and order repositories; and `PlanQueries`, `SolveQueries` and `RouteQueriesChange` read through Planning's
`PlanningViews`, and `CustomerQueries`' search, list, likely duplicates, flagged customers and geocoding backlog, `OrderQueries`' `listForDate` and `search`, `ImportQueries`' preview and confirmed import and `OrdersForDateService`'s `listUncancelledOn` through Customers & Orders' `OrdersViews`, the
core's first read adapters
([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md)), and Fleet's `AddDepotChange`, `ChangeDepotChange`, `ChangeDepotHoursChange`, `AddVehicleChange` and `ChangeVehicleChange` call the fleet register, and `RegisterDriverChange` and `ChangeDriverDetailsChange` the driver repository, both of which `FleetQueries` reads through `JpaFleetViews`; the roster's four `Change`s call the day-roster and driver repositories and, to check a vehicle or read the drivers' defaults, the fleet register, `RosterQueries` reads through `JpaFleetViews`, and `FleetFactsService` calls all three of Fleet's repositories. No other use case calls a persistence adapter. A success's record joins its
change's transaction; a refusal's is written once the refused change has rolled back, so a use case
whose transaction can refuse is two classes, and each one-class skeleton that can refuse splits as
its body is built ([ADR-149](../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md)). Who writes it:
- the use case that called its `Change`, through Audit's `Refusals.runAndRecordAnyRefusal`, which runs the
  use case's own checks and its own `Change` and records the refusal that leaves them, a
  `RuleViolation` or any `ApplicationRefusal` of the kernel's, `NotFound` among them, before it
  rethrows it; and directly, for a conflict the use case answers itself
  ([ADR-150](../ADRs/ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md));
- the two `Change`s `TransactionRules` rule 10 lists, inside their own transaction, which commits:
  they let no refusal leave, and each alone knows the account or session its record names;
- the adapter that refused a call no use case saw: the access interceptor's 401, the call wrapper's
  lost race, the import controller's unreadable upload, and the contract's handler for a changing call it refuses after the access interceptor
  kept its caller and before the handler starts, which the call wrapper marks as it starts it. A
  refusal raised before a handler is chosen names no operation and leaves no record.

A refusal that is only another exception's cause, such as Audit's refusal of a malformed part,
answers 500 at ERROR, never the refusal's own status.

`com.dispatchflow.SchedulingConfiguration` turns on the asynchronous listeners
always, on Spring Boot's executor capped at 4 threads, with `MdcTaskDecorator` copying the caller's
MDC to each, and the scheduled jobs unless `dispatchflow.scheduling.enabled` is off, as the
integration tests set it. The solve lanes' worker is no scheduled job, which would hold one of
the scheduler's two threads (ADR-213) for a whole solve: `SolveLaneWorkers`, Planning's `in/job`
`ApplicationRunner`, starts a virtual thread per lane, and `dispatchflow.solve-worker.enabled`,
which the integration tests also set off, gates it ([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)). Each
service carries a class-level `@Transactional`, read-only where it changes nothing. A service that
reads a `*Views` port asks for REPEATABLE READ in its read-only transactions, so a view's queries
read one copy. Every other transaction keeps the login's READ COMMITTED; a read-only one may ask
for REPEATABLE READ where its reads must agree ([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md),
[ADR-179](../ADRs/ADR-179-a-read-only-transaction-may-ask-for-repeatable-read-where-its-reads-must-agree.md)). A use case with
outside calls, one transaction per item, or a transaction that can refuse, carries none and holds a
transactional `<UseCase>Change` ([ADR-129](../ADRs/ADR-129-transactions-start-only-in-the-service-layer.md)). Why they are declared now is in [ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md). The caller
is an `Actor` and a `CallContext`, the shared ports are in `shared/application`, and screens read
through query ports ([ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)).

A package of more than 20 files splits wherever a group of 4 can move: a module's domain into one
package per aggregate, then into concept packages, and an application package the same way
([ADR-118](../ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md),
[ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)).
Package-private factories bind Planning's `plan`, so it stays one package past 30 files
([ADR-177](../ADRs/ADR-177-the-plan-package-stays-whole-past-30-files-because-the-language-binds-its-aggregates.md)).
Which modules are split, and into what, is in [bounded-contexts.md](bounded-contexts.md).

Every module's `adapter/` also holds packages declared ahead, empty, as [ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md)
declared the application layer: 39 still empty (38 in the modules, 1 beside the kernel), each with a `package-info.java` that says what goes in it and
carries `@NullMarked`, and no class; Planning's `in/web` now holds its controllers, their mappers and its error handler, and its
`out/random` and `out/sse` one class each,
Planning's `in/job` holds the solve lanes' worker, `in/listen` the two listeners of a solve job's end
with their `ListenerRetry`, and `out/config` the configured solve values,
Planning's `out/osrm` holds OSRM's travel times and route shapes, and `out/optimizer` the optimizer client's adapter, Orders' `in/web` holds
`CustomerController`, `OrderController`, `OrderImportController` and its error handler, its `in/job` the geocoding outbox's `GeocodeCustomersSchedule`, its `in/schedule` the import previews' hourly `ExpireImportPreviewsSchedule`, its `out/osrm` `OsrmRoadSnap` and its `out/roaddata` the service area's boundary reader, Fleet's `in/web` holds `FleetDepotController`, `FleetVehicleController`, `FleetDriverController`, `FleetRosterController` and `FleetRegisterController` and its `out/persistence` the register's and drivers' read adapter `JpaFleetViews`, and Access's
`in/job` holds the seed's startup trigger. An inbound adapter is `adapter/in/<kind>`, of six kinds:
`web`, `listen`, `schedule`, `job`, `callback` and `cli`. An outbound one is `adapter/out/<name>`,
named for the outside system or channel it talks to, `persistence` for the module's own database,
or the technology it wraps when it calls nothing outside the process. Each module's packages and the
ports they implement are in [ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md) (decision 4). The phone app's
`src/features/<context>` folders, the web app's `access`, `audit`, `liveops`, `messaging` and `reporting`
ones and the
infra, docs and data folders the tech stack draws are declared the same way, as `.gitkeep`
placeholders.

The application-wide `web` package, `com.dispatchflow.web`, is no module. It holds:

- `TraceIdFilter` and `Traceparent`: every request's trace ID, from a valid `traceparent` or made
  fresh, put in the MDC; the filter also hands an exception that escaped every handler to Tomcat's
  error dispatch while the ID is still in the MDC, and refuses with 400 a path Spring can't parse;
- the call wrapper: `CallWrapper`, the `WebMvcRegistrations` whose handler adapter wraps every
  handler's invocation, `CallRetry`, which re-runs a call that lost a race and writes its one refused
  audit record, `CommitWatch`, the transaction listener that stops a retry once a try committed, and
  `Race`, which classifies the exception thrown;
- the handlers: `ContractErrorHandler`, with `ContractBreaks`, of requests that break the contract,
  of Spring MVC's own errors and of Tomcat's refusals of a request's parameters, which also writes
  the refused audit record of a changing call it refuses before its handler starts (a path under
  `/api/` that no operation has answers 404 `NO_SUCH_OPERATION`, or 401 first when the call is
  unsigned),
  `KernelErrorHandler`, of the kernel's errors, and `UnexpectedErrorHandler`, of the rest, with
  `WebCodes`, the codes they answer of their own;
- `ErrorEndpoint`, the last resort: the `@RestController` behind Spring Boot's error path, which
  answers as a `Problem` an error that no handler answered or that a servlet filter raised;
- `ClientApiPaths`, which serves every class that implements a generated interface under the
  literal prefix `/api/v1` and leaves every other path as its handler maps it. It configures no
  Spring API versioning: Spring's version parser read `/api/1`, `/api/V1` and `/api/v1.0` as
  `v1`, past the access check. A `v2` would get its own contract folder, generated package and
  `/api/v2` prefix. `NoStoreFilter` sets `Cache-Control: no-store, no-transform` on every answer
  under `/api/`, a refusal included
  ([ADR-160](../ADRs/ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md),
  [ADR-157](../ADRs/ADR-157-an-if-match-is-exactly-one-strong-tag-the-core-sent-and-the-proxy-leaves-the-apis-tags-alone.md));
- `ServedJson`, which makes the served JSON converter refuse unknown properties, duplicate keys and a
  value in another form than the contract's, leave an absent value out of what it writes, and write
  each instant in UTC with no fraction of a second or three digits of one (ADR-155);
  `ServedParameters`, which reads the values of a path, a query and a header in the contract's form
  too; `ContractForms`, which holds those forms for both
  ([ADR-212](../ADRs/ADR-212-a-requests-value-is-read-only-in-the-form-the-contract-gives-it.md));
  and `BodySizeLimit`, which caps at 1 MiB a request body that a converter reads. No handler takes
  a streaming parameter (`ApplicationRules` rule 16), and Spring's form-content filter is off; a
  form POST's parameters, which Spring reads before any converter, and a multipart body have caps
  of their own (see below);
- `LogScrubber`, registered in `META-INF/spring.factories`, which masks the value of every JSON log
  member whose name is on its list or ends in a personal stem, the lines of a job and of startup
  included ([ADR-164](../ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md)).

Below it, `web.security` knows who the caller is
([ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md), decisions 3, 4 and
7; [ADR-147](../ADRs/ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md),
[ADR-148](../ADRs/ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md)):

- `StandInSession`, a servlet filter after `TraceIdFilter`, signs in every request that presents no
  credential, neither an `Authorization` header nor the `__Host-refresh` cookie, names a loopback
  host in its own `Host` header, and comes from no other origin's page (its `Sec-Fetch-Site` is
  absent, `same-origin` or `none`, never `same-site`, `cross-site` or another value), as an entry of
  `seeded-accounts.properties`: the one shared list of seeded accounts, which the `dev` and `test`
  profiles import, each entry a fixed account ID, its roles, an address and a language. It is the
  entry `dispatchflow.stand-in.account` names, which the `test` profile, `just core-run` and the
  Compose `core` service, by default, set to the Dispatcher; the main classpath's `dev` file names none, so the image can't serve it by
  mistake. It has a fixed session. It
  exists only when the active profiles are exactly `dev` or exactly `test` (`@StandInOnly`, whose
  condition, `StandInProfiles`, sits in the root package so every module's stand-in adapters can use
  it too). Sign-in replaces it with a token filter (#199), and keeps `StandInGuard` while any
  other stand-in exists.
- `StandInGuard` refuses to boot with the stand-in's configuration under any other set of profiles,
  `dev` beside `e2e` included, or, where a stand-in may run, when `DISPATCHFLOW_DEPLOYED` or a
  provider's credential key is set. Its messages name the keys, never their values.
- The same list is what Access's startup seed stores (see [Data flow](#data-flow)).
- `AccessInterceptor`, in front of every handler under `/api/`, builds the call's `Caller` from the
  principal and the chosen handler: the `CallContext`, with the account and session, the client the
  `X-App` and `X-App-Version` headers declare, the handler's operation and the trace ID, and the
  `Actor` when the caller is signed in. A call with no principal answers 401
  `ACCESS_TOKEN_REFUSED`, with exactly `WWW-Authenticate: Bearer`, through `NotSignedInHandler`,
  whatever handler it reaches, one that isn't an annotated method included, such as a router
  function or the 404 of a path no operation has. It keeps the client only when `X-App-Version` is
  three numbers, and puts a signed-in caller's `accountId` and `sessionId` in the MDC, which the
  trace filter puts back on the request's error and async dispatches; a changing call to an
  operation first writes its refused audit record, as a race's is (see below). Every method but `GET`,
  `HEAD`, `OPTIONS` and `TRACE` counts as changing, unless the handler is marked `@ReadsOnly`, as the
  customer search, the likely-duplicate check and the order search are (ADR-223, ADR-236, ADR-237). No operation is open yet, and #171 adds the role check's 403 here.
- `PreconditionHeadersInterceptor`, after `AccessInterceptor` on the client API, refuses a call to
  an operation whose generated signature takes both `If-Match` and `If-None-Match` when it carries
  neither (400 `MISSING_PARAMETER` on `If-Match`) or both (400 `INVALID_VALUE` on `If-None-Match`),
  through `ContractErrorHandler`, so an operation such as `addDepot` or `addVehicle` reaches its handler
  with exactly one (ADR-157).

`web.stream` and `web.e2e` are declared ahead, empty: the event stream's endpoint and the
end-to-end tests' control endpoints. Nothing depends on `web`, and it uses only the modules'
`application.api` and `events`.

## Communication

Components meet only at the two contracts under `contracts/`
([ADR-006](../ADRs/ADR-006-versioned-openapi-contracts.md)), and the core meets OSRM at its own
HTTP services: `nearest`, whose answer `OsrmRoadSnap` reads (ADR-085), `table`, whose answer
`OsrmTravelTimes` reads (ADR-052), and `route`, whose answer `OsrmRouteShapes` reads (TS §9). Each
asks by `POST`, with its points in the body, so no address holds a customer's coordinates
([ADR-225](../ADRs/ADR-225-the-core-asks-osrm-by-post-so-no-address-holds-a-customers-coordinates.md)):

- `contracts/client-api/v1/openapi.yaml` has `/api/v1` as its `servers` entry. Its `paths` holds
  Planning's six operations, `listPlansOnDate` (`GET /plans`), `openPlan` (`POST /plans`), `getPlan`
  (`GET /plans/{planId}`) and `requestSolve` (`POST /plans/{planId}/solves`), tagged
  `planning-plans`, `getSolveProgress` (`GET /solve-jobs/{jobId}`), tagged `planning-solve-jobs`, and
  `getRouteShape` (`GET /routes/{routeId}/shape`), tagged `planning-routes`, and Customers & Orders'
  `registerCustomer` (`POST /customers`), `searchCustomers` (`POST /customers/search`), `listCustomers`
  (`GET /customers`), `findLikelyDuplicateCustomers` (`POST /customers/likely-duplicates`),
  `listFlaggedCustomers` (`GET /customers/flagged`), `getGeocodingBacklog` (`GET /customers/geocoding-backlog`) and `placeCustomerLocation` (`PUT /customers/{customerId}/location`), tagged `orders-customers`,
  and `placeOrder` (`POST /orders`), `listOrdersOnDate` (`GET /orders`) and `searchOrders` (`POST
  /orders/search`), tagged `orders-orders`, and Fleet's `getFleetRegister` (`GET /fleet/register`), tagged `fleet-register`, and its `addDepot`,
  `changeDepot` and `changeDepotHours` under `/fleet/depots`, tagged `fleet-depots`, its `addVehicle` and `changeVehicle` under
  `/fleet/vehicles`, tagged `fleet-vehicles`, and its `listDrivers`, `registerDriver` and
  `changeDriverDetails` under `/fleet/drivers` and `listUnlinkedDriverAccounts` (`GET
  /fleet/unlinked-driver-accounts`), tagged `fleet-drivers`, its `getDayRoster` (`GET
  /fleet/rosters/{date}`), `fillDayRoster` (`POST /fleet/rosters/{date}/fill`), `changeShift` (`PUT
  /fleet/rosters/{date}/drivers/{accountId}/shift`), and `assignVehicle` and `unassignVehicle` (`PUT`
  and `DELETE /fleet/rosters/{date}/drivers/{accountId}/vehicle`), tagged `fleet-rosters`, and Customers &
  Orders' `previewOrderImport` (`POST /order-imports`), `getOrderImport` (`GET
  /order-imports/{importId}`), `confirmOrderImport` and `discardOrderImport` (`POST
  /order-imports/{importId}/confirm` and `/discard`), tagged `orders-imports`, and `core`
  serves all thirty-five. A contract
  change goes in the pull request with the consumers that call what it changes
  ([ADR-159](../ADRs/ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md)).
  A moment, and every time a solve works out, travels as an RFC 3339 instant, which `web.ServedJson`
  writes in UTC with no fraction of a second or three digits of one; a time a person types would travel as its date and a local `HH:mm` ([ADR-155](../ADRs/ADR-155-the-client-api-keeps-instants-and-local-times-apart-and-sends-a-list-that-may-grow-as-a-string.md)),
  and `requestSolve` takes exactly one strong tag as `If-Match`
  ([ADR-157](../ADRs/ADR-157-an-if-match-is-exactly-one-strong-tag-the-core-sent-and-the-proxy-leaves-the-apis-tags-alone.md)).
  It defines the `Problem` schema (RFC 9457), with
  its `code`, `params`, `traceId` and `errors` and the codes any operation can answer, 401
  `ACCESS_TOKEN_REFUSED` among them, its `ProblemItem` and `ProblemParameter`, and the
  `UnexpectedProblem` response.
- `contracts/optimization-api/v1/openapi.yaml` is served by `optimizer`. It defines three operations:
  `getLiveness`, which is `GET /health/liveness`, `getReadiness`, which is `GET /health/readiness`,
  and `solve`, which is `POST /v1/solve`. `solve`
  takes one date's problem, with its matrix as base64 `int32`, and answers *solved*, *rejected* or
  *failed*. `optimizer` serves it, and `core` calls it through its generated client.

`@dispatchflow/api-client` holds the apps' one HTTP client: openapi-fetch over the types
openapi-typescript generates from `client-api`
([ADR-161](../ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md)).
It wraps the app's fetch, which openapi-fetch calls last with the final request, so whatever a
call's own middleware or `Request` did, the wrapper refuses a request outside the origin's
`/api/v1/`, with a `;` in its path, redirected or sent `no-cors`, sets the client's own `X-App` and
`X-App-Version`, and sends an `Accept` that always holds `application/problem+json`
([ADR-162](../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md)).
The web app builds its `coreClient` from it, sending through `fetchFromCore`, and its planning screen
calls nine operations: `listPlansOnDate`, `openPlan`, `getPlan`, `requestSolve`,
`getSolveProgress`, `listOrdersOnDate`, `getFleetRegister`, `listDrivers` and `getRouteShape`. Its flagged-addresses
page calls `listFlaggedCustomers` and `getGeocodingBacklog`, its customers page `listCustomers` and
`searchCustomers`, its page of all orders `searchOrders`, its location page `listFlaggedCustomers` and
`placeCustomerLocation`, its customer form `findLikelyDuplicateCustomers` and `registerCustomer`, its depots page
`getFleetRegister`, `addDepot`, `changeDepot` and `changeDepotHours`, its vehicles page
`getFleetRegister`, `addVehicle` and `changeVehicle`, its drivers page `listDrivers`,
`listUnlinkedDriverAccounts`, `getFleetRegister`, `registerDriver` and `changeDriverDetails`, its roster
page `getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle`, `unassignVehicle`,
`listDrivers` and `getFleetRegister`, its order
form `searchCustomers` and `placeOrder`, and its import screen `previewOrderImport`,
`getOrderImport`, `confirmOrderImport` and `discardOrderImport`.
The phone app makes no request. The `core`
health probe at `/actuator/health` is in neither contract. `research`'s `just seed` calls twelve
operations of the client API to load a day into a development core
([ADR-221](../ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md)).
The one link between components at build time is `research`'s: it installs `optimizer` as an editable
path dependency
([code-structure.md](code-structure.md#how-the-components-depend-on-each-other)). In the
development stack, the web app's dev server proxies `/api/` to the core on the app's own
origin, forwarding the browser's `Host` and `Sec-Fetch-Site` as they were sent and answering no
other origin's CORS request, and `just infra-check` sends its probes
through it ([ADR-148](../ADRs/ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md),
[ADR-151](../ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md)).
It also proxies `/map/` to the `tiles` service with the prefix removed, as `vite preview` does,
since it inherits the dev server's proxy: the map's files then come from the app's own origin.
The planning screen's map loads them: the tiles by range requests, then the fonts and the sprite.

## Data flow

These requests cross a component today. The web app's planning screen, its list of every
customer, its list of every order, its list of flagged addresses, its location page, its customer form, its depots page, its vehicles page, its drivers page, its roster page, its order form and its import screen call the core and, under `just dev`, ask the `tiles` service for its
tiles, fonts and sprite, both through the web app's dev server, as `just infra-check`'s probes do. The
core's geocoding job asks OSRM's `nearest` how far a found point lies from a road, and `getRouteShape` asks its `route` for a route's line. The core calls the
optimizer to solve a date that has a stored fleet, roster and orders, in the tests and under `just
core-run`, and under `just dev` with the travel times OSRM's `table` gives. And `just seed`
stores such a date in a development core, straight to its port. Three probes, the thirty-five operations `core` serves, the planning screen, the list of every
customer, the list of every order, the list of flagged addresses, the location page, the customer form, the depots page, the vehicles page, the drivers page, the roster page, the order form, the import screen and the persistence adapters are tested, each inside its own component:

- The `core` health probe: a request to `/actuator/health` reaches Spring Boot, and
  `src/backend/core/src/test/java/com/dispatchflow/DispatchFlowApplicationIT.java` asserts that
  the answer is `UP` while a PostgreSQL container runs.
- The `optimizer` liveness probe: `src/backend/optimizer/tests/adapters/inbound/http/test_app.py` asserts
  through `TestClient(create_app())` that `GET /health/liveness` answers 200 with
  `{"status":"UP"}`.
- The `optimizer` readiness probe: `test_lanes.py`, beside it, asserts that `GET /health/readiness`
  answers 503 until the solver worker has loaded, and 200 during a solve.
- The caller of a call under `/api/v1`: under `dev` or `test` alone, `StandInSession` signs the
  request in as the seeded Dispatcher; `AccessInterceptor` builds its `Caller`, or answers 401 when
  there is no principal; the call wrapper binds `CurrentCall` and `CurrentActor` from it around the
  handler, its retries included, and the binding ends with the call. `web.security`'s `*Test`
  classes drive each step through MockMvc over a test-only controller, and `StandInGuardTest`
  starts a context under each set of profiles the guard must refuse.
- A call to `openPlan` or `requestSolve`: `NoStoreFilter` sets the answer's `Cache-Control`, and the
  stand-in session and the access interceptor name the caller as above. `ClientApiPaths` puts the
  `/api/v1` prefix on `PlanController`, which implements the generated `PlanningPlansApi`. Spring MVC
  validates the request against the generated interface's constraints before the controller starts,
  and `ContractErrorHandler` answers a failure as 400. `PlanController` maps the generated `…Dto`
  types to `OpenPlan` or `RequestSolve`, whose `Change` runs one transaction: it reads the date's
  plans or the plan, adds or saves it, queues the solve job for `requestSolve`, and writes the audit
  record. After the commit the use case tells `LiveUpdates`, and the controller answers 201 or 202
  with its `Location`. A refusal answers as a `Problem`, and its audit record is written once the
  transaction has rolled back. `PlanControllerIT` sends each step through MockMvc against
  PostgreSQL, and `OpenPlanTest` and `RequestSolveTest` run the use cases against in-memory fakes of
  their ports.
- A read of the planning screen, `listPlansOnDate`, `getPlan`, `getSolveProgress` or `getRouteShape`:
  the same filter, session and interceptor run, and the read leaves no audit record. `PlanQueries`
  or `SolveQueries` runs one read-only transaction at REPEATABLE READ over the `PlanningViews` port,
  whose adapter, `JpaPlanningViews`, reads Planning's tables with one query per list and loads no
  aggregate ([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md)).
  `RouteQueries` reads a route's points the same way, joining the depots' places from `FleetFacts` and
  the stops' from `OrdersForDate`, and asks `RouteShapes` for the line once the transaction has ended;
  a road network that can't be reached answers 503 `ROAD_NETWORK_UNAVAILABLE` with `Retry-After`,
  through `PlanningErrorHandler`. An account that is neither Admin nor Dispatcher gets no plan, no job
  and no route but, as its driver, one of a plan in force (BR-02, BR-41). `getPlan` answers the plan's
  version as its `ETag`, and leaves a route's distance and driving time out unless the validator timed
  the whole route as it is now. A solve succeeds once the date has a
  stored fleet and roster and its orders are placed, and an optimizer answers (#210, #211). `PlanReadsIT` and
  `PlanningViewsPersistenceIT` run against PostgreSQL, and `RouteControllerTest` and the query
  classes' tests over in-memory fakes.
- The planning screen follows a solve by polling: from `requestSolve`'s 202, or from a plan it reads as
  solving, it reads `getSolveProgress` every 2 seconds until the job ends, and then `getPlan` until the
  plan is no longer solving with that job, because the plan takes the result a moment after the job
  ends. Between two answers it counts the search's seconds on from the server's `asOf`, up to the
  limit. It pauses while its browser tab is hidden. It polls until #193 builds the event stream
  ([ADR-202](../ADRs/ADR-202-the-web-app-polls-a-solve-until-the-event-stream-is-built.md)).
  `src/frontend/web/src/features/planning/planQueries.ts` holds the calls, and the screen's tests run
  against MSW.
- The planning screen shows a solved plan: its routes and stops, each dropped order with its reason and
  fact, and each excluded vehicle with its cause (FR-24, FR-144, FR-197). `getPlan` gives each route's
  times, distance and driving time, and the validator's word on the plan, `ruleCheck`, which the screen
  shows and never works out. It gives orders, vehicles, depots and drivers by ID alone, so the screen
  reads `listOrdersOnDate` for the orders' references, addresses, windows, weights and places,
  `getFleetRegister` for the vehicles' names and capacities and the depots, and `listDrivers` for the
  drivers' names, all again for each version of the plan. It sends none that has nothing to name, so
  only a plan with a route reads the drivers. A read that fails leaves the plan on the screen, with
  what it can't name or sum said so in words.
- The planning screen's parts share one selection, a route or a stop, in a Zustand store that holds IDs
  only and is never persisted (FR-150, NFR-230): `src/frontend/web/src/features/planning/selectionStore.ts`.
  `PlanningScreen` takes what draws the routes as its `routeLines`, and mounts it inside the map.
- A call to `placeCustomerLocation`: the same filter, session and interceptor run, and Spring MVC
  checks the body's latitude and longitude ranges and the `If-Match` against the generated
  `OrdersCustomersApi` before `CustomerController` starts. The controller builds the point and
  calls `PlaceCustomerLocation`, which runs `PlaceCustomerLocationChange` through `Refusals`: one
  transaction loads the customer from `CustomerRepository`, checks the `If-Match` version, places
  the point inside the service area `BoundaryFileServiceAreas` read at startup, saves the customer
  and writes the success's audit record. The controller answers 204 with the new `ETag`. A refusal,
  such as `OUTSIDE_SERVICE_AREA`, answers 422, its record written once the transaction has rolled
  back. `CustomerControllerIT` and `PlaceCustomerLocationTest` test it in the same two ways, and
  `PlaceLocationPage.test.tsx` and `chooseOnMap.test.tsx` the location page against MSW's answers.
  In Chromium, `tests/e2e/map/place-location.spec.ts` saves a location by keyboard alone, and checks
  where a click puts the marker.
- A call to `registerCustomer`, `searchCustomers` or `findLikelyDuplicateCustomers`: the same filter, session and interceptor run.
  For `registerCustomer`, `CustomerController` passes the form's name, phone, address, note and
  window to `RegisterCustomer` as plain values, which runs `RegisterCustomerChange` through
  `Refusals`: one transaction builds those values — so a blank name, an invalid phone or an
  inverted window is refused with its code and recorded — takes the company's defaults when the
  form sends none, stores the customer, writes its geocoding request and the success record; the controller answers 201
  with the new `ETag`. `searchCustomers` takes what the dispatcher typed in its body, never in the URL
  ([ADR-223](../ADRs/ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md)), and reads through `CustomerQueries`, whose search asks
  `JpaOrdersViews` for one more customer than the limit and scans `orders.customer` by name, E.164
  phone and normalized address (ADR-192), ordered by name then ID with `hasMore` set past the limit.
  `findLikelyDuplicateCustomers` is a `POST` that only reads, as the search is: `CustomerQueries`
  builds the phone and the address as registering does, so a bad one is refused on its field with
  no audit record, then asks `JpaOrdersViews` for the active customers with the same E.164 phone or
  normalized address, by name then ID, and says of each which of the two it shares (FR-212). The
  customer form calls it before `registerCustomer`, and its *Save anyway* skips it, unless the save
  before may have been stored. Leaving the form during the check registers nothing, and a notice says so.
  `RegisterCustomerTest`, `CustomerQueriesTest`, `OrdersViewsPersistenceIT` and
  `CustomerControllerIT` test them, and `CustomerForm.test.tsx` the web app's form and
  `CustomerPicker.test.tsx` its customer search against MSW's answers.
- A call to `listCustomers`: the same filter, session and interceptor run. `CustomerQueries.list` asks
  `JpaOrdersViews` for one customer more than the limit, from the offset, by name then ID with no
  anonymized one, and sets `hasMore` from the extra row
  ([ADR-235](../ADRs/ADR-235-a-client-api-list-is-paged-by-offset-and-says-whether-more-follow.md)).
  `CustomerQueriesTest`, `OrdersViewsPersistenceIT` and `CustomerControllerIT` test it, and
  `CustomersPage.test.tsx` the web page against MSW's answers.
- A call to `placeOrder`: the same filter, session and interceptor run, and Spring MVC checks the
  body against the generated `OrdersOrdersApi`, so a priority outside 1 to 5 or a service time
  outside 1 to 1,440 minutes answers 400. `OrderController` parses the window's two `HH:mm` times
  and passes the rest to `PlaceOrder` as plain values, which runs `PlaceOrderChange` through
  `Refusals`: one transaction loads the customer, takes its defaults through
  `Customer.requireDefaultsForNewOrder`, so a retired or anonymized customer is refused (FR-193), builds the
  form's values, and then takes the date's lock: `JpaOrderRepository.readCapacityUnderLock` takes the
  transaction-scoped advisory lock `orders:date-capacity` on the date and reads its uncancelled
  orders and references (ADR-060, ADR-127 decision 9). `Order.place` refuses a past date, a date more
  than a year ahead, a missing service time, a reference taken on the date and a date already holding
  200 orders (BR-101, BR-116, BR-124, BR-141, FR-211); the order is added, with the time it joined
  its date in `placed_at` (BR-71), the success record written, and the lock released when the
  transaction commits, so a second placing on the date waits for it and counts the first. The
  controller answers 201 with the order's `Location` and `ETag`; a refusal answers 404 or 422, its
  record naming the customer. `PlaceOrderTest`, `OrderPersistenceIT` and `OrderControllerIT` test it,
  and `OrderForm.test.tsx` the web app's form against MSW's answers.
- A call to `listOrdersOnDate`, and a solve's read of a date's orders: the same filter, session and
  interceptor run, then `OrderController` passes the query's date to `OrderQueries.listForDate`, which
  builds the `DeliveryDate`, so a year outside 1 to 9999 answers 422 `DATE_OUT_OF_RANGE`. In one
  read-only REPEATABLE READ transaction it reads `JpaOrdersViews.listOrdersOn`, Planning's
  `OrderPlacement.listPlacementsOn` and Live Operations' `StopProgress.listStatesOn` once each, and derives
  each order's status through `OrderStatus.derive` (DL §9.6). `listOrdersOn` is one query over
  `orders.customer_order` joined to `orders.customer` and left-joined to its flags, a row per flag,
  cancelled orders included, ordered by the window's start, then its end, then the order's ID, joined
  into one `OrderRow` each, whose location is rebuilt through `Location.ofStored`; no aggregate is
  loaded (ADR-178). The two other reads answer no entry until they are built, so the controller
  answers 200 with each order's reference, the customer's name and address as typed (left out once
  it is anonymized, BR-98), the window as two `HH:mm` times, kg, litres, priority, the stored door
  flag, `cancelled`, and the customer's point and flags, and leaves the status out (FR-76); an
  order's ETA is Live Operations', which the screen reads from there.
  Planning's daily solve reads the same tables through `OrdersForDate.listUncancelledOn`, which
  `OrdersForDateService` answers from `JpaOrdersViews.listUncancelledOn`, a query of its own that leaves
  the cancelled orders out and reads no name, address or reference, so a damaged one can't fail a
  solve. It runs inside its caller's transaction, which it joins (ADR-179); the solve calls it
  twice, to size the matrix and to read the day's facts: each `OrderFact` takes the customer's point, empty while it is missing, so the solve
  drops the order as missing location (BR-14), and `isOutsideServiceArea` from the customer's
  `OUTSIDE_SERVICE_AREA` flag, which a hand-placed location never carries (FR-217, FR-320); the
  window, service time, door flag, `placed_at` and last change come from the order's own columns.
  `OrdersForDateServiceTest`, `OrderQueriesTest`, `OrdersViewsPersistenceIT`, `OrderControllerIT`
  and `RunSolveJobIT` test them.
- A call to `searchOrders`: the same filter, session and interceptor run. It is a `POST` that only
  reads, since its text may be a name or a phone, so `OrderController.searchOrders` carries
  `@ReadsOnly` and a refusal leaves no audit record
  ([ADR-237](../ADRs/ADR-237-the-list-of-every-order-is-one-read-by-post-paged-by-offset-with-no-new-index.md)).
  The controller passes the body's text, dates and address filter plain to `OrderQueries.search`,
  which builds each `DeliveryDate`, so a year outside 1 to 9999 answers 422 `DATE_OUT_OF_RANGE`
  before any read, and asks `JpaOrdersViews.listOrders` for one more order than the limit, to set
  `hasMore`. `listOrders` reads in two queries: the page's order IDs, every date's orders by date, the
  latest first, then by window and ID, narrowed by the dates, by a text matched against the
  customer's name, E.164 phone and normalized address in a subquery or against the reference, and
  to the active customers with a flag other than `CREATED_BY_IMPORT`; then `listAllOn`'s join, for
  those IDs alone, so a customer's flags never shorten the page. No index serves it (ADR-237). The
  controller answers 200 with each order's date, reference, the customer's name and address as typed
  (left out once it is anonymized, BR-98), the window, kg, litres, priority, `cancelled`, whether
  the customer has a location, never the point itself, and its flags, without a status (FR-421,
  FR-259). `OrderQueriesTest`, `OrdersViewsPersistenceIT` and `OrderControllerIT` test it, and
  `AllOrdersPage.test.tsx` tests the web page against MSW's answers.
- A call to `listFlaggedCustomers`: the same filter, session and interceptor run, then
  `CustomerController` calls `CustomerQueries.listFlaggedAddresses`, which hands on what
  `JpaOrdersViews.listFlaggedCustomers` reads: one query over `orders.customer` joined to its flags, a
  row per flag of each active customer, ordered by name and then ID, joined into one
  `FlaggedCustomer` each, whose location is rebuilt through `Location.ofStored`. No aggregate is
  loaded ([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md)).
  The controller answers 200 with each customer's point, if it has one, its flags, and its version
  as an `etag`, which placing the customer's location sends back as `If-Match`.
  `CustomerControllerIT`, `OrdersViewsPersistenceIT` and `CustomerQueriesTest` test it, and
  `FlaggedAddressesPage.test.tsx` the page against MSW's answers.
- A call to `getGeocodingBacklog`: the same filter, session and interceptor run, then
  `CustomerController` calls `CustomerQueries.getGeocodingBacklog`, which passes Israel's today to
  `JpaOrdersViews.getGeocodingBacklog`: one statement counts the requests in
  `orders.geocode_request` whose customer still needs an answer, by `Customer.awaitsGeocodeOf`'s rule, and asks
  whether the day's `orders.geocode_tries` reached 1,000 (NFR-135). It takes no lock, unlike the
  geocoding job's own count, so a page that asks every 5 seconds never holds a run up. The answer is
  200 with the two values, and no personal data. `CustomerControllerIT`,
  `GeocodingBacklogPersistenceIT` and `CustomerQueriesTest` test it, and
  `geocodingBacklog.test.tsx` the page's line.
- A call to `previewOrderImport`, `getOrderImport`, `confirmOrderImport` or `discardOrderImport`:
  the same filter, session and interceptor run. Tomcat's multipart cap (5 MB a file, 6 MB a request)
  answers an upload over it with 413 `BODY_TOO_LARGE` before any controller runs (NFR-37, #140).
  `OrderImportController` hands the file's bytes to `OrderFileReader`, which refuses a workbook, a
  file that isn't strict UTF-8, a line over 16,384 characters, a broken quote, a line break in a
  cell, a bad header and more than 1,000 rows, each with its `IMPORT_FILE_*` code. The controller
  writes that refusal's audit record itself, naming nothing, since no import exists, and
  `OrdersErrorHandler` answers 422 and logs the code. A file that reads goes through
  `ImportRowParser` to `PreviewOrderImport`, which checks every row against the customers at its
  address and each date's capacity, under the dates' locks taken in ascending order, and stores
  the preview with its rows; the controller answers 201 with `Location`, `ETag` and every row's
  fields, or its cells' text when they couldn't all be read (ADR-228), and errors, read back
  through `ImportQueries.getPreview` and `JpaOrdersViews.findImportPreview`.
  That read takes the import's own columns, its rows as their stored form and the customers its
  `AMBIGUOUS_ADDRESS` errors name, without loading the batch (ADR-178). `getOrderImport` answers
  the same preview, or a confirmed import's rejected rows, and 404 for one discarded, or past its
  hour, which `ImportQueries` measures itself, since the hourly sweep stores a preview as expired up
  to an hour after its own hour ends.
  `confirmOrderImport` runs `ConfirmOrderImportChange` through `Refusals`, in one transaction:
  - it takes the confirmations' advisory lock `orders:confirm-import` first, so a second click, or
    a second import at a new address, waits and then reads what the first stored;
  - it loads the import and checks `If-Match` (412 when stale);
  - it reads every address's candidates in one query, then takes the dates' locks;
  - `ImportBatch.confirm` checks every row again and refuses an expired, ended or not-accepted
    import, or one with no valid row (`NOTHING_TO_IMPORT`, FR-413);
  - it saves the import first, then adds the new customers and orders in one flush each, with
    batched inserts, and a geocoding request per new customer;
  - it writes one success record that names the import alone (ADR-218).

  The controller answers 200 with the new orders, the new customers and each rejected row.
  `discardOrderImport` runs `DiscardOrderImportChange` the same way and answers 204.
  `ConfirmOrderImportTest`, `ConfirmOrderImportIT`, `ImportBatchPersistenceIT`,
  `OrderImportControllerIT` and `WebOverTomcatIT` test them, and `ImportedCustomersIT` the customers
  a confirmation creates: one per new normalized address, made from its first row that imports,
  flagged `CREATED_BY_IMPORT`, and a row without a name or phone rejected while the rest import
  (FR-311, ADR-172 decision 8).
- The import previews' sweep (FR-399, NFR-31, ADR-086). `ExpireImportPreviewsSchedule`, in Orders'
  `in/schedule`, runs `ExpireImportPreviews` at the top of every hour in `Asia/Jerusalem`, under a
  fresh trace ID and the server step `expireImportPreviews`. The sweep lists the open previews made
  over an hour ago (`ImportBatchRepository.listPreviewsOlderThan`, read through the partial index
  `import_batch_previewed_at`), then expires each in a transaction of its own
  (`ExpireImportPreviewsChange`): it loads it, stores it as expired, which deletes its rows, and
  writes its success record. A preview confirmed, discarded or expired since it was listed is
  skipped, and so is one changed before its save or whose row another transaction holds past the
  lock timeout: if still open, the next run lists it. Any other failure, such as a preview that
  can't load or a refusal that doesn't say it ended, is a defect: the sweep goes on with the rest,
  then fails the run with `PreviewsNotExpired`, and the schedule logs one ERROR line for each such
  preview, naming its ID and its own cause's type, with no value. A second run of one hour expires
  nothing more.
  `ExpireImportPreviewsTest` and `ExpireImportPreviewsScheduleTest` run it against in-memory fakes,
  and `ExpireImportPreviewsScheduleIT` through PostgreSQL.
- A call to `addDepot`, `changeDepot`, `changeDepotHours` or `getFleetRegister`: the same filter,
  session and interceptor run, and `PreconditionHeadersInterceptor` refuses `addDepot` with 400 when
  its `If-Match`/`If-None-Match` pair is wrong. For a depot change, `FleetDepotController` passes the
  name, location and hours to `AddDepot`, `ChangeDepot` or `ChangeDepotHours` as plain values, each
  of which runs its `Change` through `Refusals`: one transaction builds the `DepotName`, `GeoPoint`
  and `DepotHours` — so a blank name or invalid hours is refused with its code and recorded — stores
  the register at the sent version and writes the success record; the controller answers 201 or 204
  with the register's new `ETag`. `getFleetRegister` reads through `FleetQueries`, whose `getFleetRegister`
  asks `JpaFleetViews` for the depots and vehicles by path without loading the aggregate (ADR-178),
  and answers 304 when the caller's `If-None-Match` matches. `AddDepotTest`, `ChangeDepotTest`,
  `ChangeDepotHoursTest`, `FleetViewsPersistenceIT`, `FleetDepotControllerIT` and
  `FleetRegisterControllerIT` test them, and `DepotForm.test.tsx` and `DepotsPage.test.tsx` the web
  app's form and page.
- A call to `addVehicle` or `changeVehicle` runs as a depot's does, `addVehicle` with the same pair of
  headers. `FleetVehicleController` passes the name, plate, capacities and depot IDs as a
  `ProposedVehicle`, which `AddVehicle` or `ChangeVehicle` turns into the domain's `VehicleDetails`
  inside `Refusals`, so a refused value is recorded, and a refused name or plate names its field
  (ADR-215). The `Change` then has `FleetRegister` check the limit of 15 active vehicles, for an add
  only (BR-36), that both depots are active (BR-40) and that the name and plate are unique among active
  vehicles (BR-48), saves the register at the sent version and writes the success record.
  `AddVehicleChange` never creates the register: before the first depot, the call is refused with
  `UNKNOWN_DEPOT`. `AddVehicleTest`, `ChangeVehicleTest` and `FleetVehicleControllerIT` test them, and
  `VehicleForm.test.tsx` and `VehiclesPage.test.tsx` the web app's form and page.
- A call to `registerDriver`, `changeDriverDetails`, `listDrivers` or `listUnlinkedDriverAccounts`:
  the same filter, session and interceptor run. `FleetDriverController` passes the name, phone, shift
  and vehicle ID as a `ProposedDriver`, which `RegisterDriver` or `ChangeDriverDetails` turns into the
  domain's values inside `Refusals`, so a refused value is recorded, and a refused name or phone names
  its field (ADR-215). `RegisterDriverChange` asks Access's `Accounts.isActiveDriver`, and
  `Driver.register` refuses an account that already has a driver record or is not an active driver. The
  call sends no version, so one that loses the race for an account is run again and then refused. A
  change sends the driver's own `etag` as `If-Match`. `listDrivers` reads every record through
  `JpaFleetViews` without loading a driver (ADR-178), and `listUnlinkedDriverAccounts` answers Access's
  active driver accounts that key none. `RegisterDriverTest`, `ChangeDriverDetailsTest`,
  `FleetQueriesTest`, `DriverViewsPersistenceIT` and `FleetDriverControllerIT` test them, and
  `DriverForm.test.tsx` and `DriversPage.test.tsx` the web app's form and page.
- A call to `getDayRoster`, `fillDayRoster`, `changeShift`, `assignVehicle` or `unassignVehicle`:
  the same filter, session and interceptor run, and `PreconditionHeadersInterceptor` refuses a change
  with 400 when its `If-Match`/`If-None-Match` pair is wrong. `FleetRosterController` passes the date
  and the times as plain values, so `DeliveryDate` and `ShiftHours` are built inside `Refusals` and a
  refused one is recorded. A change's `Change` asks Access once whether the driver's account is an
  active Driver (`unassignVehicle` doesn't ask), loads the date's roster, or opens one when the date
  has none, checks the sent version (BR-76), applies the change and saves, with its success record,
  which names the roster and so its date (ADR-220); it answers 204 with the roster's new `ETag`. The
  roster refuses all four changes on a past date, today being the day in Israel (BR-142).
  `changeShift` alone opens a roster: `assignVehicle` and `unassignVehicle` refuse a driver the date
  doesn't roster. `fillDayRoster` sends no version: it reads every driver
  record, asks Access once, with `activeDriversAmong`, about the accounts of the active ones, fills
  what nobody set, and stores only when it gave someone a value. A fill that loses the race for the
  date's first roster breaks the date's unique key and is run again, then finds the roster filled
  (ADR-121 decision 4). `getDayRoster` reads through `RosterQueries`, whose `getRoster` asks
  `JpaFleetViews` for the version, the entries, the unavailable vehicles and the rostered drivers'
  statuses by path (ADR-178), then asks Access once about the active ones; it sends the `ETag` only
  once the roster is stored. A solve reads the same roster through `FleetFactsService.getRosterOn`,
  which keeps only the active drivers. `FillDayRosterTest`, `ChangeShiftTest`, `AssignVehicleTest`,
  `UnassignVehicleTest`, `RosterQueriesTest`, `FleetFactsServiceTest`, `RosterViewsPersistenceIT`,
  `FleetRosterControllerIT` and `RunSolveJobIT` test them, and the web app's `RosterPage.test.tsx`
  its page and its fill, and `RosterRow.test.tsx` a row's changes and the version each sends.
- A queued daily solve job, on its lane's worker: `SolveLaneWorkers` runs `RunSolveJob.runNext`
  under a fresh trace ID, its server step `runSolveJob`. `RunSolveJobChange.claim` locks the lane's
  oldest queued job with `FOR UPDATE SKIP LOCKED`, and no lane lock, marks it building its matrix,
  and commits it with its audit record. `SolveRequestAssembler.assembleDailySolveRequest` then reads the date's facts
  in two read-only transactions, the second at REPEATABLE READ, and asks `TravelTimes` for a
  matrix between them only when the plan's stored one doesn't serve; a date with no orders fails
  the job before it is asked. `startSearch` commits the start of the search, from which the
  limit runs (BR-75); the optimizer is called outside any transaction, through
  `OptimizerRouteOptimizer`, which sends the date by position, waits the limit plus
  `dispatchflow.optimizer.grace`, 30 seconds unless set, never retries, and maps the answer, or
  its absence, to a result or a reason (ADR-051); and
  `endDailyJob` checks the
  plan's locks, keeps the result with its objective and stats or fails the job with its reason,
  saves the job and only then stores the matrix (ADR-128). Each commit tells `LiveUpdates`, and
  each raises nothing but the end, which raises `SolveSucceeded` or `SolveFailed`. A job that
  ended meanwhile drops the answer, though the watchdog that is to end an overdue one isn't built
  yet; anything else that stops the step fails the job as
  *interrupted* and is logged at ERROR with the job's ID and the exception value-free
  ([ADR-187](../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md)). `RunSolveJobTest`, `SolveRequestAssemblerTest`
  and `SolveLaneWorkersTest` run it against in-memory fakes, and `RunSolveJobChangeIT` its
  transactions against PostgreSQL.
- A daily solve job's end, on an asynchronous listener's thread once the end has committed:
  `ApplySolveResultListener` hears `SolveSucceeded` and calls `ApplySolveResult`, which gives the plan
  the job's routes, drops and excluded vehicles and makes it *ready*; `RecordSolveFailureListener`
  hears `SolveFailed` and calls `RecordSolveFailure`, which returns the plan to *draft*, or to *ready*
  if it was solved before. Each `Change` loads the plan, changes and saves it and writes its audit
  record, which names the plan and the job, in one transaction, as the server step `applySolveResult` or
  `recordSolveFailure`, under the trace ID of the step that ended the job, or a fresh one when the
  registry delivers the event again. Every line it logs carries the event's ID as `eventId`.
  `LiveUpdates` is told after the commit. A job the plan doesn't wait for, as in a repeated delivery
  or on an abandoned plan, saves, records and sends nothing, so the version a dispatcher holds stays
  good; a re-optimization's end changes no plan. `ListenerRetry` runs a use case that lost a race, a
  save's conflict or a lock it didn't get, again at once, in a fresh transaction, up to three more
  times; after that, or on any other failure, the publication fails and `EventPublicationRetries`
  delivers it again
  ([ADR-057](../ADRs/ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md),
  [ADR-136](../ADRs/ADR-136-the-core-waits-two-seconds-for-a-lock-and-a-lock-it-cannot-get-is-retried.md),
  [ADR-129](../ADRs/ADR-129-transactions-start-only-in-the-service-layer.md)).
  `ApplySolveResultTest`, `RecordSolveFailureTest` and the listeners' tests run it against in-memory
  fakes, and `SolveEndedListenersIT` against PostgreSQL and the registry.
- The seeded accounts, at each start under exactly `dev` or exactly `test`: `SeedAccountsAtStartup`,
  Access's `in/job` trigger, is an `ApplicationRunner` under `@StandInOnly`, so it runs once the
  context has started, when the web server already listens and before the core reports itself
  ready. It binds every entry of `seeded-accounts.properties`, all four parts, and fails the start
  when the list is missing. It hands the entries, in the order of their names, to `SeedAccounts`
  under one `seedAccounts` server step's trace ID, which the audit records and its log line both
  carry. `SeedAccountsChange` stores each entry whose ID no account has, in a transaction of its own
  that first takes the seed's advisory lock, so two cores starting at once store each entry once,
  and writes the account's audit record in it. It never changes a stored account, so the seed runs at
  every start and adds only what the list gained. A refused entry is recorded once its transaction
  has rolled back, and the entries before it stay stored. A list that names one ID or one address
  twice, an entry whose address an account with another ID holds, or an entry that doesn't parse
  stops the start, naming the entry or its ID, never an address, and the step's trace ID
  ([ADR-133](../ADRs/ADR-133-a-startup-step-is-a-job-and-access-declares-one.md)). The list holds
  an Admin, a Dispatcher and the demo day's five Drivers, `driver-1@dispatchflow.test` to
  `driver-5@dispatchflow.test`. `SeedAccountsTest` and `SeedAccountsAtStartupTest` run it against
  in-memory fakes, and `SeedAccountsAtStartupIT` and `SeedAccountsChangeIT` against PostgreSQL.
- Geocoding a new customer (FR-12, FR-63, FR-64). Registering one writes a request to
  `orders.geocode_request` in its own transaction, through `JpaGeocodeRequests`.
  `GeocodeCustomersSchedule` runs `GeocodeCustomers` 10 seconds after its last run ends: it claims
  the due requests (`FOR UPDATE SKIP LOCKED`, at most 20 a run and at most what is left of
  NFR-135's 1,000 lookups that Israel day, counted in `orders.geocode_tries`, ADR-213), skips one
  whose customer moved or was placed by hand meanwhile, looks each other up and asks `OsrmRoadSnap` how far its
  point is from a road, outside any transaction, then records each customer in a transaction of its
  own (`GeocodeCustomersChange`). A request the geocoder or OSRM can't answer is tried again 15
  minutes later, and given up as no match after 24 hours. A confirmed import writes one request for each
  customer it creates (`ConfirmOrderImportChange`). `GeocodingAdapter`
  cuts the normalized address's apartment, floor, entrance and code details (`AddressDetails`,
  [ADR-205](../ADRs/ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md),
  [ADR-244](../ADRs/ADR-244-a-door-marker-never-takes-another-marker-as-its-detail.md)),
  and an address of door details alone answers no match. It reads `orders.geocode_cache` by the cut
  text and the provider, `esri` or `esri-fake`, through `JpaGeocodeCache`, whose every call runs in
  Spring Data's own transaction, outside any service's, and a hit moves the row's last use. On a miss
  `EsriClient` posts the cut text to Esri, or to the fake in `fake` mode, maps the candidates to a
  match quality, and the cache stores a found answer with Esri's answer type and score; the first
  answer stored for a key is kept
  ([ADR-204](../ADRs/ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md)).
  An outage, a refusal or an answer it can't read is `GeocoderUnavailable`, logged with a status or
  Esri's code alone, and stores nothing. `GeocodingAdapterTest`, `EsriClientTest` and
  `FakeEsriStubsTest` drive it against WireMock, and `GeocodingAdapterIT` through PostgreSQL.
- An error inside `core`: `TraceIdFilter` gives the request its trace ID, from its `traceparent`
  or made fresh, in the MDC. The call wrapper runs the handler, again while it loses a race and no
  read-write transaction of the try has committed. An exception goes to the first handler, in `HandlerOrder`,
  that maps it, which answers the `Problem` that `Problems` builds, with the trace ID, and logs one
  JSON line (Elastic Common Schema) carrying the same ID. An error that no handler answers, or that
  a servlet filter raises, reaches `ErrorEndpoint`, which answers the same `Problem`: for one that
  escaped every handler, `TraceIdFilter` asks Tomcat for that error dispatch, so `ErrorEndpoint`
  logs it once, with the ID. `web`'s `*Test` classes drive each step through MockMvc, `WebIT`
  checks the wiring in the whole application, and `WebOverTomcatIT` sends requests to a real Tomcat
  for its refusals of a request's parameters and its error dispatch.
- A save and a load through a persistence adapter: each module's `*PersistenceIT` saves an
  aggregate into a PostgreSQL container and loads it in another transaction, and where a stored
  value can be damaged it damages one with SQL to check that the load refuses it
  ([data-model.md](data-model.md#where-the-stored-state-is-tested)).
- A request inside `optimizer`: `TraceMiddleware` takes the trace-id of a valid `traceparent`, by
  the core's rules, or makes a fresh one, and binds it to every line the request logs through
  `logs.bind_trace_id`, which first clears what an earlier request bound. When the request is
  answered, it logs one line with the method, the matched route's template, the status and the
  duration; a health probe's line is at DEBUG. `test_trace.py` drives it through
  `TestClient`.

- A solve request inside `optimizer`: `BodyLimitMiddleware` refuses a body over 2 MiB, FastAPI
  validates the rest against the generated models, which convert no value from another JSON type,
  and `mapping.py` turns it into the application's request. The lane sends it over a pipe to its
  worker process, which runs `Solve`, and `responses.py` turns the outcome into the answer. Any
  error, a busy lane or a passed deadline answers as a `Problem`. `test_solve.py`,
  `test_problems.py`, `test_lanes.py` and `test_contract_examples.py` drive it through `TestClient`;
  [optimization-engine.md](optimization-engine.md) holds the rest.

A solve job's trace ID reaches the optimizer as a `traceparent`, so the lines both services log
for one solve share it. A request traced from a frontend through `core` and `optimizer` and back
isn't written yet.

## External dependencies and integration points

| Dependency | Used by | For |
|---|---|---|
| PostgreSQL 18.7 | `core` | The database, one schema per module, each with tables, and `events` for Spring Modulith's event publication registry ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)). The `migrate` command runs the Flyway migrations as `dispatchflow_owner` before the core starts, and the core connects as `app`. The tests' Testcontainers server starts with the dev stack's four server settings ([ADR-152](../ADRs/ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md)) ([ADR-041](../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md), [ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md)); `infra/deploy/postgres/initdb/create-roles.sql` creates both roles in a new database. In a Testcontainers container for `*IT` tests and `just core-run`, which need Docker ([ADR-014](../ADRs/ADR-014-real-dependencies-in-containers-for-tests-and-local-runs.md), superseded by [ADR-042](../ADRs/ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md): the tests keep Testcontainers, and `just core-run` stays ([ADR-151](../ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md))). The Testcontainers container runs that init script, and Flyway runs in the core's JVM there, as the owner. In the development stack, `infra/deploy/compose.dev.yaml`'s `postgres` service runs it, with #250's log and message settings, and its `migrate` service runs the migrations as the owner before `core` starts. Elsewhere `core` and `migrate` read `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` from the environment |
| Esri ArcGIS Geocoding (`geocode-api.arcgis.com`, `findAddressCandidates` in stored mode) | `core`, in `real` mode only | Geocodes a customer's address with its door details cut, by POST with the key as a bearer token, two candidates at most ([ADR-173](../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md), [ADR-200](../ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md)). Each lookup is charged to a team member's card with no cap, so `fake` is the default; until [Q-42](../requirements/requirements.md#open-questions) it is sent only synthetic and public addresses. The data inventory names it |
| WireMock 3.13.3 (`wiremock/wiremock:3.13.3`, and the `org.wiremock:wiremock-standalone` test dependency) | the development stack's `wiremock` service; `core`'s tests | The fake Esri, answering on 127.0.0.1:8089 from the stubs in `infra/deploy/wiremock/mappings/`: written by hand, except the demo day's in `demo-day/`, which research's `demo_day` command writes at OpenStreetMap's points ([ADR-219](../ADRs/ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md)), with no request journal and no proxying; in the core's tests, the stand-in for Esri, OSRM and the optimizer. `check_dev_stack.py` holds the image to the pom's version. An Apache 2.0 licence |
| OR-Tools 9.15 | `optimizer` | The product's solver, run in-process by its adapter, `adapters/outbound/solvers/ortools/`; the only module that imports it. An Apache 2.0 licence |
| PyVRP | `research` | A reference solver for benchmarks. Never installed in `optimizer`. Installed without the matplotlib it declares for its plots ([ADR-209](../ADRs/ADR-209-research-drops-the-matplotlib-that-pyvrp-declares-until-the-study-draws-figures.md)) |
| datamodel-code-generator 0.115.0 | `optimizer`'s dev group | Writes the HTTP adapter's Pydantic models from `optimization-api` before every check, run and image build, never committed ([ADR-195](../ADRs/ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md)). An MIT licence |
| pyosmium 4.4.0 (`osmium` on PyPI) | `research`'s generator | Reads house addresses and town boundaries from the full extract `just data` keeps in `data/osm/`, `israel-and-palestine-<pin>.osm.pbf` with the justfile's `geofabrik_extract` as the pin, never from the `beer-sheva.osm.pbf` clip beside it, which cuts the boundaries of towns on its edge. A BSD 2-clause licence; the addresses are OpenStreetMap data under the ODbL 1.0 |
| Faker 40.83.0 | `research`'s generator | Customers' names in Hebrew (`he_IL`), seeded per day. MIT licence |
| Caddy 2.11.9 (`caddy:2.11.9-alpine`, on its tag until January: [ADR-047](../ADRs/ADR-047-images-pinned-by-digest-and-core-on-temurin-25-jre.md)) | the development stack's `tiles` service; `just data` | Serves `data/tiles/` and answers the PMTiles reader's range requests ([ADR-084](../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md)). Its shell, `wget` and `tar` run the `just data` steps the pmtiles image can't. Apache License 2.0 |
| OSRM 26.11.0 (`ghcr.io/project-osrm/osrm-backend:26.11.0-debian`, on its tag until January: [ADR-047](../ADRs/ADR-047-images-pinned-by-digest-and-core-on-temurin-25-jre.md)) | the development stack's `osrm` service; `just data`; the core's `OsrmRoadSnap`, `OsrmTravelTimes` and `OsrmRouteShapes` | Prepares the road network with its car profile and serves travel times and routes, and the core's geocoding job the distance from a found point to a road. A BSD 2-clause licence |
| osmium-tool 1.18.0-1 (Debian trixie's package, in `infra/osrm/Dockerfile`: [ADR-185](../ADRs/ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md)) | `just data` | Clips Geofabrik's extract to `infra/osrm/beer-sheva.geojson`. A GPL-3.0-or-later licence; it runs only on the laptop, and nothing ships it |
| Geofabrik's Israel and Palestine extract of 1 December 2026 (pinned with its hash: [ADR-185](../ADRs/ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md)) | `just data`, for OSRM; `research`'s generator, for houses and town boundaries | The road network, the houses and the boundaries, from OpenStreetMap under ODbL 1.0 |
| The Be'er Sheva municipality's open data on data.gov.il, as of 27 December 2026 | `core`'s tests | The known locations of the public places that `EsriMatchRateMeasurement`, run by hand alone, measures Esri's match rate on (#175), copied once into `core`'s test resources, whose README gives the credit |
| go-pmtiles 1.31.2 (`protomaps/go-pmtiles`, pinned by digest) | `just data` | Cuts Be'er Sheva's tiles from the pinned Protomaps build. A BSD 3-clause licence |
| Protomaps basemap build 20260811 (basemap 4.15.1, pinned with its hash: [ADR-158](../ADRs/ADR-158-the-alphas-tiles-come-from-a-pinned-protomaps-build-checked-by-hash.md)) and `protomaps/basemaps-assets` at a pinned commit | `just data`, for the web app's map | The tiles are an ODbL Produced Work of OpenStreetMap, which must be credited (NFR-18). The fonts are Noto, under the SIL Open Font License 1.1; the sprite is derived from the MIT-licensed `tangrams/icons` |

Besides Esri, which `core` calls only in `real` mode, no other outside service is called at run time. `just data` downloads from three sources outside
Israel, and sends them no company or personal data: on each run, the tiles it cuts from the pinned
Protomaps build (`build.protomaps.com`) and the archive of the pinned commit of
`protomaps/basemaps-assets` (GitHub), and, until a checked copy is in `data/osm/`, the pinned
Geofabrik extract (`download.geofabrik.de`), each checked against its SHA-256. `core` and `optimizer` each have a `Dockerfile`, and neither
runs as root ([ADR-019](../ADRs/ADR-019-container-images-run-as-non-root.md)). The core's image is
built from the repository's root, so the build sees the two contracts the core generates from, the
client API's, for its interfaces, and the optimization API's, for its optimizer client;
`src/backend/core/Dockerfile.dockerignore` lets in only `src/backend/core/`,
`contracts/client-api/v1/` and `contracts/optimization-api/v1/`. The optimizer's is
built from the root too, and its `gen` stage writes the HTTP adapter's models from the optimization
API's contract; its `Dockerfile.dockerignore` lets in only `src/backend/optimizer/` and
`contracts/optimization-api/v1/` ([ADR-195](../ADRs/ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md)).
`infra/deploy/compose.dev.yaml` runs PostgreSQL, the `migrate` step, the core under the `dev`
profile, the optimizer, the `wiremock` service (WireMock 3.13.3, the fake Esri, answering from
`infra/deploy/wiremock/mappings/`), the `tiles` service (Caddy 2.11.9, serving the map's files from
`data/tiles/`) and the `osrm` service (OSRM 26.11.0, serving `data/osrm/`), both under the `data`
Compose profile, which `just infra-check` doesn't start ([ADR-152](../ADRs/ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md)),
and the web app's dev server (`src/frontend/web/Dockerfile.dev`) on a laptop,
each service with only its own credentials, every port bound to `127.0.0.1`, and no copy of a
service's memory left on the laptop when it crashes ([ADR-226](../ADRs/ADR-226-a-service-that-crashes-leaves-no-copy-of-its-memory-on-its-host.md)). The web app's
`vite.config.ts` proxies `/api/` to the core, keeping the browser's `Host` and `Sec-Fetch-Site`,
and `/map/` to the `tiles` service with the prefix removed. `just data` builds the map's files:
Be'er Sheva's tiles, cut with the `pmtiles` CLI from a pinned Protomaps build to
`infra/osrm/beer-sheva.geojson`, and the style's fonts and sprite from a pinned commit of
`protomaps/basemaps-assets`. It then prepares the road network: the pinned Geofabrik extract,
checked by hash, clipped to the same boundary with osmium-tool and prepared by OSRM for contraction
hierarchies into `data/osrm/`, with a `BUILD` file naming its sources
([ADR-185](../ADRs/ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md)).
The clip stays in `data/osm/beer-sheva.osm.pbf`, beside the checked extract. `just dev` stops,
naming `just data`, while `data/osrm/` holds no road network, or one whose `BUILD` names another
extract or OSRM image than the `justfile`'s pins.
`just dev` starts the stack, the `data` profile included, and waits until every service is healthy
and the migrate step has finished, then Compose Watch copies edits into the web app and the
optimizer; `just dev-down` stops it, and `just db-reset` also deletes its database, the stack's
only named volume, which every checkout of the repository shares
([ADR-156](../ADRs/ADR-156-just-dev-waits-for-a-healthy-stack-then-watches-and-the-stack-outlives-the-watch.md)).
`just infra-check` validates the file and starts every service outside the `data` profile in a
throwaway project, in `just check` and CI. At startup the core's `DatabaseSessionGuard` refuses a
session that logged in as another role and switched, a database role with an attribute that
passes the grants, one that belongs to any other role or owns an object, and a server whose
`lc_messages` isn't `C` or `POSIX`, the only settings that keep its messages in English
([ADR-151](../ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md), [ADR-152](../ADRs/ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md)).

## Structural decisions not visible from the file layout

- **Dependencies point one way.** Domain code imports no framework, I/O or transport type, and
  adapters depend on the domain ([ADR-001](../ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md)).
  In `core`, ArchUnit tests check the domain's purity rules over the shared kernel and every
  module's `domain` and `events` packages, the shape rules for restricted types, errors and events,
  and the package rules: no cycle between a module's domain packages, a domain root that imports
  none of its own subpackages, `@NullMarked` on the kernel and on every domain and events package,
  and no package below a module's `api`, `spi` or `events` or below the kernel, except
  `shared.adapter.in.<x>` and `shared.adapter.out.<x>`
  (`src/test/java/com/dispatchflow/architecture/domain/`, [ADR-118](../ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md),
  [ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)).
  The application rules, in `architecture/application/`, are listed in [`ApplicationRules`](../../src/backend/core/src/test/java/com/dispatchflow/architecture/application/ApplicationRules.java);
  rules 1 to 7 are [ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)'s
  decision 10, with rule 4 extended and rule 8 added by [ADR-121](../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md),
  and rule 7 widened to every application package by [ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md).
  Rules 9 to 11 are [ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md)'s, and rule 12 is
  [ADR-131](../ADRs/ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md)'s: the adapters of a module stay apart (no adapter uses another
  adapter of its module, `in` and `out` included), no adapter uses another module's adapter, no
  shared adapter uses anything outside the kernel, and only the optimizer adapters use the generated
  optimizer client. Rule 5's `@NullMarked` check covers the adapter packages too, and a test holds
  the tree to the adapters ADR-130, ADR-131 and ADR-140 declare. Rule 13 is [ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md)'s: `web`
  uses, of the modules, only their `application.api` and `events`, and rule 2 refuses every module a
  dependency on `web`, so `web` sits above the modules. Rule 14, also ADR-140's, lets only
  `web` and the modules' `adapter.in.web` use `CurrentActor` and `CurrentCall`, the holders of a web
  call's caller, rule 18 lets only `web`'s call wrapper bind them, and rule 17 lets only
  `web.security` build an `Actor` or a `CallContext`, beside the context's own `serverStep`; a test
  checks that each
  holder rule 14 names exists. Rule 15,
  also ADR-140's, keeps each module's root package to its
  `package-info` and its package-private `<Module>Configuration`, which declares no `@Bean` and no
  scan and imports only its own module's `application.service` classes. Rules 19 and 20 are
  [ADR-147](../ADRs/ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md)'s:
  the root package uses nothing below it, so the adapters may use its `StandInProfiles` and
  `@StandInOnly` without a
  cycle, and `web.security` uses no class directly in `web`, which depends on it. Rule 21, also
  ADR-147's, lets no handler take an `Actor` or a `CallContext`, alone, as a type argument or in an
  array, which Spring would build from the request's parameters. Rule 22, ADR-140's decision 2, is
  the twin of rule 12 for the code generated from `client-api`: only `web` and the modules'
  `adapter.in.web` use its types, a class that implements a generated `<Tag>Api` lies in the
  `adapter.in.web` of the module its tag starts with, and every generated interface has exactly one
  implementation there, so an operation with no controller fails the build. Rule 23,
  [ADR-168](../ADRs/ADR-168-every-layer-of-a-module-keeps-to-the-spi-its-arrows-name-and-the-registry-job-is-tested-as-scheduled.md)'s, holds every class of a module, its adapters
  included, to rule 1's `spi` check: another module's `spi` interface only if a dashed arrow names
  its module to implement it.
  The purity rules also allow the persistence annotations that [ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md) lists in the domain and the
  kernel, and `PersistenceRules` has eleven rules on how the domain is mapped: every aggregate root an
  `@Entity`, relationships only inside
  one aggregate, `@Version` only on `AggregateRoot`, every enum stored by name, a `@PostLoad` check on
  every entity root, no `@GeneratedValue`, no Spring Data interface wider than its port needs, every mapped
  table in its module's schema, no adapter that uses another module's entity, each stored form
  used only by its own module's domain and persistence adapter and extended by no class, and no
  stored form that opens a way to build or change it
  ([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md)). They check every
  production class, so a module mapped later is covered without editing a rule, and they fire on
  deliberately wrong fixtures. `TransactionRules` has twelve on where a transaction starts, how a
  listener names itself to the event registry, where an audit record is written, and the level a
  transaction reads at
  ([ADR-129](../ADRs/ADR-129-transactions-start-only-in-the-service-layer.md),
  [ADR-149](../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md),
  [ADR-150](../ADRs/ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md)):
  - `@Transactional` only in the services, directly or through an annotation;
  - every service transactional at class level, or holding the `<UseCase>Change` that is;
  - no transactional class or method that Spring can't subclass;
  - no outside-call port in a transactional class;
  - no read-only service that writes an audit record;
  - every read-only transaction, a class's or a method's, in a service that holds a `*Views` port
    asking for REPEATABLE READ, any other read-only one for it or for nothing, and every
    read-write one for no level
    ([ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md),
    [ADR-179](../ADRs/ADR-179-a-read-only-transaction-may-ask-for-repeatable-read-where-its-reads-must-agree.md));
  - `OpenTransaction.require` before every transaction-scoped lock;
  - no data reached by a service with no transaction, which may hold only its `Change`, outside-call
    and storeless ports, other services, and `api` or `spi` interfaces, `AuditLog` included;
  - every transactional event listener `@Async`, declared on no type another bean inherits, and
    named by a stable `id` of its own that the event registry stores with its publications ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md));
  - a success recorded only in a transactional service, at the default propagation and outside a
    read-only method;
  - a refusal recorded in no transactional class but the two named `Change`s that commit one on
    purpose, and Audit's `Refusals` helper called in none, those two included.
  Spring Modulith's `verify()` runs in `ModularityTest` ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)). It refuses a cycle
  between the eight modules, the kernel and `web`, and any use of another module's internals, an
  adapter's included; `ApplicationRules` rule 23 narrows an `spi` to the modules its arrows name
  ([ADR-168](../ADRs/ADR-168-every-layer-of-a-module-keeps-to-the-spi-its-arrows-name-and-the-registry-job-is-tested-as-scheduled.md)). Each module's root lists the named interfaces it may use, its `api`,
  `spi` and `events` and the kernel's packages, and the test keeps those lists, and the names the
  packages carry, in step with `ApplicationRules`' graph.
- **Every solver sits behind one `Solver` port** and is chosen by name
  ([ADR-004](../ADRs/ADR-004-pluggable-solver-port.md), amended by
  [ADR-044](../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md), which
  fixes its call as `solve(problem, start, budget, seed)`). The port and the built registry are in
  `application/ports.py` ([ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md)). Only the OR-Tools solver implements the port, and an import-linter contract keeps OR-Tools in its adapter.
- **PyVRP stays out of `optimizer`.** `src/backend/optimizer/tests/test_dependency_boundary.py` holds two
  tests. One fails if PyVRP is installed there, and the other if PyVRP is locked in its `uv.lock`.
  With `core`'s purity, shape, package, application, mapping and transaction rules and its module
  check,
  `optimizer`'s import-linter contracts and the ruff bans in its domain (lint steps in
  `just optimizer-check`), and the web app's folder and server-call rules below, they check the
  architecture on every change.
- **The web app's folders depend one way, and its features stay apart.** `src/` itself imports
  `features/`, which import `routes/`, then `components/`, then `lib/`, never back: an area parents
  its routes on the shell's `shellRoute`, and `src/routeTree.ts`, above both, gathers them. No
  feature imports another, nothing below `src/` imports the modules that assemble the app
  (`main`, `App`, `router`, `routeTree` and the rest), and only tests import `src/test/`.
  ESLint's `no-restricted-imports` in `src/frontend/web/eslint.config.js` checks every static
  import and re-export, type-only ones included, but not `import()` expressions, and
  `src/test/lint/importDirection.test.ts` pins each rule
  ([ADR-143](../ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md),
  [ADR-144](../ADRs/ADR-144-the-web-apps-features-stay-apart-and-its-lower-folders-never-import-upward.md)).
- **Only `@dispatchflow/api-client` talks to the server.** In every source file of the web app,
  ESLint refuses the globals `fetch`, `XMLHttpRequest`, `EventSource`, `WebSocket`, `Worker`,
  `SharedWorker`, `WebTransport`, `RTCPeerConnection` and `fetchLater`, and those names and
  `sendBeacon` read from any object, but in `src/lib/coreCalls.ts` and the tests, refuses an import
  of `fetchFromCore` but in `src/lib/coreClient.ts`, and refuses a `coreClient` call whose path
  isn't a string literal; `src/test/lint/fetchGlobal.test.ts` pins each, and a test fails on a source
  file the lint can't read. The lint is a review aid: `Reflect.get`, a computed name and `import()`
  are out of its reach. The content security policy's `connect-src`, which names only the app's own
  origin until GlitchTip has an address ([ADR-069](../ADRs/ADR-069-sign-in-and-transport-security.md)),
  is what limits where a request goes, under `vite preview` today and behind Caddy once deployed; the
  dev server sends no policy. In the package, `no-restricted-imports` and
  `no-import-type-side-effects` refuse a value from the generated file, allowing types, so nothing
  at run time needs it, and `generatedImports.test.ts` pins both. Typed ESLint's
  `switch-exhaustiveness-check` refuses a `switch` that misses a member of its union, in every
  package and the web app, and `src/test/lint/switchExhaustiveness.test.ts` pins it
  ([ADR-161](../ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md),
  [ADR-162](../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md)).
- **Flyway owns the schema.** `core` sets `spring.jpa.hibernate.ddl-auto=validate`, so Hibernate
  never changes it ([ADR-007](../ADRs/ADR-007-postgresql-with-flyway-migrations.md), superseded by
  [ADR-041](../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md),
  amended by [ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md), which replaces jOOQ with JPA). `just core-schema-draft` writes the DDL Hibernate
  would generate to `src/backend/core/target/schema-draft.sql`, as a draft for a migration, without a
  database connection: the jar's `schema-draft` command starts only the data source and JPA, as
  `migrate` starts only Flyway, so no use case or stand-in is built
  ([ADR-162](../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md)). At startup `validate` checks each mapped table and column against the
  migrations, which [data-model.md](data-model.md#migrations) lists. `ModuleSchemasIT` fails when a
  module of `ApplicationRules`' graph has no schema of its name, when a schema other than
  PostgreSQL's own, the test fixture's and `events` belongs to no module, and when Flyway has a
  migration pending or failed
  ([ADR-041](../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md)). `validate` reads no CHECK, so
  `EnumChecksIT` fails when a `*_known` CHECK and the enum its column stores list different values,
  when such a CHECK guards no enum column or isn't named for its table, when an enum column has
  none, or when any other CHECK, a partial index's condition or a default names a value the enum
  lacks, a column a foreign key ties to an enum column included
  ([ADR-180](../ADRs/ADR-180-a-test-holds-each-enum-check-to-its-enum-and-the-shared-lists-stay-copies.md),
  [ADR-183](../ADRs/ADR-183-the-audit-of-adr-180-to-182-tightens-the-hooks-the-title-check-the-secret-scan-and-the-schema-tests.md)).
  `PersonalColumnsIT` fails when a column marked `@PersonalColumn` isn't listed in the data
  inventory or a listed one isn't marked, when an attribute of a personal value type isn't marked,
  or when a column no entity maps isn't known; a personal plain `String` left unmarked is review's
  to catch ([ADR-181](../ADRs/ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md)). `V11` grants `app` what each
  adapter runs, and every later migration grants on the tables it creates
  ([ADR-127](../ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md),
  decision 8). `DatabaseRolesIT` fails on a table that grants `app` nothing or more than its rows,
  on a function open to every role, on a function `app` may execute other than the audit purge,
  and on a schema `app` may create in
  ([ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md),
  [ADR-146](../ADRs/ADR-146-the-jar-takes-only-options-but-for-its-command-and-the-roles-guards-cover-every-object-and-log.md)).
- **The core never migrates.** `application.properties` turns Flyway off, so the core, connected as
  `app`, owns no table and can change no schema. The image's `java -jar app.jar migrate` hands the
  run to `MigrateCommand`, whose context holds only the data source and Flyway, connected as
  `dispatchflow_owner` through the same `SPRING_DATASOURCE_*` keys and the core's pool settings, and
  exits non-zero when a migration fails. The jar refuses any other argument that isn't an option, so
  a misplaced or misspelt command can't start the whole core with the owner's credential. The tests
  and `just core-run` run Flyway in the core's JVM instead, on an owner pool of their own: the test
  classpath's `application-test.properties` turns it on for the tests, and
  `TestDispatchFlowApplication` for `just core-run`, never `application-dev.properties`, which the
  Compose core reads too
  ([ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md),
  [ADR-146](../ADRs/ADR-146-the-jar-takes-only-options-but-for-its-command-and-the-roles-guards-cover-every-object-and-log.md)).
- **Every error body is the contract's `Problem`.** `shared.adapter.in.web.Problems` builds each
  one, with `type` `about:blank`, a `code`, its `params` and the trace ID from the MDC, and never a
  `detail` ([ADR-140](../ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md), decision 5).
  A refused text or phone has `field` among its params, the request property that held it: the use
  case builds the value through `RuleViolation.buildOrRefuseField`, and the web app's
  `decideWhereProblemShows` puts the refusal on that field
  ([ADR-215](../ADRs/ADR-215-the-use-case-names-the-field-whose-text-or-phone-was-refused.md)).
  The body's `instance`, the request's path, is set by Spring, and by `Problems.setInstanceToRequestPath` for
  `ErrorEndpoint` (ADR-142, decision 5). The handlers run in `HandlerOrder`'s order: each module's
  own, `web`'s handler of the contract's breaks, which replaces Spring Boot's handler of Spring
  MVC's errors, the kernel's, and `UnexpectedErrorHandler` last, so a response never names the
  cause. Spring asks each handler for the thrown type and then for its causes, before it asks the
  next. So a module's exception that wraps a Spring MVC one reaches its module, and a `RuleViolation`
  that a converter wraps in a type mismatch answers 400, not the kernel's 422
  ([ADR-142](../ADRs/ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md), decision 4).
- **An error that no handler answers is still a `Problem`.** One that escapes every handler, or that
  a servlet filter raises, reaches `ErrorEndpoint`, which implements Spring Boot's `ErrorController`
  so that `BasicErrorController` backs off. It answers the status Tomcat dispatched, with a code
  from `WebCodes`; it logs a listed 5xx at ERROR, a listed 4xx at INFO with its status alone, and a
  status the contract doesn't list at ERROR, answered 500 (ADR-142, decision 5). Its ERROR lines,
  and `ContractErrorHandler`'s two for Spring's own 500 and for a status the contract doesn't list,
  carry the exception as a `ValueFreeException`, which keeps every type and stack frame of its
  chain and drops every message, since Spring MVC's messages quote what they failed on; Spring's
  own line for a response already committed is given it too
  ([ADR-170](../ADRs/ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md)).
  `ErrorEndpoint`'s `instance` is the failed request's raw path, quoted by `Problems.setInstanceToRequestPath` where
  `java.net.URI` would refuse it.
  `TraceIdFilter` catches an exception that escapes every handler, on a request or async dispatch,
  and asks Tomcat for the error dispatch with `sendError(500)`, the exception in
  `jakarta.servlet.error.exception`, so Tomcat logs no line of its own without the trace ID.
  Tomcat's own refusals keep the quiet answer Tomcat gives them: an `InvalidParameterException` asks
  for its error code and a `BadRequestException` for 400, with no exception attached, so
  `ErrorEndpoint` logs the 4xx at INFO with its status alone and no parameter's value. Once the
  response is committed, the exception escapes as before, and Tomcat cuts the connection; once
  Tomcat allows no more I/O on the connection, it runs no error dispatch, and the exception goes
  unlogged. On a request dispatch, the filter first parses the path as Spring will, and asks Tomcat
  for a 400 for a path Spring can't parse, which only a malformed escape in a path parameter is,
  since Tomcat passes that undecoded: Spring parses the path outside its exception handling.
  `ErrorEndpoint` answers that 400 for the whole request and logs it at INFO. Every answer of
  `ErrorEndpoint` carries `Content-Disposition: inline;filename=f.txt`, the value Spring's
  reflected-file-download check sets itself, so that check never decodes the failed request's path
  parameters, which it would throw on. A path Tomcat itself can't parse, with a `[`, a `]`, a `{` or
  a malformed escape outside a path parameter, gets Tomcat's own 400 page before any filter runs: a
  connector-level refusal, which ADR-142 accepts, so no `Problem` answers it.
- **A 400 lists at most 100 of its failing items,** in the body and in its log line, which also
  carries the total. A 422 lists every refusal, which the domain bounds (ADR-142, decision 3). The
  log line writes an unknown or repeated key as `a key within` the object holding it, since the
  client typed that key; the body keeps the whole pointer
  ([ADR-165](../ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md)).
- **Every read of a body has a cap.** `BodySizeLimit` caps what a converter reads at 1 MiB, Tomcat's
  form cap a form POST's parameters, and a multipart body has its own, 5 MB per file and 6 MB per
  request, staged in memory below 5 MB (`application.properties`, NFR-37, ADR-086). No handler takes a streaming parameter, which
  `ApplicationRules` rule 16 checks, and `application.properties` turns Spring's form-content filter
  off, which would read a PUT, PATCH or DELETE form body whole before the request is routed
  (ADR-142, decision 6). A form POST's parameters, which Spring reads for a handler before any
  converter, and which a filter could read too, have Tomcat's own cap,
  `server.tomcat.max-http-form-post-size`, of 1 MiB. Tomcat refuses one over it, or a parameter it
  can't decode, with an `InvalidParameterException`. Thrown while Spring MVC resolves a handler's
  arguments, `ContractErrorHandler` answers it, 413 or 400; thrown in a filter, `TraceIdFilter` asks
  Tomcat for its status, and `ErrorEndpoint` answers it.
- **A call that lost a race runs again.** `CallWrapper`'s handler adapter invokes each handler
  through `CallRetry`, with the arguments Spring already read and validated. A save's `StaleVersion`
  on a call that sent no version, and a failed lock wait on any call, matched on the type thrown,
  run up to 3 more times, each in new transactions, while no read-write transaction of the try has
  committed, which `CommitWatch` hears from the transaction manager; a read-only commit doesn't
  count. Then 503. A `StaleVersion` on a call that sent `If-Match` or `If-None-Match` answers 412,
  and one that compared a body's version 409, at once (ADR-140, decision 6). A race after a
  read-write commit answers 500 `UNEXPECTED_ERROR` and is neither retried nor audited, because the
  change is stored and a 503 would invite a duplicate
  ([ADR-142](../ADRs/ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md),
  decisions 1 and 2). `CallRetry` writes the refused audit record of a 412, 409 or 503 of a call that may change
  something, naming the
  record whose version moved through the name table beside it
  ([ADR-162](../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md)),
  `AccessInterceptor` that of a changing call's 401, and `ContractErrorHandler` that of a signed-in
  changing call it refuses before the handler starts, each through the injected `AuditLog` once
  every transaction of the call has ended
  ([ADR-149](../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md)).
- **Every log line is JSON, in the same fields in both services.**
  - The core's console writes Elastic Common Schema, with the MDC. Every line of a request carries
    its `traceId`, and every line of a signed-in call after the access interceptor carries its
    `accountId` and `sessionId` too (ADR-140, decision 8).
  - `LogScrubber` masks every member whose name is on its list or ends in a personal stem, from a
    key-value pair or the MDC alike, in every structured format, and writes a NaN or an infinity
    as text. It sees only JSON, so a console or a file set back to text goes around it ([ADR-165](../ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md)).
  - A Spring MVC exception on `ContractErrorHandler`'s or `ErrorEndpoint`'s ERROR line is its
    `ValueFreeException`, so that line's `error.type` is the stand-in's class, `error.message`
    the original's class name, and its `exception` key the original's simple name; Spring's own
    line for a response already committed carries no exception, and names the stand-in's class and
    the original's in its text
    ([ADR-170](../ADRs/ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md)).
    Spring's default resolver is held at ERROR, and `org.springframework.web` at INFO, since each
    writes such an exception whole, and the latter bodies at DEBUG. Spring's handler of static
    files is held at ERROR, since it writes a path it refuses at WARN, and Tomcat's cookie parser
    and its request parser at WARN, since each quotes the request at INFO before any filter runs,
    and the rest of Tomcat at INFO, since below it Tomcat writes what a request carries
    ([ADR-171](../ADRs/ADR-171-tomcats-and-springs-lines-that-quote-a-request-are-held-off-by-tested-levels.md));
    `DispatchFlowApplicationIT` reads every one of these levels, and `WebOverTomcatIT` shows that a
    malformed cookie and a path naming `META-INF` are quoted by no line.
  - The optimizer writes the same fields through structlog, uvicorn's lines included, and Python's
    warnings as lines naming their category and place, never their text. `DISPATCHFLOW_LOG_LEVEL`
    sets every logger's level. A line that can't be written as JSON is replaced by one that holds
    no field's value, and a handler reports a line it can't write the same way on stderr
    ([ADR-165](../ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md)).
    `adapters/inbound/logs.py` sets that up when `create_app()` runs, from the settings that
    `adapters/inbound/http/settings.py` reads. It imports neither FastAPI nor Pydantic, so the
    solver worker can use it too, and an import-linter contract keeps the worker out of `http`.
  - Neither service's application layer logs: adapters log from a use case's outcome or error.
  - Only `just core-run` and `just optimizer-run` write text to the console. They also write the
    JSON to `logs/core.log` and `logs/optimizer.log`. Under `--reload`, the reloader's own few
    lines stay uvicorn's text ([ADR-164](../ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md)).

## Target design

The code does not follow this yet. The decided design is the domain document, the tech stack and
the ADRs:

- [Domain layer design §1](domain_layer/domain_layer_design.md#1-subdomains-and-bounded-contexts)
  and [§2](domain_layer/domain_layer_design.md#2-context-map): the bounded contexts and the
  module graph.
- [Tech stack](tech_stack.md): the tools, and what each beat.
- [ADR index](../ADRs/README.md): the layout is
  [ADR-123](../ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md)'s (the grouped tree and three renames), in the tree;
  [ADR-038](../ADRs/ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md) (`mise`; the core
  already runs its Java 25),
  [ADR-040](../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md) (a
  Spring Modulith monolith, one module per context) and
  [ADR-041](../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md) (a
  schema per module, with its persistence amended to JPA by [ADR-126](../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md)) give the target shape. Of that shape, Java 25, Spring Modulith's module check and event
  registry ([ADR-166](../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md)), every module's schema, tables and
  persistence adapters, and the two database roles and the `migrate` step
  ([ADR-145](../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md)),
  and `mise` ([ADR-182](../ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md)) are in the tree. ADR-039 and ADR-042 to ADR-047 record the other tooling, contract, solver-port, token
  and image decisions, and ADR-048 onward the rest.
- [Roadmap](../roadmap.md#2-milestones): the milestones and dates.

The hosting is in [ADR-078](../ADRs/ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md)
and [tech stack §15](tech_stack.md#15-infrastructure-and-operations). Beyond what the design and
the ADRs decide, the schema is written down by the migrations that build it, and
[data-model.md](data-model.md) describes it as built.

This file is rewritten as each milestone of the [roadmap](../roadmap.md#2-milestones) lands.
