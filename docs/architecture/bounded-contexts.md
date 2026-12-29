# DispatchFlow — Bounded contexts

Each of the core's eight bounded contexts has its domain built in code, ahead of its milestone. Each
also has an `application` package, declared and not built, with every body that would do work
throwing ([ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md)), but for Audit's audit log and refusal helper, Planning's `OpenPlan`, `RequestSolve`, `ApplySolveResult`, `RecordSolveFailure`, the planning screen's reads in `PlanQueries`, `SolveQueries` and `RouteQueries`, and the daily half of `RunSolveJob` and `SolveRequestAssembler`, Access's `AccountsService`, `SeedAccounts` and `CompanyService`, and Customers & Orders' `PlaceCustomerLocation`, `ServiceAreaCheckService`, `PreviewOrderImport`, `ConfirmOrderImport`, `DiscardOrderImport`, `ExpireImportPreviews`, `RegisterCustomer`, `PlaceOrder`, `GeocodeCustomers`, `ImportQueries`' preview and its read of an import, `CustomerQueries`' search, flagged customers and geocoding backlog, `OrderQueries`' `ofDate`, a date's order list, and `search`, a page of every order, and `OrdersForDateService`'s `uncancelledOn`, the solve's read of a date's orders, and Fleet's `AddDepot`, `ChangeDepot`, `ChangeDepotHours`, `AddVehicle`, `ChangeVehicle`, `RegisterDriver`, `ChangeDriverDetails` and `FleetQueries`, which are built and wired ([ADR-149](../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md),
[ADR-150](../ADRs/ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md)), and a persistence adapter under `adapter/out/persistence/` that stores its aggregates and
that nothing calls yet, but for Audit's, which the audit log appends through, Planning's plan, solve-job and settings repositories, which those use cases call, its `JpaPlanningViews`, which the planning screen's reads call, and its `JpaStoredMatrices`, which the daily solve reads and writes, Access's account and company-profile repositories, which its three read or write, and Orders' customer repository, which `PlaceCustomerLocationChange`, `RegisterCustomerChange`, `GeocodeCustomersChange` and `PlaceOrderChange` call, its geocoding outbox, which `RegisterCustomerChange` writes to and `GeocodeCustomersChange` claims from, its order repository, which `PlaceOrderChange` reads a date's capacity under its lock from and adds to, with the import-batch, customer and order repositories `PreviewOrderImport` reads and `ConfirmOrderImportChange`, `DiscardOrderImportChange` and `ExpireImportPreviewsChange` change, the `OrdersViews` read adapter `JpaOrdersViews`, which `CustomerQueries`' search, flagged customers and geocoding backlog, `OrderQueries`' `ofDate` and `search`, `ImportQueries`' reads of an import and `OrdersForDateService`'s `uncancelledOn` read, and Fleet's register, which `AddDepotChange`, `ChangeDepotChange`, `ChangeDepotHoursChange`, `AddVehicleChange` and `ChangeVehicleChange` change, and its driver repository, which `RegisterDriverChange` and `ChangeDriverDetailsChange` call, both of which `FleetQueries` reads through `JpaFleetViews` ([ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md), [ADR-178](../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md)). A module's other
`adapter/` packages are declared, empty, but for Access's `in/job` (`SeedAccountsAtStartup`), Planning's `in/job` (`SolveLaneWorkers`), `in/listen` (`ApplySolveResultListener`, `RecordSolveFailureListener`), `in/web` (`PlanController`, `SolveJobController` and `RouteController`, their mappers and `PlanningErrorHandler`), `out/config` (`BoundSolveConfiguration`), `out/optimizer` (`OptimizerRouteOptimizer`), `out/osrm` (`OsrmTravelTimes`, `OsrmRouteShapes`), `out/random` (`RandomSeeds`) and `out/sse` (`LiveUpdatesStandIn`), Orders' `in/web` (`CustomerController`, `OrderController` and `OrderImportController`, with their mappers and `OrdersErrorHandler`), `in/job` (`GeocodeCustomersSchedule`), `in/schedule` (`ExpireImportPreviewsSchedule`), `out/osrm` (`OsrmRoadSnap`, `RoadSnapConnection`) and `out/roaddata` (`BoundaryFileServiceAreas`), and Fleet's `in/web` (`FleetDepotController`, `FleetVehicleController`, `FleetDriverController`, `FleetRegisterController`) and `out/persistence` (`JpaFleetViews`) ([ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md)). `src/backend/core/src/main/java/com/dispatchflow/`
holds a module for each: `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning` and
`reporting`, each with a `domain`, an `application` and an `adapter` package, and an `events` package except
`audit` and `reporting`, which raise no event. It also holds the application entry point, a `web` package for
application-wide web concerns, and the shared kernel `shared`, which every context uses
([code-structure.md](code-structure.md#srcbackendcore)). The ninth context, Optimization, is the
optimizer's `domain` package ([optimization-engine.md](optimization-engine.md)).

A module's domain splits into one package per aggregate over a root that holds its error and what
several packages use, then into concept packages, once a package passes 20 files and a group of 4
can move ([ADR-118](../ADRs/ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md),
[ADR-125](../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md)).
Planning's `plan` holds 35 files and stays one package, because package-private factories bind its
three aggregates ([ADR-177](../ADRs/ADR-177-the-plan-package-stays-whole-past-30-files-because-the-language-binds-its-aggregates.md)).
Planning has the root and `plan`, `solution`, `drop`, `basis`, `revision`, `reconciliation` and
`settings`; Live Operations `delivery`, `outcome`, `proof`, `alert` and `routerun`; Recipient
Messaging `message`, `rating` and `settings`; Access `account`, `session` and `companyprofile`;
Fleet `register`, `roster` and `driver`; Reporting `baseline`. Customers & Orders and Audit, the
kernel's domain types and every `api`, `spi` and `events` package stay flat.
`shared/application/` is a package of its own, beside the kernel's domain types
([ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)).

The decided design is in the
[domain layer design](domain_layer/domain_layer_design.md): the contexts in
[§1](domain_layer/domain_layer_design.md#1-subdomains-and-bounded-contexts) and the context map
and module graph in [§2](domain_layer/domain_layer_design.md#2-context-map). The module shape and
its checks are in
[ADR-040](../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md), and
the layout inside a module is in [tech stack §4](tech_stack.md#4-repository-layout) and
[domain layer design §13](domain_layer/domain_layer_design.md#13-inside-each-module-hexagon).

This file will describe the contexts as built once their application layers are built and their
other adapters exist.
[ADR-120](../ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md)
holds the conventions the application layers follow (the `Actor` and the `CallContext`,
`shared/application`, query ports), not what each module declares: each package lists that itself.

[The domain layer visual guide](domain_layer/domain_layer_visual_guide.md) draws every context as
built: its aggregates, packages, lifecycles and events, with a reading path through the code and tests.
