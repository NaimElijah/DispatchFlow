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
  - the V13 comparison read no default and no CHECK, though ADR-166 decision 8 says any change to
    Modulith's schema fails it;
  - the rollback test asserted an asynchronous listener had not run before it could have.
- **Rule 11** read each listener declaration once, but Spring registers a listener declared on an
  abstract class once for each bean that inherits it, all under its one ID. The registry then
  completes both beans' rows when one returns.
- **ADR-166's own text is wrong in three places:**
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
   - `resubmitFailed` runs every minute and `purgeCompleted` every hour;
   - neither is scheduled when `dispatchflow.scheduling.enabled` is off.
3. **The registry's tests are tightened:**
   - the purge test moves each row back from the time the registry wrote, by one clock, a minute
     either side of the 7 days;
   - the V13 comparison reads each column's default and each CHECK constraint, V13's own aside;
   - the rollback test's assertion about the asynchronous listener is gone.
4. **Rule 11 also flags a listener declared on an abstract class or an interface.**
5. **ADR-166 is corrected here,** since an accepted ADR's text stays as it was:
   - its decision 1 excludes `jcl-over-slf4j` too;
   - its decision 3's packages stay flat by [ADR-125]'s choice, which the tests enforce;
   - its decision 9's limit is 5 resubmissions, 6 deliveries in all.
6. **The status lines are set:**
   - [ADR-041] is extended by ADR-166;
   - [ADR-140] is amended by ADR-166;
   - ADR-166 is amended by this ADR.
7. **Dependabot holds Spring Boot at 4.1 and Spring Modulith at 2.1** in the core's grouped
   updates. Patch releases still come through. The core takes both upgrades together in January.

## Consequences

- **Easy:**
  - An adapter's hidden reach into a module its graph doesn't name fails the build.
  - A lost `@Scheduled` fails a unit test.
  - The weekly updates can't mismatch Boot and Modulith.
- **Hard:**
  - An adapter that needs another module's `spi` interface needs a dashed arrow first, as the
    application layer already did.
  - A listener can't be shared through an abstract base class.
- **Cost:** one ArchUnit rule with two fixtures, five tests, and two Dependabot ignore entries.

## Alternatives considered

- **Splitting each `spi` into one named interface per implementing module.** Rejected: it would
  name the interfaces after their implementers, and every new interface would need a package.
- **Testing the schedule in the integration context with scheduling on.** Rejected: the job would
  run against every other test's rows.
- **Editing ADR-166's text.** Rejected: accepted ADRs are append-only.

## Revisit when

- The core moves to Spring Boot 4.2 and Modulith 2.2: drop both Dependabot holds.
- Modulith can confine a named interface to named modules, which would make rule 23 redundant.

[ADR-041]: ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-064]: ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-166]: ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[DL §2.1]: ../architecture/domain_layer/domain_layer_design.md#21-module-graph
[TS-6]: ../architecture/tech_stack.md#6-core-service-java
