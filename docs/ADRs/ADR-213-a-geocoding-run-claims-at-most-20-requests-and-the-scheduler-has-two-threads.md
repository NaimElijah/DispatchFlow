# ADR-213: A geocoding run claims at most 20 requests, and the scheduler has two threads

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

The geocoding job ([#208][ISSUE-208]) is `@Scheduled` with a 10-second fixed delay. Each run claims
the due requests of the outbox in one transaction, then looks each one up outside any transaction
(ADR-129), and records each in a transaction of its own (DL §12). As built first, a run claimed
everything left of the day's 1,000 lookups (NFR-135), as #208's step 1 said. The review of
[PR #446][PR-446] found three faults in that:

- **It holds up the other jobs.** Spring Boot's scheduler has one thread by default, and the event
  registry's retries and Modulith's staleness check run on it every minute ([ADR-166]). A geocoder
  that accepts calls but doesn't answer costs its 10-second read timeout per request, so 90 waiting
  customers would hold the thread for 15 minutes. [ADR-187] kept the solve workers off `@Scheduled`
  for this reason, reasoning from that one thread.
- **A restart wastes the day.** A claim counts every request it takes before any lookup. If a run
  claims 1,000 and the core restarts after 50, the other 950 wait until the next Israel day.
- **A long run outlives its own claim.** A claimed request comes due again 15 minutes after its try
  (FR-64). A run longer than that would meet its own first requests again in the next run.

## Decision

Decided on 2026-12-22. This extends [ADR-187].

1. **A run claims at most 20 requests**, `GeocodeCustomersChange.REQUESTS_PER_RUN`, and fewer when
   less is left of the day's cap. The next run takes the rest 10 seconds later. At the geocoder's and
   OSRM's worst timeouts, 20 requests end well inside 15 minutes, and a restart loses at most 20 of
   the day's tries.
2. **Spring Boot's scheduler has two threads**, `SchedulingConfiguration.SCHEDULER_THREADS`, set by a
   `ThreadPoolTaskSchedulerCustomizer` beside the application executor's cap, and checked by
   `SchedulingConfigurationTest`. With a hanging geocoder the small claim alone still holds a thread
   for minutes; the second keeps the event registry's retries and Modulith's check running.
3. **The solve workers stay off `@Scheduled`.** [ADR-187] decision 1 stands: a solve would hold one
   of the two threads for its whole length, and the watchdog and the other jobs would share the
   other.

## Consequences

- **Easy:** a restart loses at most 20 of the day's tries, and a hanging geocoder no longer stops
  the event registry's retries. `SolveLaneWorkers`' Javadoc speaks of the scheduler's two threads,
  and `GeocodeCustomersSchedule`'s of a claim's locks ending when the claim commits.
- **Hard:** two scheduled jobs can run at once, so no job may assume it runs alone. Today's never
  meet on a row: the event registry's retries take only failed publications, its purge only
  completed ones and Modulith's staleness check only those still in flight, and the geocoding job
  alone claims from its outbox.
- **Cost:** a backlog of 1,000 requests takes 50 runs, about 10 minutes when the providers answer at
  once, and one more claim transaction for every 20 requests.
- **Risk:** with the geocoder hanging, one thread is still held for minutes per run, so a third job
  that can run long would meet the same fault. The second revisit trigger below watches for it.

## Alternatives considered

- **Claim everything left of the day**, as #208 first said. Rejected for the three faults above.
- **One request per claim.** Rejected: it opens a transaction and takes the day's lock per request,
  for no gain over 20 that end within the retry spacing.
- **The geocoding job on a thread of its own**, an `ApplicationRunner` loop as the solve workers
  have. Rejected for the Alpha: it adds a lifecycle to stop and test, while two scheduler threads
  and a small claim already keep the other jobs running.
- **`spring.task.scheduling.pool.size=2` in `application.properties`**, as the review suggested.
  Not taken: a customizer with a named constant sits beside the executor's cap, which is set the
  same way, and a unit test can build the scheduler and read its pool.

## Revisit when

- A load test (NFR-10) or the logs show a geocoding run lasting more than a few minutes, or the
  other jobs waiting for a thread.
- A third scheduled job that can run long is added.
- `spring.threads.virtual.enabled` is turned on, under which Spring Boot builds an unpooled scheduler
  and the pool size no longer applies.

[ADR-166]: ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[ADR-187]: ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
[ISSUE-208]: https://github.com/NaimElijah/DispatchFlow/issues/208
[PR-446]: https://github.com/NaimElijah/DispatchFlow/pull/446
