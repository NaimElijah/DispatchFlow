# Core tests

- `*Test` classes are Surefire unit tests; `*IT` classes, Failsafe tests against a real PostgreSQL
  in Docker, carry `@IntegrationTest` and share one context and container, but for
  `@TomcatIntegrationTest`, which needs a real Tomcat, and `RunSolveJobDefectIT`, whose `@MockitoBean`
  override changes the context-cache key and so gives it a context and database of its own. A new
  bean override is a deliberate choice of a fresh context, not an accident. `OsrmTravelTimesIT` and
  `OsrmRouteShapesIT` are the exception: they start a real OSRM, with no Spring context and no
  database.
- An `*IT` that places orders through the API or `PlaceOrder` takes its dates from `DaysAhead`, on
  days no other class lists there. An `@IntegrationTest` runs on `SettableClock`, which starts each
  test at the same instant and moves only forward. `DaysAhead` is for it alone:
  `@TomcatIntegrationTest` keeps the real clock, so those dates would slip into its past.
- Test in layers ([DL §14], [TS §17.1]):
  - Domain tests use no Spring and no mocks. Aggregates take values, `now` and new IDs as
    parameters. Every invariant in [DL §4] has a test that breaks it and asserts the module's named
    error. Each transition has a test that takes it, plus one per other state that must refuse it.
  - A refusal test asserts through `DomainAssertions.assertRefused` (or `assertAllRefused`): a
    `@Test` or `@ParameterizedTest` ending in `_Then<ErrorName>`, in or under its error's package
    (`ErrorRefusalTestsTest` checks one per error).
  - Application tests run each use case against in-memory fakes of its ports.
  - An event test is an `*IT` taking a `Scenario`, not `@ApplicationModuleTest` ([ADR-166]). Publish
    each event twice (a second delivery changes nothing); wait through `Scenario`, never `sleep`.
  - Permission tests come from the contract's `x-capability` and the permission matrix ([NFR-176]).
  - A test sits in the package of the type it tests, and one that covers several packages' values
    sits in the module's root. A helper that several test packages use is public.
  - Build test data with one builder per aggregate, such as `aPlan()`, through its commands and
    `AsSaved`. No test reads a shared fixture file that other tests also change.
  - A unit test reads log events through `CapturedLogs`; an integration test reads the console
    through `CapturedOutput` when the JSON line is the point.
  - The failure paths the design names are listed in `.claude/agents/df-tester.md`.
- Every ArchUnit rule has a deliberately wrong fixture under `archfixture/` that it must flag.
- Test-only tables come from `resources/db/fixture`'s `V0_*` migrations, which
  `TestPersistenceConfiguration` adds. `just core-run` starts `TestDispatchFlowApplication`.

[ADR-166]: ../../../../../docs/ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[DL §4]: ../../../../../docs/architecture/domain_layer/domain_layer_design.md#4-aggregates-context-by-context
[DL §14]: ../../../../../docs/architecture/domain_layer/domain_layer_design.md#14-testing-the-domain
[NFR-176]: ../../../../../docs/requirements/requirements.md#nfr-176
[TS §17.1]: ../../../../../docs/architecture/tech_stack.md#171-by-layer
