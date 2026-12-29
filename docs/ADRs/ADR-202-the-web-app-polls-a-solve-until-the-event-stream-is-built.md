# ADR-202: The web app polls a solve until the event stream is built

- **Status:** Accepted; amended by ADR-229
- **Date:** 2026-12-20

## Context

[ADR-026] decides that the web app learns of a solve's result through server-sent events, so a
dispatcher sees it without reloading ([FR-222]). The stream is #193, which is stretch work in the
Alpha. The planning page (#225) is committed work and needs the result before that. ADR-026 turned
polling down as the only way to send updates, because a backgrounded phone app receives nothing. A
planning page open in a browser is not that case.

Three facts shape how the page polls:

- **A search is short.** It runs 5 to 60 seconds, and the dispatcher watches its time against the
  limit ([FR-142]).
- **The job ends before the plan changes.** The plan takes the result a moment after the job's end,
  in a transaction of its own, so one read at that moment can still find it solving.
- **A search normally ends right at its limit.** Between two answers the page can only count on by
  itself.

## Decision

Decided on 2026-12-20. This extends [ADR-026], whose stream stays the decision.

1. **Until #193 builds the stream, the planning page polls.** It reads `getSolveProgress` every
   2 seconds while the job is queued, building its matrix or searching, and stops when the job ends
   or the core refuses the read. The browser pauses the reads while its tab is hidden.
2. **After the job ends, it reads the plan** at once, and then every 2 seconds until the plan is no
   longer solving with that job.
3. **The time shown between two answers stops at the limit.** Only the server's own measure says
   that a search overran it.
4. **Nothing else polls.** A list, a map or a live screen that needs fresh data waits for the stream
   or is read again when the dispatcher acts.

## Consequences

- **Easy:** the Alpha's demo follows a solve with the reads #214 already serves, and the stream
  replaces one file's read intervals, in `src/features/planning/planQueries.ts`.
- **Hard:** a phase that lasts less than 2 seconds may never show.
- **Cost:** half a request a second for each open planning page whose plan is solving.
- **Risk:** while the core fails each read, the page keeps that pace and doesn't slow down. With a few
  dispatchers the load is small, and the page recovers as soon as the core does.

## Alternatives considered

- **Build #193 first.** Rejected: it is stretch work, and it waits for #171's capability check.
- **Read the plan alone, without the job's progress.** Rejected: the plan holds neither the phase nor
  the search's time, which [FR-142] asks for, nor why a solve failed.
- **A longer interval.** Rejected: at 5 seconds, the shortest search could end before its first
  progress showed.

## Revisit when

- #193's stream is on `dev`: the polling goes, as #193 asks.
- A second screen needs to poll.

[ADR-026]: ADR-026-server-sent-events-and-push-for-live-updates.md
[FR-142]: ../requirements/requirements.md#daily-planning
[FR-222]: ../requirements/requirements.md#daily-planning
