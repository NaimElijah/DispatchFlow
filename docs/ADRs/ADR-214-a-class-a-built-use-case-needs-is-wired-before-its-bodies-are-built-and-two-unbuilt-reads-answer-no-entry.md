# ADR-214: A class a built use case's constructor needs is wired before its bodies are built, and the order list's two unbuilt reads answer no entry

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

Decided on 2026-12-22. This amends [ADR-187] decision 9 and [ADR-203], and extends [ADR-121]
decision 7.

[#211] builds `OrderQueries.ofDate`, the order list of a date ([FR-76]). It derives each order's
status ([BR-33]) from Planning's `OrderPlacement.placementsOn` and Live Operations'
`StopProgress.statesOn`, so `OrderQueries`' constructor takes both, and neither read is built. #211
asks for both to answer an empty list until they are. That has two effects the accepted ADRs don't
allow.

**The wiring.** For `OrderQueries` to be wired, so must be `OrderPlacementService`,
`StopProgressService`, and `PublishedRoutesService`, which `StopProgressService`'s constructor takes.
All of `PublishedRoutesService`'s bodies still throw, and nothing calls one.

- [ADR-203] says "a service with no built body is never wired".
- [ADR-187] decision 9 allows wiring a class before it is built, but only for the classes it names.
  None of the three is among them. Neither is `StopOrdersService`, which [#411] wired the same way,
  for Planning's `RouteQueries`, without an ADR.

**The answers.** [ADR-121] decision 7 settles that `StopProgress` answers "no report" for every stop
until the drivers' reports are built, which is what `statesOn`'s empty list means. Nothing settles
`placementsOn`'s empty list, which means "no plan holds any order". Once a solve has succeeded, that
is no longer true, so a status derived from it would be wrong.

## Decision

1. **A class that a built use case's constructor needs may be wired before its own bodies are
   built.** This turns [ADR-187] decision 9 into a rule for any such class, not only the ones it
   names, and makes an exception to [ADR-203]'s "a service with no built body is never wired". It
   covers `StopOrdersService`, `OrderPlacementService`, `StopProgressService` and
   `PublishedRoutesService` today.
   - Each unbuilt body still throws `To Be Implemented.` ([ADR-132]).
   - The module's `<Module>Configuration` Javadoc names each class wired early, which built use
     case needs it, and which of its bodies are unbuilt, as [ADR-203] asks.
2. **`OrderPlacement.placementsOn` and `StopProgress.statesOn` answer no entry until they are
   built.** Each keeps its "To Be Implemented." tag, though it doesn't throw, so `grep` still lists
   it as work left ([ADR-132]), and each names what it waits for: Planning's read of its stored
   plans for `placementsOn`, and publishing and the drivers' reports for `statesOn`. This extends
   [ADR-121] decision 7 to `placementsOn`.
3. **No operation sends an order's status before both reads are built.** `listOrdersOnDate` leaves
   the status out, and adding it later is not a breaking change to the contract.

## Consequences

- **Easy:** the order list and the solve's read of a date's orders ship now, ahead of the reads
  they will need later, as [ADR-187] and [ADR-203] already let other services do.
- **Easy:** one rule replaces the list of named classes, so the next class a built use case needs
  is wired without another ADR.
- **Hard:** nothing; the `@Import` lists and the throwing bodies keep their shape.
- **Cost:** more wired classes hold throwing bodies, so a mistaken call fails when it runs, not at
  startup.
- **Risk:** a read that answers no entry looks built. Decision 2's tag and decision 3's rule keep
  that from reaching a user: no screen can show a status derived from it.

## Alternatives considered

- **A `PublishedRoutes` stand-in instead of wiring `PublishedRoutesService`.** Rejected: #211 asks
  for no second implementation, and a stand-in would have to be deleted again when publishing is
  built.
- **Leave `placementsOn` and `statesOn` throwing, and have `OrderQueries` not call them.** Rejected:
  `OrderQueries` would then need changing again when they are built, and its tests couldn't hold the
  status derivation it already does.
- **Name the four classes in a new list, as ADR-187 decision 9 does.** Rejected: [#411] shows that
  such a list falls behind the code.

## Revisit when

- **Planning's read of its stored plans is built** (`PlanningViews.placementsOn`), which
  `placementsOn` then answers from. It doesn't wait for publishing: a solve's result already stores
  each plan's stops and drops.
- **Publishing is built.** `PublishedRoutesService` gets its bodies.
- **The status joins `listOrdersOnDate`.** Both reads must be built first (decision 3).

[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-132]: ADR-132-unbuilt-bodies-say-to-be-implemented.md
[ADR-187]: ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
[ADR-203]: ADR-203-a-query-service-is-wired-once-its-first-called-body-is-built.md
[BR-33]: ../requirements/requirements.md#orders-records-and-history
[FR-76]: ../requirements/requirements.md#live-operations-and-re-optimization
[#211]: https://github.com/NaimElijah/DispatchFlow/issues/211
[#411]: https://github.com/NaimElijah/DispatchFlow/pull/411
