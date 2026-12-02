# ADR-168: Every layer of a module keeps to the `spi` its arrows name, and the registry's job is tested as scheduled

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

[ADR-166] brought Spring Modulith 2.1.3 into the core with #145. An audit after it merged, by seven
reviewers and by changing the code on purpose to see whether a test fails, found no runtime fault
but found that some of the PR's claims went further than its checks:

- **An adapter could use any interface of another module's `spi`.** Modulith's `"orders :: spi"`
  opens the whole named interface. `ApplicationRules` rule 1 holds an `spi` interface to the module
  its dashed arrow names, but reads only the application layer. A Planning adapter that held
  `orders.application.spi.StopProgress`, which only Liveops implements, passed `ModularityTest` and
  every ArchUnit rule, though it calls into Liveops against [DL §2.1]'s arrows. ADR-166's
  alternatives say the lists "hold an adapter to the `spi` its module implements"; they hold it only
  to the `spi` package.
- **Nothing tested that the retry job runs.** Every test called `EventPublicationRetries`' methods
  with scheduling off, so a deleted `@Scheduled` would leave failed events unretried
  ([ADR-064], BR-32) and every test green.
- **Three tests proved less than their names:**
  - the purge test compared the database's clock with the JVM's, an hour apart;
  - the V13 comparison read no default, precision, collation or constraint, though ADR-166
    decision 8 says any change to Modulith's schema fails it, and nothing pinned V13's own CHECK,
    which decides the classes the registry may build from a row;
  - the rollback test asserted an asynchronous listener had not run before it could have.
- **Rule 11** read each listener declaration once, but Spring registers a listener method once for
  each bean that inherits it, from an abstract class, an interface or a concrete class another
  extends, all under its one ID. The registry then completes both beans' rows when one returns.
- **An event's shape had no rule.** The registry rebuilds a stored event into the class as it is at
  delivery. ADR-166 asks for a migration when an event class or a listener's ID is renamed, but not
  when an event's fields or constructor checks change while rows may wait.
- **ADR-166's own text is wrong in four places:**
  - Decision 1 leaves out `jcl-over-slf4j`, which the pom excludes from the starter too: Spring's
    own commons-logging classes already do its work.
  - Decision 3 says a subpackage of `api`, `spi` or `events` "would be internal". It would be only
    if it had no annotation: Modulith merges named interfaces that share a name, so a subpackage
    annotated `@NamedInterface("api")` would join `api`. The packages stay flat because [ADR-125]
    decision 4 chooses it. `ModularityTest` (each interface confined to its own package) and
    `DomainPackageRules` enforce it.
  - Decision 9 says each failed publication is resubmitted "with at most 5 attempts". It is
    resubmitted while it has made 5 attempts or fewer, so a listener that keeps failing is
    delivered 6 times: once when published, then 5 resubmissions.
  - Its alternative *Named interfaces alone* says the lists hold an adapter to the `spi` its module
    implements; they hold it to the whole `spi` package, which rule 23 below narrows.
- **The status lines miss two relations:**
  - [ADR-041] gives each module one schema, and ADR-166's `events` schema belongs to none.
  - [ADR-140] decision 1 skips the generator's `package-info` files through
    `.openapi-generator-ignore`; ADR-166 decision 6 does it with `generateSupportingFiles=false`.
- **Dependabot would bundle Modulith 2.2 into its grouped minor bump.** 2.2 is built for Spring Boot
  4.2, which the core takes only in January ([TS §6][TS-6]), and nothing in the configuration
  held either back.

## Decision

Decided on 2 December 2026.

1. **`ApplicationRules` rule 23 holds every class of a module, its adapters and root included, to
   rule 1's `spi` check:**
   - another module's `spi` interface only if a dashed arrow names its module to implement it;
   - the records beside them only if an arrow names its module for one of that `spi`'s interfaces.

   The kernel and `web` implement no `spi`, so they may use none.
2. **`SchedulingConfigurationTest` starts the retry job with scheduling on and reads Spring's
   scheduled tasks:**
   - `resubmitFailed` runs every minute and `purgeCompleted` every hour, each first at once;
   - neither is scheduled when `dispatchflow.scheduling.enabled` is off.
3. **The registry's tests are tightened:**
   - the purge test moves each row back from the time the registry wrote, by one clock, a minute
     either side of the 7 days;
   - the V13 comparison reads each column's precision, length, collation and default, and every
     constraint but the NOT NULLs the columns show, V13's own CHECK aside, whose definition is
     pinned on its own;
   - the rollback test's assertion about the asynchronous listener is gone.
4. **Rule 11 also flags a listener declared on an abstract class, an interface or a class another
   extends.**
5. **ADR-166 is corrected here,** since an accepted ADR's text stays as it was:
   - its decision 1 excludes `jcl-over-slf4j` too;
   - its decision 3's packages stay flat by [ADR-125]'s choice, which the tests enforce;
   - its decision 9's limit is 5 resubmissions, 6 deliveries in all;
   - its alternative *Named interfaces alone* holds an adapter to the `spi` package, and rule 23 to
     the interfaces its arrows name.
6. **The status lines are set:**
   - [ADR-041] is extended by ADR-166;
   - [ADR-140] is amended by ADR-166;
   - ADR-166 is amended by this ADR.
7. **Dependabot holds Spring Boot at 4.1 and Spring Modulith at 2.1** in the core's grouped
   updates. Patch releases still come through. The core takes both upgrades together in January,
   and if Renovate replaces Dependabot first ([ADR-046]), its rules carry the same paired hold.
8. **An event's serialized fields or constructor checks change only with a migration** of the
   incomplete rows that hold it, as ADR-166 already asks for a renamed event class or listener ID.
   Review checks it, and `df-code-reviewer` asks for it.

## Consequences

- **Easy:**
  - An adapter's use of another module's `spi` interface that no dashed arrow names for its module
    fails the build.
  - A lost `@Scheduled` fails a unit test.
  - The weekly updates can't mismatch Boot and Modulith.
- **Hard:**
  - An adapter that needs another module's `spi` interface needs a dashed arrow first, as the
    application layer already did.
  - A listener can't be shared through a base class or an interface.
- **Cost:** one ArchUnit rule and a wider rule 11, six fixtures, eleven new tests, two tightened
  ones, and two Dependabot ignore entries.

## Alternatives considered

- **A named interface per `spi` interface,** a type-level `@NamedInterface(propagate = true)` on
  each, listed by the module its arrow names. Modulith 2.1.3 supports it. Rejected: [DL §2.3]'s
  rule 4 makes each module's `spi` one named interface on its package, `ApplicationRules` rule 1
  allows Modulith's annotations only on a `package-info`, and `ModularityTest` holds each named
  interface to its own package; all three would change for what one ArchUnit rule already does.
- **Testing the schedule in the integration context with scheduling on.** Rejected: the job would
  run against every other test's rows.
- **Editing ADR-166's text.** Rejected: accepted ADRs are append-only.

## Revisit when

- The core moves to Spring Boot 4.2 and Modulith 2.2: drop both Dependabot holds.
- Renovate replaces Dependabot before that move ([ADR-046]): carry the paired hold into its rules.
- [DL §2.3]'s rule 4 changes to give a port a named interface of its own: weigh per-type named
  interfaces against rule 23.

[ADR-041]: ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-046]: ADR-046-renovate-replaces-dependabot-and-targets-dev.md
[ADR-064]: ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-166]: ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[DL §2.1]: ../architecture/domain_layer/domain_layer_design.md#21-module-graph
[DL §2.3]: ../architecture/domain_layer/domain_layer_design.md#23-rules-between-contexts
[TS-6]: ../architecture/tech_stack.md#6-core-service-java
