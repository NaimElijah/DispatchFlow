# ADR-199: A lane's backstop covers every budget, a lane that can't take a job answers 503, and readiness waits for the worker

- **Status:** Accepted; amends ADR-051 and ADR-131
- **Date:** 2026-12-19

## Context

[ADR-051] gives each lane one solver worker process, killed 30 seconds past its limit. Building it
(#189) meets six points where that ADR is wrong or silent:

- **The readiness path.** It names `/ready`. [ADR-164] logs the routes under `/health/` at DEBUG,
  and Compose polls the optimizer's health every 5 seconds, so a probe at `/ready` would write an
  INFO line at every poll.
- **Budgets that bound no time.** Its backstop is "30 seconds past its limit". A solution or
  iteration limit has no time in it: a two-order day finds about 7,000 solutions a second, and
  another day may never reach its count. [ADR-184] decision 6 relies on a backstop for every budget
  and leaves it to this ADR.
- **A busy lane.** It says "The core never sends a second job to a busy lane". After an overrun it
  does. The core's timeout starts when it sends, and the lane's deadline when it hands the job to
  its worker, a moment later, so the core always gives up first. It may then send the lane's next
  job while the old worker is still being stopped.
- **A worker that dies.** It covers a worker that hangs, not one that crashes in a solve or can't
  load at all.
- **A body's size.** The contract caps the lists, but nothing capped the body, which is read into
  memory before any of it is checked. The core caps its own API's bodies ([ADR-140] decision 5).
- **Who fills the registry.** [ADR-131] decision 3 says `create_app()` does. A solve runs only in
  the worker, so a registry in the HTTP process would serve nothing.

The first three were settled on 2026-12-07, on #156's review and in #189.

## Decision

1. **Readiness is `GET /health/readiness`,** in the contract, beside `GET /health/liveness`.
   - It answers 200 with the liveness probe's body when every lane's worker has loaded. A worker
     running a solve has loaded, so readiness stays 200 during one.
   - While a worker is starting or being replaced, it answers 503 with the `Problem` code
     `LANE_NOT_READY`.
   - The development stack's health check asks it, and the core starts only once it passes.
2. **The backstop covers every budget.** The deadline is the budget's time limit plus the grace.
   For a solution or an iteration limit, it is the longest time limit [NFR-06] allows, 60 seconds,
   plus the grace. Past it, the worker is killed and replaced, and the call answers 504
   `SOLVE_TIMEOUT`. The grace and the 60 seconds come from configuration.
3. **A lane that can't take a job answers 503 `LANE_NOT_READY` at once.** That is a lane running a
   job, starting its worker or replacing it. The optimizer queues nothing: the core's queue is the
   only one ([BR-112]).
4. **A lane is busy until its job ends, not until its caller leaves.** A caller that disconnects
   doesn't free the lane, so no two jobs share a worker or its pipe.
5. **A worker that dies in a solve is replaced, and the call answers 500 `UNEXPECTED_ERROR`** as
   soon as its pipe closes, without waiting for the deadline.
6. **A worker that can't load is started again after a pause,** until one loads. That covers the
   first worker, a replacement, and a machine that can't start the process.
   - Each failure is logged at ERROR, and the lane stays not ready meanwhile.
   - The pause is 30 seconds unless configured otherwise, and ends at once when the lane stops.
7. **The worker fills the solver registry,** not `create_app()`. It loads the solvers before it
   reports that it is ready.
8. **A body over 2 MiB is refused with 413 `BODY_TOO_LARGE`,** counted as it arrives, so it is never
   held whole. The core's largest is about 0.65 MB, at 230 locations (200 orders, and two depots for
   each of 15 vehicles), so the cap is about three times that.

Decided on 2026-12-19, from #409's review. The rest of [ADR-051] and [ADR-131] stands.

## Consequences

- **Easy:** no solve runs longer than 60 seconds plus the grace, whatever its budget.
- **Easy:** the core reads every one of these answers as a failure it already handles: 504 as an
  overrun, and 503 and 500 as the optimizer being unavailable.
- **Easy:** a replacement that fails to load once doesn't keep solving down until someone restarts
  the service. Docker doesn't restart an unhealthy container.
- **Hard:** an overrun usually also fails the next queued job, which the dispatcher requests again.
  The core claims the lane's next job at once, and it meets a lane still loading its new worker,
  which would take it about a second later. On a developer's Windows laptop, a worker took 1.3
  seconds to load OR-Tools, measured on 2026-12-19.
- **Cost:** a second health operation in the contract.
- **Risk:** with a broken image or a missing library, no retry helps, and the service logs an ERROR
  at every pause until someone replaces the image.

## Alternatives considered

- **Keep `/ready` and log it at DEBUG too.** Rejected: [ADR-164]'s rule would need an exception for
  one path.
- **No backstop for a solution or iteration limit.** Rejected: the end-to-end tests solve under a
  search budget ([NFR-175]), and one that never reaches its count would hold the lane for good.
- **Queue a job that finds the lane busy.** Rejected: the core would time out on a job that then
  runs for nobody, and two queues hold one lane's work.
- **Wait for the new worker instead of answering 503.** Rejected: the wait would count against the
  core's timeout, which started when it sent.
- **Never start again a worker that can't load.** Rejected: a broken image fails at startup, but a
  replacement runs the same image that already loaded once, so its failure is likely to pass.
- **FastAPI's own `max_body_size`.** Rejected: it answers in plain text, with no `Problem` and no
  trace ID.

## Revisit when

- The core's jobs fail with 503 in the pilot or the load test. Then the core could retry once, or
  the lane could wait a bounded time for its new worker.
- The re-optimization lane is built: readiness then waits for two workers.

[ADR-051]: ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[ADR-131]: ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-184]: ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md
[BR-112]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[NFR-06]: ../requirements/requirements.md#nfr-06
[NFR-175]: ../requirements/requirements.md#nfr-175
