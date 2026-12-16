# ADR-190: The migration creates the one company profile, and `CompanyNotSetUp` is dropped

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

[ADR-104] gives Customers & Orders and Messaging the company's defaults through Access's
`Company.profile()`: the window and service time a new customer starts with, and the name and
language of its messages ([FR-125], [FR-182], [FR-184]). [ADR-120] decided that `Company.profile()`
answers an `Optional`, and that a caller with no profile refuses with `CompanyNotSetUp` (409), an
application error on its list. The profile is Access's one singleton aggregate, `CompanyProfile`,
with no ID, stored under its constant key ([ADR-126], [ADR-127]).

The open question was who creates that one row. [ADR-120] and [ADR-121] P31 assumed the Admin's
first save of the settings page creates it: until then there is no profile, the settings view is
empty, and the first save sends `If-None-Match: *` with an empty version ([ADR-126]'s *version
before a first save*). Every use case that reads the defaults — a customer form that sends none
([#196]), every import preview and confirmation ([#183], [#213]) — therefore had to handle a missing
profile and refuse with `CompanyNotSetUp`.

That is a real state the system would almost never be in, carried through the application layer at
the cost of an error code, a 409, and an `Optional` return on a hot read. The settings screen,
`ChangeCompanyProfile` and `CompanyQueries`, is not built yet ([#182] leaves it throwing), so nothing
yet depended on the first save creating the row.

On 23 November the team decided the migration creates the one row instead, under the entity's
constant key, at version 0. Every environment — a fresh deploy, the tests — then has a profile from
the first boot, and a read that finds none is damaged state, not a user-facing refusal. [#182] builds
`CompanyService.profile()`, adds the migration, and this ADR records the amendments the change needs
before it merges.

## Decision

1. **The migration creates the one profile.** A migration inserts the single `company_profile` row
   at version 0, under `CompanyProfile.KEY`, so every database has it. No code creates it, and no
   code handles its absence: `CompanyService.profile()` reading no row throws an unchecked exception
   that names the missing row and the migration, and nothing answers that with a 409.
   - This amends [ADR-126]'s *version before a first save*: `ChangeCompanyProfile` no longer creates
     the profile, so it leaves the list of use cases that take `Optional<Version> expected`. Its
     `change` takes a plain `Version expected`, and every change of the profile sends `If-Match`,
     because the migration has already stored it. `CompanyProfileRepository.add` and
     `CompanyProfile.create` keep no production caller; only a test that stores a profile of its own
     uses them.

2. **`Company.profile()` answers `CompanyFacts`, not an `Optional`.** The profile is always present,
   so the method returns the facts directly. This amends [ADR-120] decision 8's bullet
   "`Company.profile()` answers `Optional`, and its callers refuse with `CompanyNotSetUp`": callers
   read the facts with no absence to handle.

3. **`CompanyNotSetUp` and its 409 are dropped.** The class, its code `COMPANY_NOT_SET_UP` and its
   409 are deleted, with every `import` and `@throws` that named it. This amends [ADR-120] decision
   7's error list, which drops `CompanyNotSetUp` (409), and removes it from the application refusals
   [ADR-150] lists as implementing `ApplicationRefusal`. A profile row missing in production is now
   a defect, not a refusal: `CompanyService.profile()` throws an unchecked exception, the web
   adapter answers a plain 500 with an ERROR log line, and no refused audit record is written.

4. **[ADR-121] P31 loses the company profile's first save, and only it.** [ADR-126] widened the
   *version before a first save* to every aggregate that may not be stored yet — the singletons and
   a date's roster — whose first change sends `If-None-Match: *` with an empty version. The company
   profile leaves that group, because the migration stores it, so every change of it sends
   `If-Match`. The rest stay: `AddDepot`, `AddVehicle`, the five roster changes,
   `ChangeMessagingSettings` and `ChangePlanningSettings` still take `Optional<Version> expected` and
   send `If-None-Match: *` on a first change, so whoever builds the Fleet or Messaging settings
   screens reads that path as unchanged. Accepting a plan proposal, which sends its version in the
   request body, is P31's other case and also stands.

## Consequences

- **Easy:**
  - a customer form that sends no defaults, and every import preview and confirmation, read real
    defaults with no missing-profile branch ([#196], [#183], [#213], [#223]);
  - Messaging's triggers lose their no-profile guard: a profile is always there, so none of them
    checks for one or skips a message because the sender name is unknown.
- **Hard:**
  - the seeded name `DispatchFlow` is the SMS sender ([FR-349]) until an Admin renames it on the
    settings screen, and messages to recipients start off ([FR-350]); whoever builds Messaging reads
    the profile as present and the messages as off, not as absent;
  - a profile row missing in production is an incident to page on — a 500 and an ERROR line — not a
    refusal a user can provoke.
- **Cost:** this ADR, `CompanyService.profile()` and the V16 migration, the deletion of
  `CompanyNotSetUp` with its code and 409, and the status-line amendments to [ADR-120], [ADR-121],
  [ADR-126] and [ADR-150].
- **Risk:** a later migration that changes a default must move the one stored row, not only the
  default a new row would take, because the row already exists in every database. The migration list
  and `CompanyProfilePersistenceIT`'s read of the migrated row guard that the stored values stay the
  decided ones.

## Alternatives considered

- **The Admin's first save creates the row, refusing reads with `CompanyNotSetUp` until then**
  ([ADR-120]'s design). Rejected: it carries a near-impossible state — a running company with no
  profile — through the application layer as an error code, a 409 and an `Optional` on a hot read,
  and makes every caller handle an absence that a fresh deploy's first boot already rules out.
- **A startup seed through an `ApplicationRunner`**, as Access seeds its accounts ([ADR-133]).
  Rejected: it runs on every boot, needs its own idempotency against the stored row, and still
  leaves a window on first boot before it runs; the migration stores the row once, before any code
  runs, and Flyway already records that it ran.
- **Code defaults when the row is missing** — `Company.profile()` answers built-in values rather
  than reading a row. Rejected: it hides a damaged database behind plausible answers, splits the
  defaults between code and the settings screen's stored row, and gives no single place an Admin's
  change takes effect.

## Revisit when

A second singleton needs the same treatment, or the company ever needs more than one profile
(it does not: DispatchFlow serves one delivery company, [ADR-024]). Reopen this if multi-tenancy is
ever reconsidered, which [ADR-090] gates.

[ADR-024]: ADR-024-one-delivery-company-no-multi-tenancy.md
[ADR-090]: ADR-090-scope-cuts-for-the-first-release.md
[ADR-104]: ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-133]: ADR-133-a-startup-step-is-a-job-and-access-declares-one.md
[ADR-150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[FR-125]: ../requirements/requirements.md#company-users-and-roles
[FR-182]: ../requirements/requirements.md#company-users-and-roles
[FR-184]: ../requirements/requirements.md#company-users-and-roles
[FR-349]: ../requirements/requirements.md#messages-to-recipients
[FR-350]: ../requirements/requirements.md#messages-to-recipients
[#182]: https://github.com/NaimElijah/DispatchFlow/issues/182
[#183]: https://github.com/NaimElijah/DispatchFlow/issues/183
[#196]: https://github.com/NaimElijah/DispatchFlow/issues/196
[#213]: https://github.com/NaimElijah/DispatchFlow/issues/213
[#223]: https://github.com/NaimElijah/DispatchFlow/issues/223
