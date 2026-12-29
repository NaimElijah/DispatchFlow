# ADR-193: The optimizer refuses a travel factor above 5 and a buffer above 100%, so no route overflows its solver

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

The optimizer's `TravelTimeModel` scales each leg's base duration by a time-of-day factor and by the
buffer ([ADR-048]). It took any positive, finite factor and any finite buffer from 0 up.

OR-Tools adds a route's arc costs, whole seconds, in int64. `solver.py` refuses one arc that passes
int64, but the native search adds up the route, and nothing checked that sum. #357's review found a
day that passes it (#371): two orders at 100 and 200, with an off-peak factor of 4.5e16, were still
being searched after 30 seconds under a limit of two solutions. With 2e16 the same day returned in
0.02 seconds.

[BR-138] was decided on 11 December 2026 in #371: a travel-time factor is above 0 and at most 5, and
the buffer is from 0% to 100%. The limits are estimates, like [FR-321]'s starting 1.3 and [FR-227]'s
10%: five times OSRM's time is beyond anything calibration from pilot arrivals should find.
[ADR-198] records the core's half of the rule. This ADR records the optimizer's.

## Decision

Decided on 11 December 2026.

1. **The optimizer's domain holds BR-138's limits.** `TravelBucket` refuses a factor, and
   `TravelTimeModel` an off-peak factor, that isn't above 0 and at most `MAX_FACTOR`, 5.
   `TravelTimeModel` refuses a buffer that isn't from 0 to `MAX_BUFFER`, 1. Each raises
   `InvalidProblemError` when the value is built, NaN included.
2. **The optimization API's contract states the same limits,** as `maximum: 5` on `offPeakFactor` and
   on each bucket's `factor`, and `maximum: 1` on `bufferFraction`. A request past them is a 400
   `INVALID_REQUEST`. They reached `dev` with the route that serves it (#409).
3. **The OR-Tools adapter has no guard for a route's sum.** The limits make the overflow
   unreachable:
   - a base duration is at most 2,147,483,647 seconds, the domain's `MATRIX_ENTRY_MAX`;
   - so a leg's travel is at most 2,147,483,647 × 5 × 2 = 21,474,836,470 seconds;
   - int64 holds more than 400 million such legs, and a date of the product holds at most 200 orders
     ([NFR-05]).

This bounds travel only. A service time need only be finite, and one too large for the solver ends
the solve as `SOLVER_FAILED`.

## Consequences

- **Easy:**
  - Every caller is covered, research's direct calls included, which no contract stands in front of.
  - A typo such as 13 for 1.3 is refused where the value is built, not found later in a strange plan.
- **Hard:** two ADRs record BR-138, one per side. Each links the other, and the requirements row
  links both.
- **Cost:** two constants and two checks in `travel_time.py`.
- **Risk:** the limits are estimates. A real factor above 5 would be refused until BR-138 changes, in
  the core, the contract and the optimizer.

## Alternatives considered

- **A guard in the OR-Tools adapter that refuses a route whose sum could pass int64.** Rejected: with
  the limits it can never run, and it would let the typo through. It would also protect one solver
  only, where the domain's limits protect each.
- **No upper limit.** Rejected: the search above was still running after 30 seconds, and only the
  worker's backstop would end it ([ADR-199]). Tests and studies call the solver without one.

## Revisit when

- Calibration from pilot arrivals finds a factor above 5 or a buffer above 100%.
- `MATRIX_ENTRY_MAX` is raised past int32.
- A solver whose integers are narrower than int64 is added.

[ADR-048]: ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md
[ADR-198]: ADR-198-the-core-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-and-a-failed-search-keeps-its-stats-without-a-replay-count.md
[ADR-199]: ADR-199-a-lanes-backstop-covers-every-budget-a-busy-lane-answers-503-and-readiness-waits-for-the-worker.md
[BR-138]: ../requirements/requirements.md#time-and-limits
[FR-227]: ../requirements/requirements.md#daily-planning
[FR-321]: ../requirements/requirements.md#daily-planning
[NFR-05]: ../requirements/requirements.md#nfr-05
