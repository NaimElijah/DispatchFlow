# ADR-201: A depot's hours and a travel-time peak read as the first moment after a skipped hour, and the optimizer client keeps the value-free stand-in

- **Status:** Accepted
- **Date:** 2026-12-19

## Context

The audit of the optimizer client (#198) and of applying a solve's result (#204) left two points no
record covers, and one wrong sentence.

- **An hour the clock skips.** [BR-111] refuses a time in the skipped hour, and [ADR-088] has
  `IsraelDateTime` do so. That fits a time somebody chose for a date, such as an order's window.
  - A depot's opening hours ([FR-129], [ADR-103]) and a travel-time peak ([FR-321]) are one pair of
    times for every date. Nobody chose them for 26 March 2027, when 02:00 becomes 03:00.
  - The client converted them with the rule for chosen times. A depot that opens at 02:30 would have
    made every solve of that date fail as *interrupted*, with nothing a dispatcher could correct.
  - [ADR-088] has the core convert "every window, shift and depot hour with `ZonedDateTime`", and the
    buckets "so clock-change days come out right". `ZonedDateTime` would move a skipped 02:30 to
    03:30, which the code never did and which is wrong here, as the alternatives below show.
- **The value-free stand-in.** `ValueFreeException` logs an exception's types and frames without its
  messages, at each place that logs one. [ADR-170] set a trigger to weigh one redaction at the
  logging boundary again: the first adapter whose library quotes a remote answer, "such as #198's
  optimizer client", or a fourth place that needs it. #198 met both, and no record says it was
  weighed.
- **A wrong sentence.** [ADR-198]'s Context says the optimization API's contract refuses anything
  above BR-138's limits. It doesn't yet: the contract's maximums are the optimizer's side, ADR-193's
  (#371), as its own decision 2 says.

## Decision

Decided on 19 December 2026.

1. **A depot's hour or a peak's that falls in the hour the clock skips is sent as the first moment
   after that hour.** The optimizer adapter's `DailyRequestMapper` does it. This amends [ADR-088]'s
   conversion of those two, and [BR-139] states the rule. Every other time keeps [BR-111]: an order's
   window, the company's default window ([ADR-104]), and a default or weekly shift, whose driver a
   roster fill skips that day ([ADR-103] decision 6).
2. **A peak wholly in the skipped hour isn't sent that day.** It has no moment, and the optimizer
   refuses a bucket that ends where it starts. Depot hours wholly in it are sent as one moment, which
   the optimizer takes as a depot no route can use.
3. **The optimizer client keeps `ValueFreeException` where it logs an exception,** and the boundary
   printer of [ADR-170] stays rejected. Its reasons there hold: a property names the printer, so an
   environment variable can replace it; it shapes the JSON alone, not `just core-run`'s console; and
   it would drop the messages of our own bugs.
4. **[ADR-198]'s sentence is corrected here:** until the contract has its maximums, only the core
   refuses a value above BR-138's limits.

## Consequences

- **Easy:** a solve on a clock-change day reads a depot's hours and the peaks as a clock on the wall
  would, as [FR-400] reads a departure. #216's check maps the same facts in the same package.
- **Hard:** two rules for a skipped time. Which one applies depends on what the time is, so a new
  kind of time that holds on every date needs a decision of its own.
- **Cost:** one method, one filter and their tests.
- **Risk:** a new place that logs a library's exception must remember the stand-in. No test finds one
  that forgets.

## Alternatives considered

- **Shift a skipped time by an hour,** as `ZonedDateTime.of` does, so 02:30 becomes 03:30. Rejected: a
  depot open from 02:30 to 03:10 would close before it opens.
- **One rule for every time that holds on every date.** Rejected: it would override [ADR-104], which
  refuses a default window on that date, and [ADR-103], which skips the driver and reports it. There
  a person sees the refusal and can act; in a solve nobody can.
- **Refuse depot hours and peaks between 02:00 and 03:00 when they are set.** Rejected: they are valid
  on every other date of the year.
- **Fail the solve with a reason of its own.** Rejected: the dispatcher can't correct the clock.

## Revisit when

- The company plans night shifts or night deliveries, so a skipped hour matters beyond one solve.
- A third adapter logs a library's exception, such as the geocoder's. Weigh the boundary printer again.

[ADR-088]: ADR-088-israel-local-time-for-every-date-and-schedule.md
[ADR-103]: ADR-103-fleet-normalizes-plates-keeps-one-pair-of-depot-hours-holds-no-vehicle-in-weekly-shifts-and-retires-and-anonymizes-drivers-through-events.md
[ADR-104]: ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md
[ADR-170]: ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
[ADR-198]: ADR-198-the-core-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-and-a-failed-search-keeps-its-stats-without-a-replay-count.md
[BR-111]: ../requirements/requirements.md#time-and-limits
[BR-139]: ../requirements/requirements.md#time-and-limits
[FR-129]: ../requirements/requirements.md#fleet-depots-and-shifts
[FR-321]: ../requirements/requirements.md#daily-planning
[FR-400]: ../requirements/requirements.md#daily-planning
