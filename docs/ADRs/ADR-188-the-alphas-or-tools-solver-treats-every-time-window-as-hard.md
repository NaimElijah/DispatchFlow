# ADR-188: The Alpha's OR-Tools solver treats every time window as hard

- **Status:** Accepted
- **Date:** 2026-12-11

## Context

#166 adds time to the OR-Tools solver that #357 built ([ADR-184]). Each order's window becomes a
range on its node's time cumul.

[ADR-032] makes a leave-at-door order's window a preference in a solve, and says such an order is
never dropped for its window ([BR-119], [BR-121]). [ADR-048] gives OR-Tools the mechanism: it may
plan a wait before a door stop and gets only a soft upper bound on its start. The validator re-times
the route with no waiting ([BR-122]) and charges time outside the window ([BR-120]).

Leave-at-door orders are not in the Alpha's scope: the ARD's §5.2 lists them under "Not in the
Alpha (Version 1.0)". They can still reach an Alpha solve. The ARD's Appendix A calls Table A.1 "the
draft the Alpha implements", and that table has the `door` column, with `yes` in its example row
B-203. The order import takes the column (`ColumnAliases`) and stores a `yes` as given ([FR-364],
#141). Only the demo day (#159) is sure to hold no door order.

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
5. **This amends [ADR-032] and [ADR-048] for the Alpha only.** ADR-032's preference window and
   ADR-048's soft upper bound return with leave-at-door orders, in Version 1.0.
6. **`requirements.md` doesn't change.** [BR-119] and [BR-121] are Version 1.0's rules for door
   orders, and the Alpha's OR-Tools solver doesn't meet them for a door order, since ARD §5.2 puts
   those orders after the Alpha.

## Consequences

- **Easy:**
  - one rule for every node in the time dimension, so the adapter has no door branch and no
    penalty to scale against the arc costs;
  - the validator charges nothing for a window the solver planned, except where a door stop it
    planned to wait at is reached early and served on arrival.
- **Hard:**
  - a door order imported with `yes` is served only inside its window, which can leave it unserved
    where BR-119 would serve it late at a cost;
  - after drops (#176), a door order the solver drops only for its window is reported wrongly.
    `explain_drop` never gives *time window* for a door order (`drops.py`,
    `_first_failing_limit`), so it is reported as *displaced*, "it would fit alone", or as *shift*
    when it fits no shift. `Problem.cost` charges its drop penalty, so the stored score is worse
    than serving it outside its window would give, which is what BR-121's scale is there to
    prevent. Nothing changes in the domain.
- **Cost:** this ADR, a docstring line, and the status lines of ADR-032 and ADR-048.
- **Risk:**
  - a dispatcher imports door orders and expects them served outside their windows. That is
    likely, not remote: the Alpha's own import template, Table A.1, shows a door order in row
    B-203, and only the demo day is sure to have none.

## Alternatives considered

- **Build ADR-048's soft upper bound now.** Rejected for scope: ARD §5.2 puts leave-at-door
  orders in Version 1.0, and no Alpha test day holds one. Its scale is no obstacle: the arc costs
  are whole upper-bound seconds, BR-120's rate is seconds per second, and #176's drop penalties
  are in the same seconds.
- **Refuse a problem that holds a door order.** Rejected: the import accepts the mark, and one
  marked order would fail the whole solve rather than be served inside its window.
- **Ignore a door order's window.** Rejected on the size of the charge. The chosen rule also leaves
  one charge the solver never priced, a door stop it planned to wait at, served on arrival. Ignoring
  the window could place a door stop hours outside it, charged at BR-120's 5 times per second.

## Revisit when

- Leave-at-door orders enter the scope, in Version 1.0, or a solve in the Alpha must serve a door
  order outside its window.

[ADR-032]: ADR-032-leave-at-door-windows-are-preferences.md
[ADR-048]: ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md
[ADR-184]: ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md
[BR-119]: ../requirements/requirements.md#routing-constraints
[BR-120]: ../requirements/requirements.md#solving-dropping-and-validation
[BR-121]: ../requirements/requirements.md#solving-dropping-and-validation
[BR-122]: ../requirements/requirements.md#routing-constraints
[FR-364]: ../requirements/requirements.md#customers-and-orders
