# ADR-194: With drops, the OR-Tools search also stops after 10,000 failures without a new solution

- **Status:** Proposed; would amend ADR-184
- **Date:** 2026-12-18

## Context

#176 makes every routable order optional at its drop penalty, so the OR-Tools solver drops what
doesn't fit instead of failing the day ([ADR-049], [BR-54]). [ADR-184] bounds its search by a time
limit or a solution limit. Its decision 5 lets tests, the regression gate and the studies send a
solution limit with no deadline, because they use "small limits on small days the search is known
to finish on".

Drops take those days away. Measured on OR-Tools 9.15 during #176:

- **Guided local search never ends on a small day.** A one-order day returns under
  `SolutionLimit(1)` and runs until the process is stopped under any limit from 2 up. Before drops
  it returned one solution under every limit: with nothing to move, the search ran out of moves.
  With the order optional, a move always exists, to perform it or not, and no move gives a new
  solution. The same day hangs in plain OR-Tools, without the adapter. OR-Tools' improvement limit
  (`improvement_limit_parameters`) doesn't end it.
- **No first solution alone serves every planted day.** On 2,000 days whose orders were planted on
  feasible routes (5 seeds, 400 each), a first solution dropped an order that fits on 140 days with
  path cheapest arc, 11 with parallel cheapest insertion, 2 with local cheapest insertion, and 6 to
  10 with greedy descent run to its local optimum. [NFR-172] asks for every order served.
- **A short guided search serves them all.** With the limit below, `SolutionLimit(10)` served every
  order of all 2,000 days, at 0.06 s a day at most.
- **On larger days the search never stalls.** It keeps finding solutions, so it ends on its
  solution limit or its time limit, as before.

## Decision

1. **The search also stops after 10,000 failures without a new solution** (`STALL_FAILURES`). A
   `CustomLimit` compares OR-Tools' failure count with its count at the last solution found, and
   counts nothing before the first solution, so it never ends a search that has none. When it
   trips, the search returns the best solution so far, as when a time limit ends it; it never makes
   a solve fail.
2. **It applies under both budgets.** The product's time-limited solve and its replay under
   `SolutionLimit(reached)` stop at the same point, so `reached` still replays the solution
   ([ADR-120], ADR-184 decision 2). Failures are counted by the search itself, on one thread, so the
   count does not depend on the machine.
3. **This amends ADR-184 decision 5.** In-process callers may send a solution limit on any day: a
   day whose search stalls ends on its own. A test that needs every order served sends a short
   search, `SolutionLimit(10)` or more; one that tests what the first solution chooses keeps
   `SolutionLimit(1)`.
4. **The CP-SAT fallback stays off,** answering ADR-184's revisit trigger "drops arrive". It was
   wanted to find a solution the first heuristic missed, and with every order droppable there is
   always one. It would also count as one solution however long it ran, so `reached` could not
   replay a timed run.
5. **The first heuristic stays path cheapest arc.** The short search makes up its misses, and the
   heuristic stays the one #373's measurements chose.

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
  - OR-Tools checks the limit through a Python callback, which slows each search step a little;
  - a later OR-Tools release may count failures differently, which the replay tests would show.

## Alternatives considered

- **Tests send only `SolutionLimit(1)`, with local cheapest insertion first.** Rejected: NFR-172
  would rest on a heuristic that missed 2 days in 2,000, and the tests would never run the search
  the product runs.
- **Greedy descent instead of guided local search.** It ends at its first local optimum, so it
  never hangs, but it missed 6 to 10 days in 2,000, and the product would lose the escape from
  local optima that guided local search gives (TS §7).
- **A limit on total failures or branches.** It ends the hang, but a time-limited run may pass any
  total before its last solution, and its replay would then stop earlier and differ.
- **The stall limit under a solution limit only.** Rejected for the same reason: the replay of a
  timed run would stop where the run did not.
- **OR-Tools' improvement limit.** Tried: it doesn't end the one-order day.

## Revisit when

- #190's benchmark, or a study, finds a day where a search that stalled for 10,000 failures would
  have found a better plan before its time limit.
- An OR-Tools release ends guided local search on a day with no improving move.
- A replay test fails: the failure count is no longer deterministic.

[ADR-049]: ADR-049-drop-penalty-unit-k-scaled-by-priority.md
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-184]: ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md
[BR-54]: ../requirements/requirements.md#solving-dropping-and-validation
[NFR-172]: ../requirements/requirements.md#nfr-172
