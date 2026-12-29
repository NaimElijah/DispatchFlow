# ADR-184: The OR-Tools solver takes a time limit or a solution limit, and refuses an iteration limit

- **Status:** Accepted; amended by ADR-194
- **Date:** 2026-12-09

## Context

[ADR-044] gives every solver one port: a start, a budget and a seed in, a solution and the budget
that replays it out. A budget is a time limit, an iteration limit or a solution limit. ADR-044 left
open "which kinds of budget each adapter accepts, or how it maps them onto its search". #157 built
the first adapter, the OR-Tools solver, on OR-Tools 9.15.

What OR-Tools 9.15's routing search offers, read in the pinned package:
- `RoutingSearchParameters.time_limit`, a duration, and `solution_limit`, a count of solutions;
- nothing that counts iterations of its local search;
- no seed for the routing search, which draws no randomness. The only seed is
  `sat_parameters.random_seed`, which belongs to the CP-SAT fallback below;
- `fallback_to_cp_sat_size_threshold`, 20 by default: a day of fewer nodes whose first heuristic
  finds no solution is handed to CP-SAT, which counts as one solution however long it runs and may
  search in parallel.

What it does with them, measured on 2026-12-07 and 2026-12-09:
- **A time limit doesn't repeat.** One problem under a 0.3-second limit reached 84, 84, 82 and 83
  solutions in four runs (#357's review).
- **A solution limit bounds no time.** A two-order day finds about 7,000 solutions a second, and
  under a limit of 1,000,000 it was still searching after 25 seconds (#156's review). Guided local
  search may never reach a limit on a day where few moves lead anywhere: #157's property test hung
  on such a day under a limit of 100.
- **A day whose loads don't pack can take seconds to fail.** When the first heuristic can't pack
  the orders, OR-Tools searches on to prove that nothing fits. On generated days of 8 orders with
  capacities just at their loads, that took from 5 to over 8 seconds (#357's review, item 2h).
  That search was CP-SAT's. With the fallback off, a four-order day of 1, 2, 3 and 4 kg on two
  5 kg vehicles fails in 0.005 seconds, although {1, 4} and {2, 3} fit (#357's review, item 12).

[ADR-005]'s regression gate runs OR-Tools under a fixed solution limit because a time limit doesn't
repeat on shared CI runners. It assumes the limit ends the search.

## Decision

Decided on 2026-12-09, from #357's review, item 5.

1. **A `TimeLimit` maps to `time_limit`,** in whole milliseconds rounded up, so the search never
   gets less than it was given.
2. **A `SolutionLimit` maps to `solution_limit`, and the CP-SAT fallback is off.** A callback
   counts each solution found, and the result's `reached` is `SolutionLimit` of that count under
   either budget. The routing search draws no randomness, and with the fallback's threshold at 0
   no day reaches CP-SAT, so solving again under `reached` gives the same solution and the same
   `reached` (decided on 2026-12-11, #357's review, item 12). Small days, tests' days among them,
   then take the path every day of 20 nodes or more takes: a day whose loads the first heuristic
   can't pack fails at once with `NO_SOLUTION_WITHIN_BUDGET`, even when a packing exists, until
   drops arrive (#176). Room for each vehicle's planted load plus the day's largest order lets
   insertion serve a day only when one dimension binds: while an order is unplaced, some vehicle is
   under its planted load in that dimension. With weight and volume both near their loads, one
   vehicle can be short on weight and another on volume, and the order fits neither (#357's
   review, item 19). So a property test that wants a day served lets one dimension bind and gives
   the other no limit or the whole day's load.
3. **An `IterationLimit` is refused** with `UnsupportedBudgetError`, before any model is built.
   OR-Tools counts no iterations, and passing one as a solution limit would replay a different
   search.
4. **The seed is accepted, as the port requires, and not read.**
5. **In-process callers use days the search finishes on.** Tests and the regression gate call the
   solver under a solution limit with no deadline around it, so a limit that isn't reached never
   returns, and each uses small limits on small days the search is known to finish on. The studies
   run under time limits ([ADR-091]), which end on their own. A test suite that hangs is the sign
   that a generator draws days that are too hard.
6. **The service relies on the worker's backstop,** which covers every budget (decided on
   2026-12-07 on #156), and which #189 builds under [ADR-051], with its own ADR extending it: a
   solution or iteration limit gets the longest time limit [NFR-06] allows, 60 seconds, plus the
   grace, and the worker is killed past it.
   So a solution limit sent through the contract ends within 60 seconds plus the grace, reached or
   not.
7. **One test runs on a clock** (decided on 2026-12-10, #357's review, item 13a). The OR-Tools
   adapter's test of its time-limit path solves a small day under a short time limit, 0.1 seconds,
   and asserts nothing the clock decides: the result passes `validate`, and solving again under its
   `reached` gives an equal result. It is the only test of the one budget the core sends. Every
   other test keeps to iteration or solution budgets.
8. **This extends [ADR-044]** with the OR-Tools solver's budgets **and amends it** with step 7's
   exception to its rule that tests don't run on wall-clock limits, **and extends [ADR-005]** with
   the condition step 5 puts on its regression gate.

## Consequences

- **Easy:**
  - a test or a gate run under a solution limit replays exactly, with no clock ([NFR-82]);
  - `reached` replays the search whatever budget ran it, so a timed run can be reproduced under a
    solution limit;
  - the time-limit path, the only one the core uses, has a test.
- **Hard:**
  - a caller can't ask OR-Tools for "N iterations", as it can ask the DispatchFlow solver
    ([NFR-175]);
  - a day whose loads pack only in a way the first heuristic misses gets no solution from OR-Tools
    until drops arrive (#176), where CP-SAT used to find one on small days. The first heuristic was
    cheapest insertion, and is path cheapest arc since #373's review, which missed fewer;
  - whoever writes a property test or picks the gate's instances must keep the days small enough
    for the search to finish. Nothing in the solver checks it;
  - the one timed test needs its day's first solution within 0.1 seconds. If none comes in time,
    the solver raises `NO_SOLUTION_WITHIN_BUDGET` and the test fails: under 0.001 seconds, 2 of 5
    runs failed in #357's review. On a Windows laptop the first solution took a median of 1.2 ms
    and at most 16 ms over 50 runs, so 0.1 seconds leaves about six times the slowest;
  - a day served by OR-Tools under NFR-172 is one with room for the largest order in the one
    dimension that binds, not every day a packing fits, until drops arrive (#176).
- **Cost:** one branch per budget kind in the adapter, and this ADR.
- **Risk:**
  - an in-process caller that draws a hard day hangs until it is stopped. In CI that is the job's
    `timeout-minutes`, 10 for the optimizer in `ci.yml`, which fails the run rather than naming a
    test.
  - a call through the service under a solution limit can run up to 60 seconds plus the grace and
    then fail with 504 `SOLVE_TIMEOUT`, where a time limit would have returned its best solution.

## Alternatives considered

- **Map an `IterationLimit` onto `solution_limit`.** Rejected: an iteration and a solution are
  different counts, so the run's `reached` would replay a different search, and a study comparing
  the two solvers by iterations would compare unlike things.
- **Put a hidden time cap inside the adapter for a solution limit.** Rejected: the result would
  then depend on the machine's speed, which a solution limit exists to avoid ([NFR-82]), and the
  worker's backstop already bounds the service.
- **Keep the CP-SAT fallback on,** at its default threshold of 20, or seeded through
  `sat_parameters.random_seed` with one worker. Rejected: CP-SAT counts as one solution however long
  it runs, so `reached` couldn't replay a timed run, and on small overbooked days it searched for
  seconds, 5 to over 8 on 8-order days (item 2h) and 30 and more in round 3 of #357's review
  (item 12), before it failed.
- **Count local-search moves with a custom search monitor.** Not tried. The Python routing API
  exposes no iteration count, and a monitor's counts would need their own replay test.

## Revisit when

- An OR-Tools release adds an iteration count to its routing search, or a seed to the routing
  search itself rather than to `sat_parameters`, which only the fallback reads.
- Drops arrive (#176), or a real day fails that a packing would serve: whether to turn the CP-SAT
  fallback back on, with a seed and one worker so it replays.
- The regression gate or a study needs a day the search doesn't finish on under a solution limit.
- The time dimension is added to the model (#166): it changes how fast a hard day's search ends,
  and may forbid what is today only priced.

[ADR-005]: ADR-005-or-tools-first-research-solver-for-re-optimization.md
[ADR-091]: ADR-091-study-design-for-the-solver-comparison.md
[ADR-044]: ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md
[ADR-051]: ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[NFR-06]: ../requirements/requirements.md#nfr-06
[NFR-82]: ../requirements/requirements.md#nfr-82
[NFR-175]: ../requirements/requirements.md#nfr-175
