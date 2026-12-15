# ADR-166: Spring Modulith verifies the modules through named interfaces, and a kernel job retries the event registry

- **Status:** Accepted; amended by ADR-168
- **Date:** 2026-12-02

## Context

[ADR-040] made the core a Spring Modulith application whose modules `ApplicationModules.verify()`
checks in CI, and [ADR-064] put every event through Modulith's JDBC event publication registry, with
republication at restart, a 2-minute staleness limit, resubmission every minute at most 5 times, and
a 7-day retention of completed publications. #145 adds Modulith to the build. Until now only ArchUnit
held the modules apart, and it holds only the application layer to another module's `api`, `spi`
and `events`: an adapter that imported another module's internals passed every rule.

Several decisions waited for this step:

- [ADR-120] decision 2 exposes `shared.application` "as a named interface", and its *Revisit when*
  asks what happens if `verify()` can't.
- [ADR-125] decision 4 keeps the kernel flat "until M0 decides how Spring Modulith exposes
  `shared`", and [ADR-118]'s *Revisit when* waits on the same answer.
- [ADR-126] leaves open how a module's adapters reach `shared.adapter.out.persistence`.
- [ADR-140] decision 1 lists the kernel packages the modules and `web` touch, and leaves to #145
  whether one named interface covers its subpackages.

Spring Modulith 2.1.3, read from its source and its jars:

- Each direct subpackage of `DispatchFlowApplication`'s package is a module: the eight modules of
  DL §2.1, `shared` and `web`. A type in the root package belongs to none, and a dependency on it is
  not checked. `ApplicationModules.of` reads no test class, so `archfixture` stays unseen.
- A module exposes the public types of its base package, its unnamed interface. A package-level
  `@NamedInterface` exposes its own package and none of its subpackages, and annotating the base
  package takes its types out of the unnamed interface.
- `@ApplicationModule(allowedDependencies = …)` refuses any module it doesn't list. `"m"` allows
  `m`'s base package, `"m :: x"` one named interface, and `"m :: *"` every named one but not the base
  package. An unknown module or interface name throws.
- `spring-modulith-starter-jdbc` brings `spring-modulith-moments`, whose auto-configuration carries
  `@EnableScheduling`. The core turns scheduling on only behind `dispatchflow.scheduling.enabled`
  ([ADR-140] decision 10), which the integration tests set false.
- Every `@TransactionalEventListener` bound to the commit gets a stored publication, and a proxy.
- The registry's table name is fixed, `event_publication`; its schema is a setting. The JDBC
  schema initialization would create the table as `app`.
- There is no built-in "resubmit every minute, at most 5 times" (Modulith issue #1439). A stored
  publication counts its attempts from 1, one more for each resubmission.
  `FailedEventPublications.resubmit` reads the oldest window of failed rows before it applies its
  filter (issue #1906), so publications left past the limit would hold the window.
  `IncompleteEventPublications.resubmitIncompletePublications(Predicate)` reads every incomplete
  publication and filters each one.
- Republication at restart (`republish-outstanding-events-on-restart`) resubmits every incomplete
  publication, whatever its attempts, but for one still marked resubmitted, which it skips.

## Decision

Decided on 2 December 2026.

1. **Spring Modulith 2.1.3 joins the core,** pinned through its BOM: `spring-modulith-api` and
   `spring-modulith-events-api` for the code, `spring-modulith-starter-jdbc` for the registry, and
   `spring-modulith-starter-test` for the tests. The starter leaves out `spring-modulith-moments`,
   which would turn scheduling on past the core's gate, and `spring-modulith-apt`, an annotation
   processor this build doesn't run. ArchUnit stays at 1.5.1, the version Modulith 2.2 runs on, as
   a test dependency, so it stays out of the jar.
2. **`ModularityTest` runs `verify()`** in a plain unit test, with no Spring context: no cycle
   between modules, and no module using another's internals, whether from its application layer or
   an adapter.
3. **Each module's contract is three named interfaces:** `application.api` is `api`,
   `application.spi` is `spi`, and `events` is `events`, each on its package's `package-info`. So
   each of those packages stays flat, as [ADR-125] decision 4 already has it: a subpackage would be
   internal.
4. **Each module lists what it may use** on its root's `package-info`: `"shared"` and
   `"shared :: *"`, then, for each module DL §2.1's arrows give it, that module's `api` and `events`
   where they exist, and its `spi` only along a dashed arrow (`SPI_IMPLEMENTERS`). Reporting lists
   only its sources' `events`, and Access's and Audit's `api`. `web` lists every module's `api` and
   `events` and the kernel, and no module lists `web`. `shared` lists nothing.
   `ModularityTest` derives every list from `ApplicationRules`' `MODULE_GRAPH`, `SPI_IMPLEMENTERS`
   and `REPORTING_SOURCES`, and fails when an annotation drifts from them. ArchUnit keeps the rules
   Modulith can't state, such as rule 1's layers and Reporting's narrowed use of Access's `api`.
5. **The kernel exposes its packages by named interfaces,** as [ADR-120] decision 2 decided:
   `application`, `adapter.in.web`, `adapter.in.web.api`, `adapter.in.web.model`,
   `adapter.out.persistence`, `adapter.out.sse`, `adapter.out.clock` and `adapter.out.optimizer`,
   [ADR-140] decision 1's list. Its root carries `@ApplicationModule(allowedDependencies = {})` and no
   named interface, so its types stay its unnamed interface. `adapter.out.persistence.id` and
   `adapter.out.uuid` stay internal: Spring wires them, and no module imports them. A module's
   adapters reach `adapter.out.persistence` through its named interface, which answers [ADR-126].
6. **The generated `api` and `model` packages get hand-written `package-info` files,** carrying
   `@NullMarked` and `@NamedInterface`, and the generator writes no supporting file. This amends
   [ADR-160] decision 2, and is [ADR-140] decision 1's first fallback, with the generator's
   supporting files turned off (`generateSupportingFiles`) rather than skipped through an
   `.openapi-generator-ignore`, which would be one file more for the same result. [ADR-160] rejected hand files
   in a generated package because they go stale: a missing one now fails `ApplicationRules` rule 5,
   which wants every package `@NullMarked`, and `verify()`, which then finds the controllers using
   internals. The optimizer's client, once generated below `adapter.out.optimizer` ([ADR-140]
   decision 1), takes the same: a hand-written `package-info` and a named interface for each
   generated package its adapters use.
7. **The kernel stays flat.** Modulith would allow a split: a kernel subpackage with a named
   interface of its own, such as `shared.id` for the 14 typed IDs, is already open to every module
   through `"shared :: *"`. But the IDs alone would change the imports of 415 files ([ADR-125]'s
   count), every module uses the whole kernel by design ([ADR-097]), so a split draws no boundary,
   and each new package would need `DomainPurityRules` rule 1 widened, which today allows a named
   interface only on `shared.application`. So [ADR-125] decision 4's "until M0 decides" ends here
   with the kernel's root and `shared.application` kept flat, which amends [ADR-125] and answers
   [ADR-118]'s *Revisit when*. [ADR-118]'s 50-file trigger still reopens it.
8. **The registry lives in a schema of its own, `events`.** `V13__event_publication.sql` creates it
   and copies Modulith's V2 PostgreSQL table and indexes, without `IF NOT EXISTS`, and the JDBC
   schema initialization is off ([ADR-126] decision 13). A test compares V13 with the schema the
   pinned starter ships, so a Modulith version that changes it fails the build. One constraint is
   ours: `event_type` must name one of the core's classes, because the registry deserializes a
   stored event into the class that column names. `app` gets `USAGE` on the schema and
   `SELECT`, `INSERT`, `UPDATE` and `DELETE` on the table: what the registry runs in its default
   completion mode, `update`, and what the purge runs. No sequence is involved: Modulith supplies
   each ID.
9. **[ADR-064]'s retries and retention:**
   - Republication at restart is Modulith's own setting, and covers every incomplete publication,
     those past the limit included. A restart is usually a deploy, which may carry the failing
     listener's fix. It skips one left mid-resubmission, which the staleness limit then marks
     failed, and which the job resubmits only if it has a resubmission left.
   - The staleness limit is 2 minutes for a publication still published, processing or
     resubmitted. Modulith's monitor then marks it failed.
   - `shared.adapter.in.schedule.EventPublicationRetries` resubmits every minute each failed
     publication with at most 5 attempts, so each is resubmitted at most 5 times, through
     `IncompleteEventPublications`. Every hour it deletes the completed publications older than 7
     days. Both run behind `SchedulingConfiguration`'s gate, so the integration tests call them.
   - The kernel declares `adapter/in/schedule` for it, which extends [ADR-130].
   - The registry stores each publication with its listener's ID and its event's class name. So
     every registry listener names a stable `id` of its own (`TransactionRules` rule 11), and renaming an
     event class or changing a listener's ID ships a migration that rewrites the incomplete rows.
   - Modulith's INFO line for a failing listener repeats what Spring's handler of an uncaught
     `@Async` exception already logs at ERROR, with the exception's message in text the scrubber
     can't read, so its logger is pinned to WARN. The pin drops a duplicate, not the message:
     keeping personal values out of an exception's message stays the logging rule.
   - All of this assumes one core instance, as [ADR-064] does.
10. **Tests:**
    - `RecordedEvents`, the test configuration's listener bound to the commit, is now a registry
      listener: each persistence test's events are stored and completed, so those tests also prove
      that every event they publish serializes.
    - An event test is an `*IT` under `@IntegrationTest`, which carries `@EnableScenarios`, so it
      takes a `Scenario`. `@ApplicationModuleTest` is not used for now: each module slice would
      start a context and a PostgreSQL container of its own. This sets aside [ADR-040]'s *Easy*
      that each module can be booted alone in a test, which amends [ADR-040].

## Consequences

- **Easy:**
  - An adapter that reaches into another module, or a cycle through `web` or the kernel, fails
    `just core-check`.
  - The module graph lives in one place, and the annotations follow it or the build fails.
  - #204's listeners get a registry that keeps an event committed with its change until the
    listener completes, retried and purged.
  - An event test waits through `Scenario` in the shared context.
- **Hard:**
  - A new contract package, or a new kernel package a module needs, takes its `@NamedInterface`
    and, for a new arrow, an entry in `MODULE_GRAPH`.
  - A publication that fails 5 resubmissions waits for the next restart, and its alert is a pilot
    item (TS §16's *Alerts*).
  - Every event the tests publish must serialize, so an event type that Jackson can't write fails
    the persistence tests that raise it.
  - Modulith's staleness monitor writes three INFO lines a minute saying it found nothing. Its
    logger also writes the state changes, a publication marked failed and the publications left at
    shutdown, so it stays at INFO until the pilot's log volume says otherwise.
  - A delivery that waits in the 4-thread queue ([ADR-140] decision 10) longer than 2 minutes is
    marked stale and resubmitted while the first delivery may still run. Listeners are idempotent
    ([ADR-064]), and the limit must stay above the worst queue wait.
- **Cost:** the registry's table and one kernel job; two hand-written `package-info` files in the
  generated packages; Modulith's jars in the image.
- **Risk:**
  - Modulith 2.1.3 is built and tested against ArchUnit 1.4.2 and Spring Boot 4.1.3, not the core's
    1.5.1 and 4.1.2. `ModularityTest` and the integration tests fail first if that matters.
  - `spring-modulith-core` reaches the jar while ArchUnit, which it uses, stays a test dependency.
    Nothing at runtime calls it today. A runtime module added later, such as
    `spring-modulith-runtime` or its observability, would pass every test and fail the packaged
    core at startup; the live stack check (`just infra-check`) starts that jar.
  - A renamed event class or listener ID that ships without its migration strands its incomplete
    publications; rule 11 catches a missing ID, not a changed one, so review catches a rename.

## Alternatives considered

- **`shared` as an open module.** Rejected: every kernel subpackage would be open to every module
  unchecked, open modules are left out of cycle detection, and it would amend [ADR-120] decision 2.
- **The registry's table in `public`,** beside Flyway's history. Rejected: `public` belongs to the
  superuser, and a schema of its own takes its grants from the same migration that makes it.
- **`FailedEventPublications.resubmit` with a filter.** Rejected: publications left past the limit
  stay in the window it reads first, and would starve newer ones (issue #1906).
- **Capping republication at restart too,** with a startup job of our own. Rejected: a fix deployed
  for a failing listener would then never see the events it failed on, and [ADR-133] would need a
  kernel `job` adapter for it.
- **`registry-trigger-annotation` set to `@ApplicationModuleListener`,** so that only module
  listeners are stored. Rejected: `TransactionRules` rule 1 keeps that annotation out of the
  adapters, whose listeners are `@Async @TransactionalEventListener`, so their events would go
  unstored.
- **Completion mode `delete` or `archive`.** Rejected: `delete` loses the 7 days [ADR-064] keeps,
  and `archive` adds a second table for the same answer.
- **`@ApplicationModuleTest` for event tests.** Rejected for now, as decision 10 says.
- **Splitting the kernel into named-interface subpackages,** the typed IDs into `shared.id` first.
  Rejected: 415 files change their imports, and no boundary is gained, as decision 7 says.
- **Named interfaces alone, with ArchUnit keeping the direction,** and no `allowedDependencies`.
  Rejected: ArchUnit holds only the application layer to another module's contract, while the
  lists also hold an adapter to the `spi` its module implements and Reporting's adapters to its
  sources' `events`.
- **Keeping `spring-modulith-apt`.** Rejected for now: it only feeds the documenter's module
  canvases with Javadoc, and nothing generates them yet.
- **ArchUnit at 1.4.2,** Modulith 2.1's own version. Rejected: it would roll the core's rules back a
  release while Modulith 2.2 already runs on 1.5.1.

## Revisit when

- Spring Boot moves to 4.2. Move to Modulith 2.2, and check whether its
  `spring.modulith.events.resubmission.abandon-after-attempts` can replace the retry job.
- A second core instance is planned: republication at restart is safe with one ([ADR-064]).
- A load test ([NFR-10]) shows a listener waiting more than a minute in the queue.
- The module documentation is generated in CI (TS §19): bring back `spring-modulith-apt` if its
  canvases need the Javadoc.
- Modulith fixes issue #1906 or #1439.
- The kernel passes 50 files ([ADR-118]).
- A module must be shown to start without the others, or the shared integration context's run
  passes 10 minutes: weigh `@ApplicationModuleTest` with one container shared across contexts.
- `verify()` passes while a boundary breach reaches review ([ADR-040]).

[ADR-040]: ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md
[ADR-064]: ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-097]: ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md
[ADR-118]: ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-130]: ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-133]: ADR-133-a-startup-step-is-a-job-and-access-declares-one.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-160]: ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[NFR-10]: ../requirements/requirements.md#nfr-10
