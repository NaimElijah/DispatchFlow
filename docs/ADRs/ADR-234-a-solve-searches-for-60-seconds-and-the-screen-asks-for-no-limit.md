# ADR-234: A solve searches for 60 seconds by default, and the planning screen asks for no limit

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

The planning screen had a *Time limit* box beside **Solve**, from 5 to 60 seconds and opened with 45
([FR-19], [NFR-06]). A dispatcher has nothing to choose it by: the screen can't say what a longer
search would gain on that day. [#537][ISSUE-537] asks for the box to go.

Without the box, every solve requested on the screen runs with the planning settings' default, which
[ADR-101] point 35 starts at 45 seconds. So one value has to serve the smallest day and the largest,
200 stops and 15 vehicles ([NFR-04], [NFR-05]).

A search normally uses its whole limit. [ADR-194] measured days of 10 to 200 orders under limits
from 2 to 30 seconds, and none ended early. Only a very small day ends sooner, after 10,000
failures without a new solution ([ADR-194] decision 1), as a one-order day does.

## Decision

Decided on 29 December 2026. This amends [ADR-101] point 35.

1. **The default daily limit is 60 seconds,** the longest that [NFR-06] allows, so that the largest
   day gets the most search. The range stays 5 to 60 seconds.
2. **The planning screen shows no limit to choose, and sends none.** The core takes the planning
   settings' default, which an Admin changes once [FR-183] is built.
3. **The client API keeps its optional `limitSeconds`.** Tests send it, and a script or a later
   screen can still ask for a shorter search.

What happens at the limit doesn't change. The search stops there and the solve returns the best
solution found by then ([FR-19]). A solve that hasn't returned 30 seconds past its limit fails, now
after 90 seconds, and the plan goes back to what it was ([BR-32], [BR-59]).

## Consequences

- **Easy:** a dispatcher presses one button.
- **Hard:** a solve takes about a minute, for a day of 10 orders too, and so does each *Solve again*.
  Only a very small day's search ends sooner.
- **Hard:** daily solves run one at a time ([ADR-051]), and one waits at most 5 minutes in the queue
  ([BR-112]). With solves of a minute, the last of five queued behind one that has just started waits
  longer than that. Nothing fails it today: the watchdog that enforces the 5 minutes isn't built
  ([#205][ISSUE-205]). Once it is, that solve fails as queued too long.
- **Risk:** nothing measured shows that 60 seconds gives a better plan than 45 on the largest day.
- **Difference from the ARD:** it gives a range of 5 to 45 seconds with a default of 45, and its
  Alpha criterion solves 200 stops and 15 vehicles within 45 seconds. That test sets its own limit
  (#190), so it stays as it is.

## Alternatives considered

- **Keep 45 seconds.** It matches the ARD. Rejected: with no box to raise it, a large day could never
  get the longest search allowed.
- **A limit that grows with the day's orders.** It would spare small days the wait. Rejected for now:
  nothing measured says how much search a day of a given size needs.
- **Remove `limitSeconds` from the client API.** Rejected: tests use it, a script or a later
  screen can ask for a shorter search with it, and it costs nothing to keep.

## Revisit when

- A benchmark shows how a 200-stop day's plan improves with the search time. #190's, as written,
  runs at 45 seconds only.
- Dispatchers say that a minute is too long for a small day.
- #205's watchdog is built, or solves wait long in the queue.
- [FR-183]'s settings screen is built.

[ADR-051]: ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[ADR-101]: ADR-101-completed-plans-take-late-outcomes-as-revisions-and-routes-keep-an-index.md
[ADR-194]: ADR-194-with-drops-the-or-tools-search-also-stops-after-10000-failures-without-a-new-solution.md
[BR-32]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-59]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-112]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[FR-19]: ../requirements/requirements.md#daily-planning
[FR-183]: ../requirements/requirements.md#company-users-and-roles
[ISSUE-205]: https://github.com/NaimElijah/DispatchFlow/issues/205
[ISSUE-537]: https://github.com/NaimElijah/DispatchFlow/issues/537
[NFR-04]: ../requirements/requirements.md#nfr-04
[NFR-05]: ../requirements/requirements.md#nfr-05
[NFR-06]: ../requirements/requirements.md#nfr-06
