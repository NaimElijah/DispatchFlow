# Core

The REST API of both clients (`contracts/client-api/v1`), the system of record, and the optimizer's
only client (`contracts/optimization-api/v1`): Java 25, Spring Boot 4.1, JPA, Flyway and Maven.

## Layout

- `web/`, beside the modules, sits above them: used by none, using only their `api` and `events`
  (`ApplicationRules` 2, 11 and 13, [ADR-140]).
- `shared/` is the shared kernel ([ADR-097], [ADR-106], [ADR-111]): add no type holding one
  context's rule. `shared/application/`, the ports every module uses ([ADR-120]), keeps the
  kernel's purity rules (no Spring) but has `@NamedInterface` on its `package-info` ([ADR-121]).
  `shared/adapter/` holds the kernel's adapters, outside its purity rules and used by no
  application class ([ADR-126], [ADR-130]).
- A module's `adapter/out/<name>` is named for the outside system or its job (`osrm`, `geocoding`),
  else `persistence`, or, calling nothing outside the process, the technology it wraps (`crypto`,
  `random`). Providers behind one port share one adapter, a subpackage each: `ApplicationRules` 9
  keeps adapters apart (ADR-173 decision 8).
- Package size ([ADR-125], amending ADR-118): the 20-file threshold counts Java files, not
  `package-info.java`. A domain splits by aggregate under a root `domain/` of its error and shared
  values, then by concept; an application package likewise (`service/plan/edit`). Never widen
  production visibility or add a cycle to split: what the language binds (package-private access, a
  sealed hierarchy) or a cycle holds stays together. The kernel's domain types and every `api`,
  `spi` and `events` package stay flat; new packages are `@NullMarked`. `DomainPackageRules` and
  `ApplicationRules` check cycles, root imports, `@NullMarked` and flatness.
- Read `src/test/CLAUDE.md` before writing a test: it holds the test rules.

## Rules

- `domain`, `events` and `shared` stay pure ([DL §3.9], [ADR-097]). `DomainPurityRules` (test
  `architecture/domain/`) has the full lists and fails the build. What goes against Java's defaults:
  - A module's domain imports only the JDK, the kernel, its own domain and `events`, JSpecify,
    libphonenumber and JTS; the kernel only the JDK, JSpecify and libphonenumber; an `events`
    package only the JDK, JSpecify, the kernel and itself. A domain and the kernel also carry
    [ADR-126]'s persistence annotations, nothing else of JPA. Modulith's go on `package-info` only.
  - They never read the clock (`now()`, `Clock`, `Date`, `System.currentTimeMillis()`,
    `Thread.sleep`) nor call `UUID.randomUUID()`: factories take new IDs, a `FreshIds` for many.
  - They use no randomness, I/O, logging, reflection, threads, system properties, resources or
    default locale: a case change or a formatter takes a `Locale`, and `formatted` is never used.
  - They never create an `IllegalArgumentException` or an `IllegalStateException`, or a subclass of
    either. They throw a `RuleViolation` with the module's named error, or `StoredStateInvalid`.
  - Only persistence adapters call `readUnderLock`, and only Planning's optimizer adapter makes
    `ValidationReport` or `Evaluation` ([DL §13]).
- `DomainShapeRules` checks the shape. What goes against Java's defaults:
  - The constructors of an aggregate root (bar Hibernate's protected no-argument one), a locked
    snapshot, `ValidationReport`, `Evaluation` and `ValidatedSolution` are private; a root's
    constructors are called only from within it, and no class extends a root ([ADR-126]). Every
    interface that extends `DomainError` is sealed, and no error declares its own `code()`.
  - Error fields become a response's `params` ([ADR-043]), so they never hold text, an `Object`, an
    array or anything personal ([ADR-106]).
  - Every personal value implements `PersonalData`, which review checks, not a test. Each concrete
    `PersonalData` type declares its own redacting `toString()`, never a record's implicit one.
  - An event's fields come from a closed list (`EVENT_KERNEL_TYPES` and the rule beside it), never
    boxed and never a `PersonalData` value.
- `ApplicationRules` ([ADR-119], [ADR-120]) numbers its rules in its methods' Javadoc, with a
  fixture under `archfixture/zeta/` for each. What goes against the defaults:
  - The application layer imports only the JDK, JSpecify, the kernel, its own module's `domain`,
    `events` and `application`, other modules' `api` and `events`, and their `spi` as rules 1 and
    23 allow. No `adapter`, libphonenumber or JTS, and from Spring only `@Transactional`.
  - Modules depend only along [DL §2.1]'s arrows. No `api` or `spi` type uses a domain type.
  - An `api` interface `X` has one `XService` in its module's `application.service`; an `spi` one
    has one in the module its dashed arrow names (`SPI_IMPLEMENTERS`, `SPI_IMPLEMENTATION_NAMES`).
  - No cycle between a module's application packages. No domain, `events` or kernel-root class
    imports `shared.application`. Reporting uses `liveops`, `planning` and `orders` only through
    their `events`, and Access's `api` only through `Actor`, `ActorRole` and `CurrentActor`
    (`REPORTING_NARROWED_APIS`, [ADR-121], [ADR-140]).
- Error codes and event names are unique across modules (the allow-listed codes mean the same
  thing), and every error has a refusal test: `ErrorCodeUniquenessTest`, `EventNameUniquenessTest`
  and `ErrorRefusalTestsTest`. An adapter package missing from `DECLARED_ADAPTERS` fails
  `ApplicationTest`.
- A value rebuilt from storage goes through `StoredStateInvalid.whileRestoring`, and a stored phone
  number through `PhoneNumber.ofStored`. So a damaged or since-refused value is an incident, never a
  user-facing refusal. No test checks this; review does.
- A controller in `adapter/in/web` implements its module's generated `<Tag>Api`, one each
  (`ApplicationRules` 22), and builds only values the contract fully checks: one only the domain can
  refuse goes plain to the use case, which builds it in its `Refusals` attempt (ADR-160), a text or
  phone in `RuleViolation.inField` with its property's name (ADR-215). It passes `CurrentActor`'s
  `Actor` or `CurrentCall`'s `CallContext` (`ApplicationRules` 14, 17, 18, 21; tests use
  `TestActors`). `just core-gen` writes these and the optimizer client to `target/`. Changing use
  cases call their port's `save` or `add`, which publish events; fakes call `SaveEvents.publish`.
- No handler takes a streaming parameter (`ApplicationRules` 16). A module's handler builds its body
  with `shared.adapter.in.web.Problems` and takes `@Order(HandlerOrder.MODULE)` (ADR-142).
- Another module is reached only through its `api`, `spi` and `events` packages ([DL §2.3]):
  `verify()` (`ModularityTest`) enforces it, a new one or a kernel package takes a `@NamedInterface`
  ([ADR-166]), `ApplicationRules` 23 holds an `spi` to its arrows, and 9 to 12 keep adapters apart
  and shared ones off modules ([ADR-130]). A module owns its schema; no SQL reads another's.
- An unbuilt body here throws `UnsupportedOperationException("To Be Implemented.")`. Building one
  adds the use case and its `Change` to its `<Module>Configuration`'s `@Import` (no `@Bean`:
  `ApplicationRules` 15) and deletes the tag; its adapter is a `@Component` the scan finds.
- A use case follows [TS §6.2], [ADR-063], [ADR-064] and [ADR-129]:
  - A use case is one class, or two when a `<UseCase>Change` holds its transaction, as one that can
    refuse must: it changes one aggregate after its outside calls, records success in that
    transaction, and its refusal through `Refusals`, naming its records (ADR-149, ADR-150).
  - `TransactionRules` checks where transactions start and audit records are written, and that
    none is `final`. Review checks `readOnly` (no change, a `Change`'s reads) and each refusal's
    record: a race's is the wrapper's, unless the use case answers the race itself.
  - `@Retryable` and `@ConcurrencyLimit` sit on the adapter that makes the outside call, where a
    retry is safe. A listener is `@Async` and idempotent, each retry a fresh transaction, and names
    its own stable `id` for the registry (`TransactionRules` 11). Renaming an event class or an
    `id`, or changing an event's serialized fields or constructor checks, needs a migration of the
    incomplete registry rows ([ADR-166], ADR-168). A job is `@Scheduled` (`SchedulingConfiguration`,
    no `@Enable*`), or at startup an `ApplicationRunner`, such as the solve worker (ADR-187). Tests
    turn off both but the seed; an IT calls the method. `SchedulingConfigurationTest` checks it.
- Every handler under `/api` is checked in `web.security`'s interceptor once it is chosen, before
  the body is validated: no principal answers 401 `ACCESS_TOKEN_REFUSED`. It has no role check yet
  and lets any principal through, so no access token is accepted until the role check's 403, from
  `x-capability`, is in it (ADR-140 decision 3). The token filter will set the principal and answer
  nothing. A check on the data, such as a driver's own route, lives in the use case ([ADR-068],
  [ADR-140]). `web.ClientApiPaths` adds `/api/v1` to `<Tag>Api` controllers only; others map it.
- The schema changes only through a new migration, `src/main/resources/db/migration/V<n>__<x>.sql`:
  never edit an applied one; `ddl-auto` stays `validate`; an enum column takes a `*_known` CHECK
  (`EnumChecksIT`). `MigrateCommand` runs Flyway as the owner; the core, as `app`, gets only what
  the adapters run, so a new table, or a mapping that starts to update or delete, needs a grant
  (`DatabaseRolesIT` keeps them exact); test damage goes through `@DatabaseOwner` ([ADR-145]).
- A solve's seconds of the day convert with `ZonedDateTime`, a depot's or peak's skipped hour to the
  first moment after it (ADR-201). Stored: instants `timestamptz`, local date-times `timestamp(6)`,
  dates `date`, times of day `time`, a solve's seconds `bigint` beside a `date`, in UTC (ADR-088, [TS §6.3]).
- Optimistic locking is `AggregateRoot`'s `@Version` ([ADR-057]): each root's `save` (ADR-204) but a
  session's contact-only one goes through `VersionedSave`, which moves it by 1;
  `StaleVersion.requireCurrent` checks a sent version and marks the error. `STALE_VERSION` answers
  412 to `If-Match` or `If-None-Match`, 409 to a body version, never retried. The call wrapper
  re-runs any other, and a failed lock wait (by type, not cause), up to 3 times until a read-write
  transaction of the try commits, then 503; once one has, a race answers 500 ([ADR-140], ADR-142).
- The stand-in session acts as a `seeded-accounts.properties` entry only under exactly `dev` or
  exactly `test`, for a request whose `Host` is loopback, from its own origin or no browser, with no
  `Authorization` or refresh cookie; each run names its account, the `dev` file none. It boots
  nowhere else, nor with `DISPATCHFLOW_DEPLOYED` or `dispatchflow.<sms|email|push>.credential`, its
  adapter's one key (`StandInGuardTest`, ADR-147). A port with no adapter yet gets a
  `<Port>StandIn`, as `@StandInOnly`'s Javadoc says, never `@Profile`. Sign-in must keep the guard,
  and refuse a token lifetime but 15 minutes unless `dev` is alone ([ADR-140]). Only `e2e` has its
  endpoints, and refuses a deployed environment (NFR-206). Test each refusal.
- No Lombok. A new setting follows the rule atop `infra/deploy/compose.dev.yaml`.
- Persistence is JPA ([ADR-126], [ADR-127], ADR-204, [TS §6.3]): a port's `@Component` works over a
  package-private Spring Data `Repository<Root, UUID>` with `save` and its queries, never
  `@Repository`, whose exception translation rewraps a port's `IllegalArgumentException`.
  `PersistenceRules` checks the mapping, a `*PersistenceIT` the stored state; a load check refuses a
  list gap first. A flushing call (an `add`, native SQL, a query of a changed table) writes every
  changed aggregate: save those first, or `VersionedSave` fails its one-step check. A renamed stored
  error or field needs a migration. For an error an import can raise, change the stored form
  `RowErrorsConverterTest` pins only together with that migration (ADR-172). Views follow ADR-178. A
  personal column carries `@PersonalColumn` and a `data-inventory.md` row (`PersonalColumnsIT`), and
  its aggregate's anonymize or erase method clears it, which only review checks (ADR-181).
- The optimizer adapter is plain synchronous HTTP, never retried, its timeout the solve's limit plus
  the configured grace, milliseconds in a test ([TS §6.5], ADR-051; `OptimizerRouteOptimizerTest`).
- The geocoder sends Esri only the cut address text, by POST form, the key in `Authorization:
  Bearer`, logging neither. `fake` is the default; `test` refuses `real`, which needs a key and https
  (`GeocoderPropertiesTest`). No Esri answer is committed, fixtures and stubs included; `real` sends
  only synthetic and public addresses until Q-42 allows (ADR-173, ADR-200).
- A call to OSRM is a `POST`, its points in the body, never in the URL (ADR-225). Review checks it.
- Logging ([ADR-164], ADR-165): `web.LogScrubber` masks a field named on its list or ending in a
  personal stem, only as a backstop: it can't read a message's text. A personal field's name joins
  the list (`LogScrubberInventoryTest`); one named `at` or `text` is renamed for what it holds.
- Every logger that can quote a request or SQL is held at a level in `application.properties` that
  `DispatchFlowApplicationIT` reads back (ADR-170, ADR-171). Keep Boot's static-file mapping: an
  unknown `/api` path reaches the interceptor's 401 through it.

## Commands

Run `just` from the repository root, and `mise exec -- ./mvnw` here (`.\mvnw.cmd` on Windows).

| Command | What it does |
|---|---|
| `just core-check` | `mvnw verify`: Spotless check, unit tests, integration tests |
| `just core-format` | `mvnw spotless:apply` |
| `just core-run` | Starts the core on port 8080 against a throwaway PostgreSQL container |
| `just core-schema-draft` | Writes the DDL Hibernate would generate to `target/schema-draft.sql`, a draft to copy into a migration; touches no database |
| `mise exec -- ./mvnw -Dtest=FooTest test` | One unit test class, on the pinned JDK |
| `mise exec -- ./mvnw -Dit.test=FooIT verify` | One integration test class, after the unit tests and the format check |

- Spotless checks in `validate`, failing every build but the image's. Run `just core-format`.
- Keep `mvnw` executable in git (`git add --chmod=+x mvnw`), or CI fails with "permission denied".

[ADR-043]: ../../../docs/ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-057]: ../../../docs/ADRs/ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md
[ADR-063]: ../../../docs/ADRs/ADR-063-a-transaction-changes-one-aggregate-and-every-rule-has-one-owner.md
[ADR-064]: ../../../docs/ADRs/ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-068]: ../../../docs/ADRs/ADR-068-every-web-handler-is-authorized-by-role-from-the-contract.md
[ADR-097]: ../../../docs/ADRs/ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md
[ADR-106]: ../../../docs/ADRs/ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[ADR-111]: ../../../docs/ADRs/ADR-111-attempt-is-a-shared-kernel-value-and-names-and-addresses-drop-invisible-fillers.md
[ADR-119]: ../../../docs/ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md
[ADR-120]: ../../../docs/ADRs/ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-121]: ../../../docs/ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-125]: ../../../docs/ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-126]: ../../../docs/ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ../../../docs/ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-129]: ../../../docs/ADRs/ADR-129-transactions-start-only-in-the-service-layer.md
[ADR-130]: ../../../docs/ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-140]: ../../../docs/ADRs/ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-145]: ../../../docs/ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[ADR-164]: ../../../docs/ADRs/ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-166]: ../../../docs/ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[DL §2.1]: ../../../docs/architecture/domain_layer/domain_layer_design.md#21-module-graph
[DL §2.3]: ../../../docs/architecture/domain_layer/domain_layer_design.md#23-rules-between-contexts
[DL §3.9]: ../../../docs/architecture/domain_layer/domain_layer_design.md#39-purity
[DL §13]: ../../../docs/architecture/domain_layer/domain_layer_design.md#13-inside-each-module-hexagon
[TS §6.2]: ../../../docs/architecture/tech_stack.md#62-application-layer
[TS §6.3]: ../../../docs/architecture/tech_stack.md#63-persistence
[TS §6.5]: ../../../docs/architecture/tech_stack.md#65-core--optimizer-calls
