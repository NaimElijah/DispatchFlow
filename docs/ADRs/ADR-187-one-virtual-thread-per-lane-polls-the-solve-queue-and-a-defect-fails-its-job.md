# ADR-187: One virtual thread per lane polls the solve queue, and a defect fails its job at once

- **Status:** Accepted; extended by ADR-213; amended by ADR-198 and ADR-214
- **Date:** 2026-12-10

## Context

[#184] queues a daily solve job, and nothing takes it off the queue: the plan stays *solving*.
[#197] builds the daily lane's worker. `RunSolveJob`'s Javadoc specifies its step: claim the oldest
queued job, build its request and matrix, start the search, call the optimizer outside any
transaction, and end the job ([DL §9.2][DL-9-2], [ADR-051]). Several questions that step leaves
open needed an answer before it could be built:

- **What runs the step, and when it stops.** The core's jobs are `@Scheduled` or, at startup, an
  `ApplicationRunner` ([ADR-133], core `CLAUDE.md`). Spring's scheduler runs every `@Scheduled` job
  on one shared thread, so a 45-second solve there would hold back the event registry's retries
  and #205's 15-second watchdog. Under the `test` profile no worker may run: a live worker in the
  shared integration-test context would claim the jobs a test queued.
- **How an idle worker learns of a new job.** No event marks a queued job: `SolveJob` raises only
  `SolveSucceeded` and `SolveFailed`. [NFR-07] gives a re-optimization 30 seconds at the 95th
  percentile from request to preview, against its 20-second limit, so the wait in the queue
  matters.
- **Whether the claim takes the lane's lock.** `RunSolveJobChange.claim`'s Javadoc says it does;
  `JpaSolveJobRepository.claimNext` takes only `FOR UPDATE SKIP LOCKED` on the job's row, as
  `data-model.md` and [TS §6][TS-6]'s queue row describe.
- **What a defect does to its job.** #197's step 9 left a job an unexpected exception stopped
  claimed until #205's watchdog fails it. #205 is a stretch ticket. Until it lands, such a job
  keeps its plan *solving* until the database is reset, which [BR-32] means to prevent ("No plan
  stays `solving`"). Before #113 and #210 land, every solve reaches such a defect, in Fleet's
  unbuilt facts.
- **Logging a defect without personal data.** The worker logs; the application layer can't
  ([ADR-164] decision 11). An exception's message may quote an address or a name ([NFR-19]).
  `ValueFreeException` keeps an exception's types and frames and drops every message ([ADR-170]),
  but it is package-private in `web`, which no module may use ([ADR-140]).
- **The defaults of the four configured solve values** ([ADR-121] decision 1). [BR-120] and
  [BR-115] give starting values for three. Whether breaks are reserved has none: [FR-81] and
  [BR-105] are *Should*, the ARD names no break at all, and [Q-39] kept that priority.
- **What stands in for the adapters not built yet.** The optimizer's client ([#198]), OSRM's
  travel times ([#178]), the stored matrices ([#191]), the orders' views ([#196]) and the service
  area ([#208], [#209]) have no adapter. The four api and spi services the request needs, `FleetFactsService`,
  `OrdersForDateService`, `ServiceAreaCheckService` and `ExecutionFactsService`, still throw
  `To Be Implemented.`, and [ADR-140] decision 10 wires no throwing body.

## Decision

Decided on 2026-12-10.

1. **One virtual thread per lane runs the worker's step.**
   - The worker is `planning.adapter.in.job.SolveLaneWorkers`, an `ApplicationRunner` that starts
     one virtual thread for each of its lanes, the daily lane alone until the re-optimization's
     ticket adds its own. Each thread calls `RunSolveJob.runNext` in a loop. After a job, the
     thread claims the next at once.
   - It is a `DisposableBean`: on shutdown it stops each loop, interrupts its thread and waits up
     to 5 seconds. The step it cuts short fails its job as *interrupted* where it can still
     write, and is logged at WARN, since a deploy is no defect; a job it can no longer fail stays
     started until #205's startup recovery fails it ([BR-74]).
   - An `Error` other than an `AssertionError` is no defect of a job: it ends its thread, which
     logs the stop at ERROR with the lane, value-free. The lane runs again once the core restarts.
   - Each step makes a fresh trace ID with `TraceIds.fresh()`, puts it in the MDC, and runs as
     `CallContext.serverStep("runSolveJob", traceId)`.
   - Not `@Scheduled`, which would hold the scheduler's one thread for a whole solve. Not a
     `SmartLifecycle`, which starts before any `ApplicationRunner`: #205's recovery must run to its
     end before the first claim, in the same `run` that then starts the threads ([BR-74]).
2. **A property turns the worker off.** `dispatchflow.solve-worker.enabled` is `true` by default and
   `false` in `application-test.properties`. An integration test calls `runNext` itself. #204's
   optional tagged test with the real optimizer turns it on through this property.
3. **An idle worker polls its queue every second.** An empty lane pauses its thread for
   `IDLE_PAUSE`, 1 second. A failure that names no job, such as the database being unreachable at
   the claim, pauses it for `FAILURE_PAUSE`, 30 seconds, so an outage logs one line every 30
   seconds rather than every second. The pause is injected, so no test sleeps.
4. **The claim takes no lane lock.** The lane's lock guards what `LaneCapacity` reads: at most 5
   queued jobs ([BR-112]), and a plan holding a queued or started job ([BR-38]). A claim moves a
   job from queued to started within one plan, so a `requestSolve` that races it can only read a
   fuller queue than there is, and refuse sooner, never later. The claim locks one job row and no
   plan row, so it can't deadlock with `RequestSolveChange`, which takes the lane's lock and then
   the plan's row ([ADR-162] decision 6). `RunSolveJobChange.claim`'s Javadoc is corrected. It
   reads the plan's date alone, never the plan whole, so a plan whose stored state its load check
   refuses fails its job after the claim (decision 5) rather than every claim of its lane.
5. **A defect fails its job at once.** An exception `RunSolveJob`'s step doesn't name, after the
   claim, is a defect: the screens' update after the claim's commit among them, and the
   assembler's `StaleVersion` when the orders changed through each of its three reads.
   - The step tries to fail the job as *interrupted*, in a transaction of its own, and tells the
     open screens. It then throws `SolveJobDefect`, which carries the job's ID. A failure of that
     attempt joins the defect as a suppressed exception, and the job stays claimed until #205's
     watchdog fails it.
   - The worker logs the defect at ERROR with a `job` key and the cause value-free. A request the
     optimizer refused fails its job as `REQUEST_REFUSED` and is logged the same way, with the
     optimizer's `code`, which is refused unless it is a code, capitals, digits and underscores,
     so no value the optimizer echoed reaches the line through it. When the write failing the
     job fails too, the defect keeps the refusal as its cause.
   - `SolveFailureReason.INTERRUPTED` now covers an error in the core's own step as well as a
     restart. [FR-65] already shows both as *timed out or interrupted*.
   - This amends #197's step 9, which left the job claimed until the watchdog.
6. **`ValueFreeException` moves beside `TraceIds`,** to `shared.adapter.in.web`, and becomes
   public, so any adapter can log an exception value-free. On the lines that carry it, the logs'
   `error.type` is now `com.dispatchflow.shared.adapter.in.web.ValueFreeException`. This amends the
   class name in [ADR-170] decisions 1 and 6; what the stand-in keeps and drops is unchanged.
7. **The four configured values have defaults in `application.properties`.** The keys are
   `dispatchflow.solve.door-window-rate=5` ([BR-120]), `dispatchflow.solve.lateness-rate=5` and
   `dispatchflow.solve.moved-stop-cost=5m` ([BR-115]), and `dispatchflow.solve.breaks-reserved=false`.
   - Breaks are not reserved in the Alpha. The ARD names none, [FR-81] and [BR-105] are *Should*,
     and #222's demonstration day expects no order dropped for its shift.
   - `BoundSolveConfiguration`, in `planning.adapter.out.config`, binds them once at startup, so a
     value `SolveConfiguration.Values` refuses stops the start.
   - Each environment variable, `DISPATCHFLOW_SOLVE_DOORWINDOWRATE` and its siblings, is listed with
     no value in `infra/deploy/.env.example` and commented out in the core's, since a variable set
     empty hides its default and stops the start. `compose.dev.yaml` carries each default, which
     the stack's static check compares with `application.properties`.
   - The moved-stop cost needs its unit: a bare number, which Spring Boot would read as
     milliseconds, stops the start.
8. **The stand-ins of the solve path,** each a `@StandInOnly` component whose Javadoc names the
   ticket that replaces it ([ADR-140] decision 10):
   - `RouteOptimizerStandIn` answers a solve or a re-optimization as *optimizer unavailable*, which
     is the port's own answer for an unreachable optimizer, and logs one WARN line naming #198.
     `solvers()` throws `OptimizerUnavailable`.
   - `TravelTimesStandIn` throws `RoadNetworkUnavailable`. No straight-line adapter is built in main
     code (#197's decision of 23 November); the tests' own `@Primary` fake answers there, and so
     in `just core-run`, which runs under `dev` with the tests' configuration.
   - `StoredMatricesStandIn` stores nothing and finds nothing, so every daily solve builds its
     matrix.
   - `OrdersViewsStandIn` and `ServiceAreasStandIn` throw.
9. **A class a built use case needs is wired before all its bodies are built.** `FleetFactsService`,
   `OrdersForDateService`, `ServiceAreaCheckService` and `ExecutionFactsService` join their modules'
   configurations, and so do `SolveRequestAssembler` and `RunSolveJobChange`, whose re-optimization
   and evaluation bodies stay unbuilt. Each unbuilt body still throws `To Be Implemented.`; a solve
   that reaches one fails as *interrupted* (decision 5). This amends [ADR-119] decision 4's
   "nothing is wired" and [ADR-140] decision 10's "a throwing body is never wired" for these
   classes. The tickets that build each body ([#113], [#196], [#209], [#210], [#211], and the
   re-optimization's) change no wiring.
10. **Each solve job keeps its objective and its stats** ([NFR-11]). A succeeded daily job keeps
    its objective's seven terms and the solve's stats; a failed job keeps the stats when the
    optimizer answered. The database checks which phase may hold which, as it checks each phase's
    times, and so does the job's load check; a re-optimization may keep stats once it ends, so its
    ticket needs no migration for them. The database also checks that each group is whole and that
    the count and the search time are not negative, and a unique index keeps one unfinished daily
    job per plan, as `solve_job_one_reoptimization_per_plan` does for [BR-38].
11. This extends [ADR-051], [ADR-121] decision 1, [ADR-133], [ADR-140] decision 1, [ADR-162]
    decision 6 and [ADR-164] decision 3 as [ADR-170] amended it, whose value-free lines now
    include the worker's, and amends [ADR-119] decision 4, [ADR-140] decision 10 and [ADR-170]
    decisions 1 and 6.

## Consequences

- **Easy:**
  - a queued job starts within a second, and a job left queued by a restart is found the same way
    ([NFR-12]);
  - no plan stays *solving* because of a defect in the core's own step, whether or not #205 lands;
  - the tests never meet a running worker, and #204's tagged test turns one on with one property;
  - every adapter logs an exception the same value-free way;
  - each later ticket replaces one stand-in or builds one body and touches no wiring.
- **Hard:**
  - an idle core runs one claim per lane every second: an indexed `SELECT … FOR UPDATE SKIP
    LOCKED` that finds nothing;
  - *interrupted* now covers two causes, so the reason alone doesn't say whether a restart or a
    defect ended a job. The ERROR line with the job's ID does;
  - until #113, #210 and #211 land, every solve on `just dev` or `just core-run` ends as
    *interrupted*, with an ERROR line;
  - until #205 lands, a restart can leave a job started, and its plan *solving*, when the step
    it cut short could no longer write;
  - an `Error` other than an `AssertionError` stops its lane until the core restarts, though
    `/actuator/health` stays up; the ERROR line names the lane.
- **Cost:** this ADR, the worker and its tests, the move of `ValueFreeException`, and the five
  stand-ins with their tests.
- **Risk:**
  - a defect that recurs on every job fails each queued job in turn, with one ERROR line each.
    The queue holds 5 at most ([BR-112]), and the lines name the jobs;
  - a queued job whose own row its load check refuses fails every claim of its lane, one ERROR
    line naming the lane every 30 seconds, until the row is repaired. V15 checks each phase's
    columns, so only a write past the schema can store such a row, and the claim reads the
    plan's date alone, so a damaged plan fails its own job instead.

## Alternatives considered

- **`@Scheduled` with a fixed delay.** Rejected: it would hold Spring's one scheduler thread for a
  whole solve, delaying the watchdog that must end an overrunning solve ([BR-32]).
- **A `SmartLifecycle`.** Rejected: it starts before any `ApplicationRunner`, so #205's recovery
  could not finish before the first claim.
- **A wake-up signal**, from an in-process call after `requestSolve` commits or from PostgreSQL's
  `LISTEN`/`NOTIFY`. Rejected: no event marks a queued job, so it needs a new event or port, or a
  connection held outside the pool, and still a poll for the jobs a restart left queued. One second
  is under a tenth of the slack [NFR-07] leaves a re-optimization.
- **A 5-second poll.** Rejected: up to half of that slack.
- **Leave a defect's job claimed until the watchdog** (#197's step 9). Rejected: #205 is a stretch
  ticket, and until it lands the plan would stay *solving* until the database is reset.
- **A new failure reason for a defect.** Rejected for now: it changes [FR-65], the client contract
  and both apps, for a case the ERROR line already names.
- **The optimizer's stand-in throws** (the comment on #197 of 28 November). Rejected: a solve that
  reaches it would end as a defect rather than as the *optimizer unavailable* the real adapter
  answers when the optimizer can't be reached.
- **Breaks reserved by default.** Rejected for the Alpha: 45 minutes less on every shift of 6 hours
  or more, for a *Should* the ARD leaves out, and drops the demonstration day isn't tuned for.

## Revisit when

- [Q-39]'s reading of the law, before the pilot, makes breaks a duty: set
  `dispatchflow.solve.breaks-reserved=true`.
- A measured [NFR-07] shows the queue's wait matters: consider `LISTEN`/`NOTIFY`.
- The core runs as more than one instance, which [NFR-14]'s single VM rules out today: each
  lane's worker must then hold a lock across instances, such as a session advisory lock, or two
  daily jobs run at once against [ADR-051].
- #178 has not merged by 13 December 2026: build a straight-line `dev` adapter in main code,
  about half a day (#197's decision of 23 November).
- #205 lands: its recovery runs first in `SolveLaneWorkers.run`, and fails the jobs a shutdown
  left started.
- A queued job's damaged row stops a lane in practice: fail the row by its ID, without loading
  it, in a transaction of its own.
- The dispatchers need to tell a defect from a restart on screen: add a failure reason.

[#113]: https://github.com/NaimElijah/DispatchFlow/issues/113
[#178]: https://github.com/NaimElijah/DispatchFlow/issues/178
[#184]: https://github.com/NaimElijah/DispatchFlow/issues/184
[#191]: https://github.com/NaimElijah/DispatchFlow/issues/191
[#196]: https://github.com/NaimElijah/DispatchFlow/issues/196
[#197]: https://github.com/NaimElijah/DispatchFlow/issues/197
[#198]: https://github.com/NaimElijah/DispatchFlow/issues/198
[#208]: https://github.com/NaimElijah/DispatchFlow/issues/208
[#209]: https://github.com/NaimElijah/DispatchFlow/issues/209
[#210]: https://github.com/NaimElijah/DispatchFlow/issues/210
[#211]: https://github.com/NaimElijah/DispatchFlow/issues/211
[ADR-051]: ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[ADR-119]: ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-133]: ADR-133-a-startup-step-is-a-job-and-access-declares-one.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-162]: ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-170]: ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
[DL-9-2]: ../architecture/domain_layer/domain_layer_design.md#92-solvejob
[TS-6]: ../architecture/tech_stack.md#6-core-service-java
[BR-32]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-38]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-74]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-105]: ../requirements/requirements.md#routing-constraints
[BR-112]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[BR-115]: ../requirements/requirements.md#solving-dropping-and-validation
[BR-120]: ../requirements/requirements.md#solving-dropping-and-validation
[FR-65]: ../requirements/requirements.md#daily-planning
[FR-81]: ../requirements/requirements.md#fleet-depots-and-shifts
[NFR-07]: ../requirements/requirements.md#nfr-07
[NFR-14]: ../requirements/requirements.md#nfr-14
[NFR-11]: ../requirements/requirements.md#nfr-11
[NFR-12]: ../requirements/requirements.md#nfr-12
[NFR-19]: ../requirements/requirements.md#nfr-19
[Q-39]: ../requirements/requirements.md#open-questions
