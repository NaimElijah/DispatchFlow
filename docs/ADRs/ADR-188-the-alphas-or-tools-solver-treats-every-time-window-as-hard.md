# ADR-188: The Alpha's OR-Tools solver treats every time window as hard

- **Status:** Proposed; would amend ADR-048
- **Date:** 2026-12-11

## Context

#166 adds time to the OR-Tools solver that #357 built ([ADR-184]). Each order's window becomes a
range on its node's time cumul.

[ADR-048] gives a leave-at-door stop different treatment: OR-Tools may plan a wait before it and
gets only a soft upper bound on its start. The validator re-times the route with no waiting
([BR-122]) and charges time outside the window ([BR-120]), because a door window is a preference
([BR-119], [ADR-032]).

The Alpha has no leave-at-door orders. The ARD's §5.2 lists them under "Not in the Alpha (Version
1.0)". No Alpha screen marks an order for the door, and the synthetic days write `door` as `no`
(#159). The order import still stores a `yes` as given ([FR-364], #141), so a door order can reach a
solve.

The validator never flags a door window, only charges it (`domain/feasibility.py`, BR-120). So a
solver that serves a door stop inside its window can't make the validator refuse the route.

## Decision

Decided on 2026-12-11, from #166.

1. **Every window is hard in the Alpha's OR-Tools model,** door orders included. Each order node's
   time cumul is held inside its window, the start rounded up and the end rounded down to whole
   seconds. The model has no soft upper bound and no penalty for time outside a window.
2. **For a door order this is stricter than [BR-119].** The solver never plans its service outside
   the window, so it may serve fewer door orders than the rule allows: before drops (#176), a day
   whose door order fits only outside its window gets `NO_SOLUTION_WITHIN_BUDGET`. After them, that
   order is dropped instead.
3. **The validator is unchanged.** It still re-times a door stop with no waiting ([BR-122]). A stop
   the solver planned to wait at is then served on arrival, early, which [BR-119] allows and
   [BR-120] charges. Later stops start no later, and can still wait. So the plan stays accepted, as
   ADR-048's argument for re-timing already holds.
4. **The solver's docstring says every window is hard,** and names this ADR.
5. **This amends [ADR-048] for the Alpha only.** Its soft upper bound on a door stop's start returns
   with leave-at-door orders, in Version 1.0.

## Consequences

- **Easy:**
  - one rule for every node in the time dimension, so the adapter has no door branch and no
    penalty to scale against the arc costs;
  - the validator charges nothing for a window the solver planned, except where a door stop it
    planned to wait at is reached early and served on arrival.
- **Hard:**
  - a door order imported with `yes` is served only inside its window, which can leave it unserved
    where BR-119 would serve it late at a cost;
  - on a day of tight windows the first solution may be the only feasible one, so guided local
    search rejects every move and never reaches a solution limit above 1 (ADR-184). The core sends
    a time limit; the solver's tests on such days stop at the first solution.
- **Cost:** this ADR, and a docstring line.
- **Risk:**
  - a dispatcher imports door orders anyway and expects them served outside their windows. No Alpha
    screen offers the mark, and the demo day has none.

## Alternatives considered

- **Build ADR-048's soft upper bound now.** Rejected for the Alpha: no Alpha order uses it, so it
  would be an untested path in the adapter, and its penalty would need a scale against the arc
  costs that only door orders exercise.
- **Refuse a problem that holds a door order.** Rejected: the import accepts the mark, and one
  marked order would fail the whole solve rather than be served inside its window.
- **Ignore a door order's window.** Rejected: the solver could plan it anywhere in the shift, and
  BR-120's charge would fall on a plan the solver never priced.

## Revisit when

- Leave-at-door orders enter the scope, in Version 1.0, or a solve in the Alpha must serve a door
  order outside its window.

[ADR-032]: ADR-032-leave-at-door-windows-are-preferences.md
[ADR-048]: ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md
[ADR-184]: ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md
[BR-119]: ../requirements/requirements.md#routing-constraints
[BR-120]: ../requirements/requirements.md#solving-dropping-and-validation
[BR-122]: ../requirements/requirements.md#routing-constraints
[FR-364]: ../requirements/requirements.md#customers-and-orders
