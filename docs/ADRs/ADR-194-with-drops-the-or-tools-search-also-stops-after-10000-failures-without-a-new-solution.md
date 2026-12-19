# ADR-194: With drops, the OR-Tools search also stops after 10,000 failures without a new solution

- **Status:** Accepted; amends ADR-184
- **Date:** 2026-12-18

## Context

#176 makes every routable order optional at its drop penalty, so the OR-Tools solver drops what
doesn't fit instead of failing the day ([ADR-049], [BR-54]). [ADR-184] bounds its search by a time
limit or a solution limit. Its decision 5 lets tests and the regression gate send a solution limit
with no deadline, because they use "small limits on small days the search is known to finish on".
The studies run under time limits ([ADR-091]).

Drops take those days away. Measured on OR-Tools 9.15 during #176:

- **Guided local search never ends on a small day.** A one-order day returns under
  `SolutionLimit(1)` and runs until the process is stopped under any limit from 2 up. Before drops
  it returned one solution under every limit: with nothing to move, the search ran out of moves.
  With the order optional, a move always exists, to perform it or not, and no move gives a new
  solution. The same day hangs in plain OR-Tools, without the adapter. OR-Tools' improvement limit
  (`improvement_limit_parameters`) doesn't end it.
- **No first solution alone serves every planted day.** 2,000 days were drawn from the tests' own
  generator, `days_with_a_timed_plan`, with seeds 20261114 and 1 to 4, 400 days each and at most 9
  orders a day. A first solution dropped an order that fits on 254 days with path cheapest arc, 12
  with parallel cheapest insertion and 2 with local cheapest insertion. On an earlier draw of 2,000
  such days, whose seeds weren't kept, greedy descent run to its local optimum still dropped one on
  6 to 10. [NFR-172] asks for every order served.
- **A short guided search serves them all.** With the limit below, `SolutionLimit(10)` served every
  order of those 2,000 days, under any of the three heuristics. The slowest day took 0.08 s on a
  Windows laptop, measured on 2026-12-19.

Measured on larger days in #405's review:

- **The limit never fired.** Days of 10, 20, 50 and 200 orders under time limits from 2 to 30 s
  used their whole limit. Plan costs were equal to those of runs without the limit, or within 0.5%.
- **The first heuristic matters there under a solution limit.** On 200-order days with 1-hour
  windows, path cheapest arc still left 34 to 65 fitting orders out after 150 solutions (4 seeds),
  and both insertion heuristics left none. Under time limits of 2, 5 and 10 s no heuristic left one
  out, and path cheapest arc was 4 to 6% cheaper on 30-minute windows and even elsewhere.

## Decision

Decided on 2026-12-19, from #405's review.

1. **The search also stops after 10,000 failures without a new solution** (`STALL_FAILURES`). A
   `CustomLimit` compares OR-Tools' failure count with its count at the last solution found, and
   counts nothing before the first solution, so it never ends a search that has none. When it
   trips, the search returns the best solution so far, as when a time limit ends it; it never makes
   a solve fail.
2. **It applies under both budgets.** The product's time-limited solve and its replay under
   `SolutionLimit(reached)` stop at the same point, so `reached` still replays the solution
   ([ADR-120], ADR-184 decision 2). Failures are counted by the search itself, on one thread, so the
   count does not depend on the machine.
3. **In-process callers may send a solution limit on any small day:** one whose search stalls ends
   on its own. On the tests' small days, of at most 12 orders, a test that needs every order served
   sends a short search, `SolutionLimit(10)` or more; one that tests what the first solution
   chooses keeps `SolutionLimit(1)`. A larger day needs a limit chosen for its size.
4. **The CP-SAT fallback stays off,** answering ADR-184's revisit trigger "drops arrive". It was
   wanted to find a solution the first heuristic missed, and with every order droppable there is
   always one. It would also count as one solution however long it ran, so `reached` could not
   replay a timed run.
5. **The first heuristic stays path cheapest arc.** On the small test days the short search makes up
   its misses. On large days under the product's time limits it leaves out nothing that fits, and
   its plans cost the same as the insertion heuristics' or less.
6. **This amends ADR-184** in four of its decisions:
   - 1 and 2: either budget can now also end on a stall, and a day that can't be served whole no
     longer fails with `NO_SOLUTION_WITHIN_BUDGET`;
   - 5: decision 3 above;
   - 7: a second test runs on a clock. It solves a one-order day under an hour-long time limit,
     which only the stall ends, and asserts nothing the clock decides.

## Consequences

- **Easy:**
  - a solution limit no longer hangs a test on a small day;
  - the tests run guided local search, the product's path, not only its first solution.
- **Hard:**
  - the product's search may end before its time limit, after 10,000 failures without a new
    solution, where a longer search might have found a better one. The planted days can't show
    this cost: they hold at most nine orders. The 200-stop benchmark (#190) measures it.
- **Cost:** a monitor in the adapter, a constant and this ADR; ADR-184's status line.
- **Risk:**
  - OR-Tools checks the limit through a Python callback, about 300,000 times a second. On a
    200-order day the same 300 solutions took 21 to 37% longer with it, and a 30-second time limit
    found 4 to 9% fewer solutions, though plan costs stayed within 0.5% (#405's review);
  - a later OR-Tools release may count failures differently, which the replay tests would show.

## Alternatives considered

- **Tests send only `SolutionLimit(1)`, with local cheapest insertion first.** Rejected: NFR-172
  would rest on a heuristic that missed 2 days in 2,000, and the tests would never run the search
  the product runs.
- **Greedy descent instead of guided local search.** It ends at its first local optimum, so it
  never hangs, but it missed 6 to 10 days in 2,000, and the product would lose the escape from
  local optima that guided local search gives (TS §7).
- **A limit on total failures or branches.** It ends the hang, and under both budgets it would
  replay too. Rejected: it would end a large day's search while that search is still improving.
- **The stall limit under a solution limit only.** Rejected: the replay of a timed run could stop
  where the run did not.
- **OR-Tools' improvement limit.** Tried: it doesn't end the one-order day.

## Revisit when

- #190's benchmark, or a study, finds a day where a search that stalled for 10,000 failures would
  have found a better plan before its time limit.
- A run under a solution limit uses days larger than the tests', as the regression gate ([ADR-005])
  and #190's CI test may: it needs a limit chosen for the day's size, or the heuristics measured
  again.
- #190 measures the search's throughput at 200 stops with and without the monitor, and the
  difference costs plans.
- An OR-Tools release ends guided local search on a day with no improving move.
- A replay test fails: the failure count is no longer deterministic.

[ADR-005]: ADR-005-or-tools-first-research-solver-for-re-optimization.md
[ADR-049]: ADR-049-drop-penalty-unit-k-scaled-by-priority.md
[ADR-091]: ADR-091-study-design-for-the-solver-comparison.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-184]: ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md
[BR-54]: ../requirements/requirements.md#solving-dropping-and-validation
[NFR-172]: ../requirements/requirements.md#nfr-172
