# DispatchFlow — Optimization engine

`src/backend/optimizer` serves three operations: `GET /health/liveness`, `GET /health/readiness` and
`POST /v1/solve`, which runs a daily solve in a separate worker process (see
[The solve endpoint](#the-solve-endpoint) and [The lane and its worker](#the-lane-and-its-worker)).
Its `domain` package holds the
domain for daily solves and re-optimizations ([code-structure.md](code-structure.md#srcbackendoptimizer)):
- `Problem`, with `validate` (the feasibility validator), `cost` (the objective, a `Cost` of seven
  terms, of which `orphaned_stops` and `moved_stops` are the route-stability cost the objective
  charges, leaving out an unroutable stay-on stop, [ADR-113](../ADRs/ADR-113-route-stability-is-its-own-cost-the-rules-read-a-problem-through-a-protocol-and-untimed-outputs-are-documented.md))
  and `explain_drop` (the drop reasons);
- `ProblemFactory.daily` and `ProblemFactory.reoptimization`, `Solution`, `TravelTimeModel` and
  `PenaltyScale`.

`ProblemFactory.reoptimization` takes a live day's facts and applies
[ADR-050](../ADRs/ADR-050-re-optimization-conventions-live-only-in-the-python-problem-factory.md)'s
six conventions. It writes them into the `Problem`'s vehicles and into an optional `ReoptContext`,
which a daily `Problem` lacks
([ADR-105](../ADRs/ADR-105-a-re-optimizations-problem-carries-its-conventions-and-only-a-vehicle-that-is-out-has-no-driver.md)).

`Problem`'s methods delegate to `feasibility`, `objective` and `drops`, which read the problem through
the `ProblemView` protocol and never import `problem`; the parts a problem holds are in
`problem_parts`
([ADR-113](../ADRs/ADR-113-route-stability-is-its-own-cost-the-rules-read-a-problem-through-a-protocol-and-untimed-outputs-are-documented.md)).

Of the use cases, only `Solve` runs it so far. The `application` package is declared ahead of its milestones, and only
partly built
([ADR-119](../ADRs/ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md)):
the `Solver` protocol and its `SearchResult`, `SolverRegistry`, `Budget` (the alias over `TimeLimit |
IterationLimit | SolutionLimit`), the `Stopwatch` protocol and the errors in `ports.py`, the requests
and outcomes, and five use cases, `Solve`, `Reoptimize`, `Evaluate`, `Baseline` and `ListSolvers`.
A request the service can't run raises `UnknownSolverError` or `UnsupportedBudgetError`, and a search
that returns no solution raises `SearchFailedError` with its `SearchFailure`, which the use case
answers as `Failed`.

`Solve` and the `SolverRegistry` are built, and `POST /v1/solve` runs them:

- the registry finds a solver by name, with no default, and refuses two solvers of one name when
  it is built;
- `Solve.run` builds the daily problem with `ProblemFactory.daily`, gets the named solver, and
  searches cold under the request's budget and seed. A time limit reaches the solver less
  `VALIDATION_ALLOWANCE_SECONDS`, 0.5 s, so validation runs inside the limit
  ([ADR-051](../ADRs/ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md),
  TS §7.2), and the stats carry the budget as the request sent it. A limit no longer than that is
  refused with `UnsupportedBudgetError`;
- `validate` judges whatever the solver returns. `cost` scores a solution it accepts, and
  `explain_drop` gives each unserved order its reason, so the answer is `Solved`, with the excluded vehicles, `Rejected` or
  `Failed`;
- `adapters/outbound/clock`'s `MonotonicStopwatch` times the search on `time.perf_counter`.

Every other body that would do work raises `NotImplementedError("To Be Implemented.")`.

## The solve endpoint

`adapters/inbound/http` serves `contracts/optimization-api/v1` through the models
`just optimizer-gen` writes
([ADR-195](../ADRs/ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md)):

- `mapping.py` turns a `DailyRequest` into the application's request. It decodes each matrix from
  base64 little-endian `int32`, reading −1 as no road, and a matrix of the wrong size raises
  `InvalidProblemError`;
- `responses.py` turns the outcome into a `SolveOutcome`: `SOLVED` with its routes, unserved orders
  and excluded vehicles, `REJECTED` with its violations, or `FAILED` with its reason. Every time it
  sends is whole seconds, and a time that isn't raises `NotWholeError`, as a NaN or infinite number raises `NotFiniteError`;
- `problems.py` answers every error as the contract's `Problem`, `application/problem+json` with a
  `code` and the request's trace ID:

  | Status | `code` | When |
  |---|---|---|
  | 400 | `INVALID_REQUEST` | The body breaks the contract, a value of another JSON type or a null for an optional field included. `errors` names each failing item, at most 100, by the core's item codes and a JSON Pointer, with a bound as `params.value`, or a list's as `params.min` and `params.max`, and never the refused value |
  | 422 | `UNKNOWN_SOLVER`, `UNSUPPORTED_BUDGET`, `INVALID_PROBLEM` | The registry holds no such solver, the solver can't honour the budget, or the problem is malformed |
  | 413 | `BODY_TOO_LARGE` | The body is over 2 MiB, which `body_limit.py` counts as it arrives |
  | 404, 405 | `NOT_FOUND`, `METHOD_NOT_ALLOWED` | No route serves the path or the method |
  | 500 | `UNEXPECTED_ERROR` | A defect: a solution of the wrong shape, a time that isn't whole, a worker that died during the solve, or any other error |
  | 503 | `LANE_NOT_READY` | The lane runs another solve, or its worker is starting or being replaced |
  | 504 | `SOLVE_TIMEOUT` | The solve passed its deadline, and its worker was killed |

  No answer quotes the problem's contents, and a 500 is logged by the error's type alone (NFR-19,
  [ADR-165](../ADRs/ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md)).
  The route turns any error it didn't expect into one a handler inside the app answers, because
  Starlette's outermost handler re-raises and uvicorn would log the error again with its message.

### The lane and its worker

A solve never runs in the HTTP process, so the probes answer during one. The app's lifespan starts
one `Lane`, `daily`, and stops it
([ADR-051](../ADRs/ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md),
[ADR-199](../ADRs/ADR-199-a-lanes-backstop-covers-every-budget-a-busy-lane-answers-503-and-readiness-waits-for-the-worker.md)):

- `adapters/inbound/worker/target.py` is what the worker process runs. It loads the solvers once,
  reports ready, and then answers one job at a time over a pipe. It is started with `spawn` and
  loads neither FastAPI nor Pydantic;
- `adapters/inbound/worker/lanes.py` is the HTTP process's side. The lane reuses its worker for
  every job and refuses a job it can't take at once: the core's queue is the only one;
- a job's deadline is its time limit plus a grace, `DISPATCHFLOW_SOLVER_GRACE_SECONDS`, 30 unless
  set. A solution or iteration budget bounds no time, so it counts as
  `DISPATCHFLOW_SOLVER_LONGEST_LIMIT_SECONDS`, 60 unless set;
- a worker that passes the deadline, or dies, is replaced, and the lane takes no job until the new
  one has loaded. A worker that can't load is started again after a pause,
  `DISPATCHFLOW_SOLVER_RESTART_PAUSE_SECONDS`, 30 unless set, and each failure is logged at ERROR;
- a caller that leaves doesn't stop its solve, and the lane stays busy until that ends.

`GET /health/readiness` answers 200 once the worker has loaded, during a solve too, and 503
`LANE_NOT_READY` otherwise. The development stack's health check asks it, and its core waits for it.

[ADR-098](../ADRs/ADR-098-the-validator-works-in-double-precision-with-a-tolerance.md) fixes the
validator's numbers.

One solver implements the port: `OrToolsSolver`, in `adapters/outbound/solvers/ortools/`, on
OR-Tools 9.15 ([ADR-005](../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md)).
It routes a daily problem's routable orders within each usable vehicle's weight and volume capacity
(BR-05) and within time, and drops what doesn't fit:

- its arc cost is the search's upper bound on travel, in whole seconds rounded up, and a pair with
  no road costs more than the longest date, so the time dimension forbids it;
- its time dimension adds each stop's service to that upper bound, both rounded up, and lets a
  vehicle wait. Every window is a hard range rounded inward, leave-at-door ones included
  ([ADR-188](../ADRs/ADR-188-the-alphas-or-tools-solver-treats-every-time-window-as-hard.md)).
  A route leaves no earlier than `earliest_departure`, which holds the departure allowance (FR-67),
  and is back by the earlier of `shift_return_limit`, which holds the break reserve (BR-105), and
  its end depot's closing: the validator's own definitions. Since the validator leaves at that
  departure and re-times no leg above the upper bound, it accepts the times the search planned
  (FR-322, [ADR-048](../ADRs/ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md)). A vehicle whose empty route already
  breaks those bounds stays out of the model;
- its two capacity dimensions are in grams and millilitres, with demands rounded up and capacities
  down, each within `LOAD_SLACK` of a whole unit, so a load within a gram or a millilitre per order of a
  capacity may be refused;
- each routable order is optional at the drop penalty the problem holds for it, rounded up, and
  each vehicle used costs the fixed cost (FR-21), on the arc costs' scale of seconds. A pinned
  order may ride only a vehicle that honours its pin, or be dropped (FR-91). The solution lists as
  dropped every order on no route, and `explain_drop` gives each its reason (#176). An order whose
  window holds no whole second of the date stays out of the model and is dropped. Two reasons can
  mislead: a leave-at-door order dropped only for its window is reported as displaced or shift
  ([ADR-188](../ADRs/ADR-188-the-alphas-or-tools-solver-treats-every-time-window-as-hard.md)), and so
  is one whose window is narrower than a second, which only research inputs send. A day with no
  usable vehicle, or none whose empty route fits its time bounds, drops every order without
  building a model, since OR-Tools aborts the process on a model with no vehicle;
- its first heuristic is path cheapest arc. With every order droppable, its first solution may
  leave out an order that fits (on 254 of 2,000 small planted days), and ten solutions served them
  all.
  OR-Tools' CP-SAT fallback is off;
- it refuses a re-optimization's problem, and a warm start, with "To Be Implemented."
  ([ADR-132](../ADRs/ADR-132-unbuilt-bodies-say-to-be-implemented.md));
- its search is guided local search on one thread, which reads no seed, and it refuses an
  iteration budget. With drops it never runs out of moves, so it also stops after 10,000 failures
  without a new solution, under either budget, and returns its best solution so far
  ([ADR-194](../ADRs/ADR-194-with-drops-the-or-tools-search-also-stops-after-10000-failures-without-a-new-solution.md)).

An import-linter contract keeps OR-Tools in that adapter. `alns` and `nearest_neighbour` are
declared, empty ([ADR-130](../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md)).

The decided design is in
[domain layer design §4.9](domain_layer/domain_layer_design.md#49-optimization-python) (`Problem`,
`ProblemFactory` and the drop penalty) and
[§10.2](domain_layer/domain_layer_design.md#102-one-travel-time-model-in-python) (the one
travel-time model), and in [tech stack §7](tech_stack.md#7-optimization-service-python) (the tools,
the hexagon and the process model). The ADRs cover:

- the solver port
  ([ADR-004](../ADRs/ADR-004-pluggable-solver-port.md),
  [ADR-044](../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md),
  [ADR-184](../ADRs/ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md));
- the objective and re-optimization rules
  ([ADR-029](../ADRs/ADR-029-solver-objective-and-re-optimization-rules.md),
  [ADR-048](../ADRs/ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md),
  [ADR-049](../ADRs/ADR-049-drop-penalty-unit-k-scaled-by-priority.md),
  [ADR-100](../ADRs/ADR-100-k-covers-door-windows-outside-a-shift-and-no-vehicle-is-a-drop-reason.md),
  [ADR-113](../ADRs/ADR-113-route-stability-is-its-own-cost-the-rules-read-a-problem-through-a-protocol-and-untimed-outputs-are-documented.md));
- capacity ([ADR-061](../ADRs/ADR-061-capacity-is-weight-and-volume.md)) and the re-optimization
  conventions
  ([ADR-050](../ADRs/ADR-050-re-optimization-conventions-live-only-in-the-python-problem-factory.md));
- one worker per lane
  ([ADR-051](../ADRs/ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md),
  [ADR-199](../ADRs/ADR-199-a-lanes-backstop-covers-every-budget-a-busy-lane-answers-503-and-readiness-waits-for-the-worker.md));
- the matrix stored with each plan
  ([ADR-052](../ADRs/ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md));
- time ([ADR-088](../ADRs/ADR-088-israel-local-time-for-every-date-and-schedule.md));
- the DispatchFlow solver
  ([ADR-005](../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md),
  [ADR-092](../ADRs/ADR-092-the-alns-package-runs-our-solvers-outer-loop.md)) and the comparison
  study ([ADR-091](../ADRs/ADR-091-study-design-for-the-solver-comparison.md)).

Only the domain, the OR-Tools solver, `Solve`, the registry, the stopwatch, the HTTP adapter and the
daily lane are described as built. The other application bodies, the other
solvers and the operations the contract doesn't declare yet arrive with their milestones.
[The domain layer visual guide](domain_layer/domain_layer_visual_guide.md#8-the-python-optimization-domain)
draws the domain's modules and which imports which.
