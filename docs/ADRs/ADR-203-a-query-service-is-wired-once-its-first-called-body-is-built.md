# ADR-203: A query or use-case service is wired once its first called body is built

- **Status:** Accepted; amended by ADR-214
- **Date:** 2026-12-17

## Context

Decided on 2026-12-17.

[ADR-119] decision 4 and [ADR-140] decision 10 say a service joins its module's
`<Module>Configuration` `@Import` list in the pull request that builds its body, so a throwing body
is never wired. [ADR-187] decision 9 makes one exception, for the few classes it names by hand
(`FleetFactsService`, `OrdersForDateService` and the like), which Planning's daily solve needs
wired before their bodies exist.

#195 and #397 meet a case neither rule covers: a **query** class with several reads, of which the
first is built and the rest wait for later tickets.

- `FleetQueries` (#195) builds `register()`; its `drivers()` waits for #201.
- `CustomerQueries` (#397) builds `search()`; its `show()`, `likelyDuplicates()`, `flagged()` and
  `geocodingBacklog()` wait for their tickets.

The controller that serves the built read needs the service wired, but the service still has
throwing bodies, which the rules forbid. ADR-187 decision 9's exception does not fit: those bodies
are wired *before* anything is built, for a dependency; here one body is already built and called.

Nothing on `dev` wires a partly built query service today, so this is the first time the question
arises.

## Decision

A query or use-case service is wired in its `<Module>Configuration` once the **first body an
adapter calls** is built. Its other bodies keep throwing `UnsupportedOperationException("To Be
Implemented.")`, and no adapter calls them until the ticket that builds them wires nothing new (the
class is already in the list). This covers `FleetQueries` (`register()` built, `drivers()` waits
for #201) and `CustomerQueries` (`search()` built, the rest waiting).

This **amends** [ADR-119] decision 4 and [ADR-140] decision 10: "a throwing body is never wired"
becomes "a service with no built body is never wired", and a service's `<Module>Configuration`
Javadoc names which of its bodies throw and the tickets that build them.

## Consequences

- **Easy:** the built read is served now, without waiting for the rest of its screen's reads; the
  Javadoc already in `FleetConfiguration` and `OrdersConfiguration` records which bodies throw.
- **Hard:** nothing; the `@Import` list and the throwing bodies are unchanged in shape.
- **Cost:** a wired service carries throwing bodies for a while, so a mistaken call fails at run
  time rather than at wiring. `ApplicationRules` still checks the service is in the list, and each
  throwing body keeps its `To Be Implemented.` tag so `grep` lists the work left ([ADR-132]).
- **Risk:** a controller could call a throwing body before its ticket builds it. The contract only
  exposes the built operations, and each unbuilt read has no operation yet, so no request reaches
  one; a test that called one would fail loudly.

## Alternatives considered

- **Split the service, one class per built read.** Rejected: `ApplicationRules` binds one
  `<X>Service` to each `api`/`spi` interface, and a screen's reads belong to one query class
  ([ADR-120]); splitting by build order would churn the class apart and back together.
- **Wait, and wire the whole service only when every body is built.** Rejected: it would hold the
  built read — the register screen, the customer search — out of the API until the last unrelated
  read of its screen is built, several tickets later.
- **Name each such class in ADR-187 decision 9's exception list.** Rejected: that list is for
  bodies wired *before* anything is built, for a dependency; a general rule fits better than
  stretching a narrow exception.

## Revisit when

A query service's first built read is removed or renamed before the rest are built, or
`ApplicationRules` gains a check that a wired service has at least one non-throwing body.

[ADR-119]: ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-132]: ADR-132-unbuilt-bodies-say-to-be-implemented.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-187]: ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
