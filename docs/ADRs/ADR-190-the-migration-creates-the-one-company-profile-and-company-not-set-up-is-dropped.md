# ADR-188: The migration creates the one company profile, and `CompanyNotSetUp` is dropped

- **Status:** Accepted
- **Date:** 2026-12-10

## Context

[ADR-104] gives Customers & Orders and Messaging the company's defaults through Access's
`Company.profile()`: the window and service time a new customer starts with, and the name and
language of its messages (FR-125, FR-182, FR-184). [ADR-120] decided that `Company.profile()`
answers an `Optional`, and that a caller with no profile refuses with `CompanyNotSetUp` (409), an
application error on its list. The profile is Access's one singleton aggregate, `CompanyProfile`,
with no ID, stored under its constant key ([ADR-126], [ADR-127]).

The open question was who creates that one row. [ADR-120] and [ADR-121] P31 assumed the Admin's
first save of the settings page creates it: until then there is no profile, the settings view is
empty, and the first save sends `If-None-Match: *` with an empty version ([ADR-126]'s *version
before a first save*). Every use case that reads the defaults — a customer form that sends none
(#196), every import preview and confirmation (#183, #213) — therefore had to handle a missing
profile and refuse with `CompanyNotSetUp`.

That is a real state the system would almost never be in, carried through the application layer at
the cost of an error code, a 409, and an `Optional` return on a hot read. The settings screen,
`ChangeCompanyProfile` and `CompanyQueries`, is not built yet (#182 leaves it throwing), so nothing
yet depended on the first save creating the row.

On 23 November the team decided the migration creates the one row instead, under the entity's
constant key, at version 0. Every environment — a fresh deploy, the tests — then has a profile from
the first boot, and a read that finds none is damaged state, not a user-facing refusal. #182 builds
`CompanyService.profile()`, adds the migration, and this ADR records the amendments the change needs
before it merges.

## Decision

Decided on 23 November 2026.

1. **The migration creates the one profile.** A migration inserts the single `company_profile` row
   at version 0, under `CompanyProfile.KEY`, so every database has it. No code creates it, and no
   code handles its absence: `CompanyService.profile()` reading no row throws an unchecked exception
   that names the missing row and the migration, and nothing answers that with a 409.
   - This amends [ADR-126]'s *version before a first save*: `ChangeCompanyProfile` no longer creates
     the profile, so it leaves the list of use cases that take `Optional<Version> expected`. Its
     `change` takes a plain `Version expected`, and every change of the profile sends `If-Match`,
     because the migration has already stored it. `CompanyProfileRepository.add` and
     `CompanyProfile.create` keep no production caller; only a test that deletes the migrated row
     uses them to put one back.

2. **`Company.profile()` answers `CompanyFacts`, not an `Optional`.** The profile is always present,
   so the method returns the facts directly. This amends [ADR-120] decision 8's bullet
   "`Company.profile()` answers `Optional`, and its callers refuse with `CompanyNotSetUp`": callers
   read the facts with no absence to handle.

3. **`CompanyNotSetUp` and its 409 are dropped.** The class, its code `COMPANY_NOT_SET_UP` and its
   409 are deleted, with every `import` and `@throws` that named it. This amends [ADR-120] decision
   8's error list, which drops `CompanyNotSetUp` (409).

4. **[ADR-121] P31 loses the company profile's first save.** P31 named two writes that send their
   version another way; the company profile's first save, which sent `If-None-Match: *` "because no
   view exists before it", is no longer one of them. The migration creates the profile, so the
   settings view always exists and every save sends `If-Match`. Accepting a plan proposal, which
   sends its version in the request body, remains P31's one case.

## Consequences

- A customer form that sends no defaults, and every import preview and confirmation, read real
  defaults with no missing-profile branch (#196, #183, #213, #223).
- The default values the migration stores are a behaviour decision taken in #182's pull request, not
  here: a name at most 19 characters (`CompanyName.MAXIMUM_LENGTH`, FR-382), a default language, the
  default window, and no service time until FR-89 is built (FR-184).
- The settings screen, when it is built, only changes the profile; it never creates it. Its view
  carries a plain `Version`, as [ADR-126] already had `CompanyView` do.
- A profile row missing in production is an incident to page on, not a refusal a user can provoke.

## Revisit when

A second singleton needs the same treatment, or the company ever needs more than one profile
(it does not: DispatchFlow serves one delivery company, [ADR-024]). Reopen this if multi-tenancy is
ever reconsidered, which [ADR-090] gates.

## Amends

- **[ADR-120]:** decision 8 drops `CompanyNotSetUp` (409) from the application-error list, and
  `Company.profile()` answers `CompanyFacts` with no `CompanyNotSetUp` refusal (decisions 2 and 3
  above).
- **[ADR-121]:** P31 no longer lists the company profile's first save (decision 4 above).
- **[ADR-126]:** *the version before a first save* drops `ChangeCompanyProfile` from the use cases
  that take `Optional<Version> expected`; the profile is migrated, so its change sends `If-Match`
  (decision 1 above).

[ADR-024]: ADR-024-one-delivery-company-no-multi-tenancy.md
[ADR-090]: ADR-090-scope-cuts-for-the-first-release.md
[ADR-104]: ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
