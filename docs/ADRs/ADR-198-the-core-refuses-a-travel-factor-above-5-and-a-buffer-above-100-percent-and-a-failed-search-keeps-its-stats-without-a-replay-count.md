# ADR-198: The core refuses a travel factor above 5 and a buffer above 100%, and a failed search keeps its stats without a replay count

- **Status:** Accepted; amended by ADR-201
- **Date:** 2026-12-18

## Context

The core's optimizer client (#198) sends the planning settings and keeps what the optimizer answers.
Two of its changes depart from accepted decisions.

- **BR-138's limits.** BR-138, decided on 11 December 2026 in #371, holds a travel-time factor at
  most 5 and the buffer at most 100%: 5 is beyond anything calibration from pilot arrivals should
  find, and a typo such as 13 for 1.3 is refused. The optimization API's contract refuses anything
  above them (#156), so the core must never hold such a value. [ADR-101] point 35 says the opposite
  of the core's `PlanningSettings`: "It has no upper bounds, because none is stated." BR-138 now
  states them.
  - On 17 December it was decided that one ADR, ADR-193 in #395, would record BR-138 on every side.
    #395 had not moved since its review, and the core's limits were ready.
  - The core's half is the core's own decision about its own domain, and ADR-101 is the core's ADR.
- **A failed search's stats.** The optimizer's answer carries the stats of the search, and the count
  that replays it, the iterations or solutions it reached, only when the search returned a solution:
  a solved or rejected answer has it, a failed one doesn't (#156 item 21).
  - [ADR-187] decision 10 has the database check "that each group is whole", and V15 required all
    four stats columns together, so a failed answer's stats couldn't be kept (NFR-11).

A seed's range needs no ADR: [ADR-112] left it to the contract, which takes 0 to 2,147,483,647, and
`Seed` now checks that range.

## Decision

Decided on 18 December 2026.

1. **The core holds BR-138's limits in its domain.** `TravelFactor` refuses a factor above 5, with
   `TravelFactorTooHigh`, and `Buffer` a buffer above 100%, with `BufferTooHigh`, as `SolveLimit`
   refuses outside its range. The limits are named constants, `TravelFactor.HIGHEST` and
   `Buffer.HIGHEST`. This amends [ADR-101] point 35: the settings have these two upper bounds, and
   no others.
2. **The optimizer's side of BR-138 stays with [ADR-193]** (#371, #395): the Python domain's limits,
   the contract's maximums and the rejected adapter guard. That ADR no longer needs to amend
   [ADR-101].
3. **A search that returned nothing keeps its stats without a replay count.** `SolveStats.reached`
   is optional. A succeeded daily job keeps its count, so its solution can be replayed (NFR-13), and
   so does a job failed with a solution the validator or a lock refused, since the contract sends
   the count with every solution. `SolveJob` refuses either without its count, as
   `InvalidSolveStats`, and its load check and V18's CHECKs hold the same.
4. **The stats' groups are whole separately.** The solver version and the search time go together,
   and the count's two columns go together and only with them. This amends [ADR-187] decision 10's
   "each group is whole" for the stats; the objective's seven terms stay one group.

## Consequences

- **Easy:**
  - The core never holds a setting the optimizer's contract refuses, so a typo in a setting is
    refused where it is set, not at the next solve as a 400.
  - A failed search's version and search time are kept (NFR-11), and every replayable result keeps
    what replays it.
- **Hard:**
  - Two ADRs record BR-138, one per side. A reader of either finds the other through its links and
    the requirements row.
- **Cost:** two named errors in `PlanningError`, and migration V18, which runs on the existing rows:
  every one of them came from a stand-in that never kept stats.
- **Risk:** a stored setting above a limit, written before this change, now fails to load as
  `StoredStateInvalid`. No such row exists: nothing writes the settings but their starting values.

## Alternatives considered

- **Leave the core's limits to ADR-193.** Rejected: the core's code would merge ahead of the ADR
  that governs it, or wait on #395, which has no date.
- **Keep every stats column required, and keep no stats for a failed search.** Rejected: NFR-11 asks
  for the stats of every search the optimizer answered, failed ones included.
- **Store a failed search's count as 0.** Rejected: 0 would replay a search that reached nothing,
  which is no replay at all, and it would hide which answers carried a count.

## Revisit when

- Calibration from pilot arrivals finds a factor near 5 or a buffer near 100%.
- The optimizer starts sending a count with a failed search's stats.

[ADR-101]: ADR-101-completed-plans-take-late-outcomes-as-revisions-and-routes-keep-an-index.md
[ADR-112]: ADR-112-a-re-optimization-keeps-every-order-and-route-a-solve-that-breaks-a-lock-fails-and-publishing-clears-locks.md
[ADR-187]: ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
[ADR-193]: ADR-193-the-optimizer-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-so-no-route-overflows-its-solver.md
