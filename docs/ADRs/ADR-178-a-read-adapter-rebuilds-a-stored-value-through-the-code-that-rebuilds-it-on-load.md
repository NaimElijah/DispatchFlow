# ADR-178: A read adapter rebuilds a stored value through the code that rebuilds it on load

- **Status:** Accepted; amended by ADR-179
- **Date:** 2026-12-07

## Context

#214 builds Planning's read adapter, the first in the core: no class implements a `*Views` port yet.
[ADR-126] decision (6) has a query port read into its `View` records with JPQL constructor
expressions or native queries, never by loading aggregates.

The four views #214 builds carry domain values:
- `PlanWorkspaceView`: `DroppedOrder`, `Pin`, `Violation`, `ExcludedVehicle` and `Plan.Status`;
- `RouteView`: `RoutePlan`, `StopPlan`, `Withdrawal`, `LateOutcome`, `RouteLock`, `CheckState` and
  `Plan.Status`;
- `SolveProgressView`: `SolveJob.Phase`;
- `DatePlansView`: `Plan.Status`.

`ProposalPreviewView`, built later, adds `ReoptimizationProposal.State` and the drivers' changes.

Many of these are stored where an adapter in `planning.adapter.out.persistence` can't name them:
- `DroppedOrder`, `RoutePlan`, `StopPlan`, `Pin` and `Violation` are stored through package-private
  embeddables ([ADR-127] decision 3);
- `Plan.Status` and `SolveJob.Phase` are stored as a root's private kind enum and nullable fields
  (ADR-126 decision (9): "nothing outside the class sees the mapping").

The other modules have the same shape. Every non-record `@Embeddable` in a module's domain is
package-private, or private and nested in its root: Fleet has 1, Live Operations 2, Orders 2,
Planning 10 and Reporting 1. Fleet's `RosterView` (#210) holds `RosterEntry`, which is stored
through `StoredRosterEntry`.

ADR-126 decision (1) chose JPA so that no hand-written mapper exists. Every value a view carries is
a public record anyone may already build. Rebuilding one creates no aggregate, job or proposal, and
no view carries `SolveResult`, `ValidatedSolution`, `ValidationReport` or `Evaluation`.

A view reads several lists. `PlanWorkspaceView` alone takes about 7 queries: the plan with its
version, then its routes, stops, drops, excluded vehicles, pins and violations. The core's
connections pin READ COMMITTED for the advisory locks ([ADR-162] decision 6), so each statement sees
what was committed when it started. A solve committed between two of a view's queries would give the
screen routes from one version and stops from another, or lists from version 7 with version 8.

**Measured on 2026-12-07,** with Hibernate 7.4.13.Final against PostgreSQL 18.7, by two throwaway
integration tests in `planning.domain.plan`, as the core's `app` login. Eight cases, all green:
- `select d from Plan p join p.dropped d where p.id = :plan order by index(d)`, typed as the stored
  form, returns each element of an element collection. Each one's getter rebuilds a `DroppedOrder`
  equal to the loaded plan's, for a capacity, a time-window, a displaced and a missing-location
  reason.
- `select r.plan from Plan p join p.routes r … order by index(r)` returns `null` for a route with no
  stops, and a stored form equal to the loaded route's plan for each timed route.
- `select s.plan from Plan p join p.routes r join r.stops s … order by index(r), index(s)` returns a
  stored form equal to the loaded stop's plan for each of three timed stops.
- The same stop plans, selected beside other columns (`r.id, index(s), s.order, s.plan`), rebuild
  equal, and the session holds no entity afterwards: no `Plan` or `Route` was built.
- The plan's pins and violations, selected as their stored forms, equal the loaded plan's.
- `select cast(p.status as String)` returns the private kind's name, `READY`; a plain select returns
  it as an `Enum` with the same name.
- A read-only transaction that asks for REPEATABLE READ runs at `repeatable read`, with
  `transaction_read_only` on, despite the login's pin; one that asks for nothing runs at
  `read committed`.
- A command committed between two queries shows in the second under READ COMMITTED, the version
  moved by one, and doesn't under REPEATABLE READ.

Spring's `HibernateJpaDialect` 7.0.10 sets a transaction's isolation level on its connection, and
resets it to the previous level when the transaction ends, as best it can (read in its bytecode).
Hikari backs that up: it resets a connection whose level changed to the level the pool's first
connection reported, which the login's pin makes READ COMMITTED.

**Not measured:**
- a stop with no times;
- a value damaged in the database and read through a query;
- a plan of 200 stops;
- `SolveJob.Phase`'s and `ReoptimizationProposal.State`'s kinds, and a failed job's violations;
- a nested stored form, such as `ReoptimizationProposal.StoredChangedOrder`;
- another module's `api` read in-process inside a view's transaction;
- the level's reset on a pooled connection that the next transaction takes.

#214's tests cover the first, second, fourth and last (decision 8).

## Decision

Decided on 2026-12-07.

1. **Scope.** Decisions 2 to 4 and 8 bind each module's own read adapter over its own tables.
   Another module's data is not theirs: it comes through that module's `api` or `spi`, and only
   Reporting reads the SQL views another module publishes ([ADR-041], [DL §2.3][DL-23] rule 3).
   Decision 5 binds every service that holds a `*Views` port, Reporting's over those published
   views included.
2. **A value stored in an embeddable is read by selecting the embeddable in JPQL, alone or beside
   other columns, and calling its getter.**
   - The embeddable's type and that getter become public.
   - Its constructors stay package-private, beside the protected one Hibernate needs, and its fields
     stay private, so only its aggregate and Hibernate make one.
   - A stored form a view opens that holds a personal value implements `PersonalData`, as
     `StoredPreviewRow` does. Review checks it, since a personal value can sit in a plain `String`.
   - A view takes one query per list across the whole aggregate, never one per parent row.
   - For #214: `StoredDroppedOrder`, `StoredRoutePlan`, `StoredStopPlan`, `StoredPin` and
     `StoredViolation`.
   - This amends ADR-127 decision 3 for each stored form a view reads; the rest stay
     package-private. Decision 8 extends ADR-127 decision 1's tests to the views.
   - It amends ADR-126 decision (6), which named only constructor expressions and native queries.
3. **A sealed state stored in a root's own columns is rebuilt through a public static `ofStored` on
   its type, which the root's own getter calls too.**
   - The kind travels as its stored name, through `cast(… as String)`, and the kind enum stays
     private.
   - `ofStored` takes everything the root's getter builds the state from, and runs every check the
     root's load runs on it. So `SolveJob.Phase.ofStored` also takes the job's request time, and
     checks that the times are in order. It also takes a failed job's violations, which the view
     reads through `StoredViolation` in a query of their own (decision 2), and builds the failure
     through `SolveFailure.ofStored`.
   - An unknown name, or fields that don't fit the kind, are `StoredStateInvalid`. That is stricter
     than the load, which the migrations' CHECKs leave nothing to refuse there.
   - Only the module's domain and persistence adapter call an `ofStored`, which review checks, as
     for every `ofStored`.
   - For #214: `Plan.Status.ofStored` and `SolveJob.Phase.ofStored`. The proposal's preview later
     adds `ReoptimizationProposal.State.ofStored`, and opens the nested `StoredChangedOrder` by
     decision 2.
   - This amends ADR-126 decision (9) for these states: their columns appear on a public factory.
     The other way is a second mapping in the adapter, which ADR-126 decision (1) removed.
4. **A scalar column, or a public record stored as an embeddable, is selected by its path.**
   - A value with rules is built by its own public factory under `StoredStateInvalid.whileRestoring`.
   - Planning needs nothing opened for `WithdrawalCause` and `LateOutcome`, which are enum columns,
     or for `ExcludedVehicle`, a public record.
5. **A view reads one copy of the data.** An application service that reads a `*Views` port runs
   all of one view's queries in one read-only transaction at REPEATABLE READ:
   `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`.
   - The pin of ADR-162 decision 6 stays every other transaction's level, read-write or read-only:
     each leaves the isolation at its default. A view takes no advisory lock, and
     `OpenTransaction.require` refuses a read-only transaction, so ADR-162's reason for READ
     COMMITTED doesn't reach it.
   - Called inside another transaction, such a service joins it and keeps that transaction's level,
     so its queries can mix copies there. That holds while the transaction manager's
     `validateExistingTransaction` stays off, as it is: on, it would refuse the join.
   - PostgreSQL never refuses a read-only transaction at this level on the primary for a
     serialization failure, so a view needs no retry for one. [ADR-136]'s retry of a lock wait
     stays.
   - `TransactionRules` rule 12 checks both halves on every service's `@Transactional`, on the class
     or on a method: in a service that holds a `*Views` port, a read-only one asks for REPEATABLE
     READ, and every other one names no isolation level. A method's annotation replaces the class's
     whole, so each is checked. The 28 read-only services that hold a port ask for it, as declared
     skeletons whose bodies are still to be built, and so do the read-only `requestFor` methods of
     the two baseline changes. `ReconcileLateOutcomeServiceChange`, the third read-write service
     that holds one, has none. `TransactionTest` also checks the levels Spring resolves on the
     production services, so an annotation that carries `@Transactional` is held to the same.
   - This extends ADR-162, and ADR-129 decisions 4 and 8.
6. **No public way to rebuild** is given to `SolveResult`, `ValidatedSolution`, `ValidationReport` or
   `Evaluation`. They stay where [DL §13][DL-13] puts them.
7. **Two ArchUnit rules in `PersistenceRules` guard the stored forms.**
   - `storedFormsStayInsideTheirModule`: only the module's own `domain` and
     `adapter.out.persistence` packages depend on a stored form (a non-record `@Embeddable` declared
     in a `domain` package), and no class extends one, because a subclass could reach the protected
     constructor.
   - `storedFormsOpenNoWayToBuildOrChangeThem`: a stored form has no public constructor, no
     protected one with parameters, no field that isn't private, no public static method, and no
     public instance method that takes a value or writes one of its fields, `equals(Object)` aside.
   - Both read Java references in production code. JPQL text, reflection and test code stay review's,
     as ADR-126 leaves them.
8. **Each view method has a `*PersistenceIT`.** It writes through the aggregate's commands and its
   repository, then reads through the view. It covers:
   - every sealed variant, a failed job both with and without violations;
   - each missing embedded value, such as a route with no stops and a stop with no times;
   - a list reordered by a command before the read;
   - a distinct value in each column that shares a type with another, such as a job's times.

   One more test, with the first view, shows that a pooled connection reads at READ COMMITTED
   again after a view's transaction, both one that commits and one that throws. It compares
   `pg_backend_pid()` across the two transactions, since the pool need not hand back the same
   connection. pgjdbc 42.7.14 sets a level as the session's default, so after a view
   `default_transaction_isolation` reports its source as `session`, not `client`. So that test
   checks the level, and `DispatchFlowApplicationIT`'s check that the login pins it takes a
   connection no view has used. A value damaged through `@DatabaseOwner` SQL gives
   `StoredStateInvalid`, as its load does. Where a migration's CHECK forbids the damage, the test
   expects the database to refuse the write ([ADR-127] decision 1). For a root's own state the
   cases a test can reach are those `PlanPersistenceIT` and `SolveJobPersistenceIT` already damage:
   a plan's revision below 1, a job's times out of order, and violations that don't match the
   job's failure.

## Consequences

- **Easy:**
  - one mapping per value, so Hibernate's own columns drive both writing and reading;
  - the switch over each kind stays exhaustive, in the one class that owns it;
  - every module's read adapter follows the same rules;
  - each view sees one copy of the data, and so does any in-process read of another module's `api`
    it makes, which joins its transaction.
- **Hard:**
  - a stored form a view reads is visible to every class, and two tests, not the compiler, hold it
    inside its module and closed to builders and writers; a third holds each view to one copy, and
    every other transaction to the login's level;
  - a read-only transaction that reads several lists without a `*Views` port, or a view service
    joined into another transaction, still reads at READ COMMITTED. `SolveRequestAssemblerChange`
    reads a solve request's orders and fleet through other modules' answers so, and
    `ArrivalProjectionsService` reads Planning's published routes so;
  - two sealed states gain a public `ofStored`, whose parameters mirror their columns;
  - a view runs no root load check. So it doesn't check the rules that span rows or several columns
    and that only the load holds, such as a gap in a list, an order and attempt both served and
    dropped or dropped twice (BR-07), or a vehicle or driver on two routes. Such damage surfaces at
    the plan's next load, as an incident.
- **Cost:**
  - now: this ADR, the three rules and their fixtures, and the isolation attribute on 28 declared
    services and 2 methods;
  - in #214: five types and five getters made public, two `ofStored` factories, and the per-view
    ITs;
  - at run time: three more round trips per view's transaction, the driver asking the level, then
    setting REPEATABLE READ and setting it back.
- **Risk:**
  - a Hibernate upgrade could change how an embeddable, or an all-empty one, is selected. The
    per-view ITs run on every pull request, Dependabot's included, so they catch it before it
    merges;
  - if a connection kept REPEATABLE READ after a view, the next lock-then-read transaction on it
    would read stale counts (BR-112). Spring resets it, Hikari does where Spring could not, and
    decision 8's reset test guards it;
  - a write that copies a view's attribute would lock, then read a stale copy. Rule 12 refuses it.

## Alternatives considered

- **Rebuild each value from native rows in the adapter.** Rejected:
  - a second mapping of every sealed value;
  - the hand-written mapper that ADR-126 decision (1) removed;
  - a switch over strings that no compiler checks.
- **A public `ofStored` from columns on every value type, embeddables included.** Rejected:
  - it puts every table's columns on a public type, where decision 2 needs none for a value an
    embeddable holds;
  - same-typed columns, such as a weight and the largest weight capacity in `DropReason`'s 11, can
    be swapped by position. Decision 3 takes that risk for two states only, held by the order check
    and the distinct values of decision 8.
- **Hibernate builds a public read type through a package-private constructor.** Rejected:
  - it adds a domain type per value that exists only for a query, five in `planning.domain.plan`,
    which takes that package to 40 files, one short of [ADR-177]'s trigger;
  - passing an embeddable to a constructor expression was not measured.
- **Load the aggregate and read it.** Rejected by ADR-126 decision (6) and [DL §3.6][DL-36].
- **Planning only; each other module decides when it builds its views.** Rejected: Fleet's
  `RosterView` meets the same wall in #210, and two patterns for one problem would need another ADR
  to reconcile.
- **Stay at READ COMMITTED, read the version first and last, and read again if it moved.** Rejected:
  retry code in every view adapter, and a view can still mix two copies between the checks.
- **Leave the isolation level to each view adapter.** Rejected: the mixed copy is the same in every
  module, so the answer is too.

## Revisit when

- A view needs a value Hibernate can't select whole, such as one that only a native query can
  compute.
- A view must show damage that only a load check finds, such as a gap in a list.
- A query service needs an advisory lock: lock, then read, needs READ COMMITTED (ADR-162).
- A read-only use case outside decision 5 must see one copy across several reads, such as a solve
  request's orders and fleet. A read-only transaction takes REPEATABLE READ with no serialization
  failures, so decision 5 can widen to it.
- A read-write use case must see one copy across several reads. It reads at READ COMMITTED, and
  REPEATABLE READ would add serialization failures that nothing retries, so it needs a decision of
  its own.
- A view reads from a replica, where a recovery conflict can cancel a REPEATABLE READ query.
- The load test (NFR-239) shows the three round trips of a view's transaction.
- The per-view ITs make the core's checks too slow for a pull request.

[ADR-041]: ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-136]: ADR-136-the-core-waits-two-seconds-for-a-lock-and-a-lock-it-cannot-get-is-retried.md
[ADR-162]: ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
[ADR-177]: ADR-177-the-plan-package-stays-whole-past-30-files-because-the-language-binds-its-aggregates.md
[DL-13]: ../architecture/domain_layer/domain_layer_design.md#13-inside-each-module-hexagon
[DL-23]: ../architecture/domain_layer/domain_layer_design.md#23-rules-between-contexts
[DL-36]: ../architecture/domain_layer/domain_layer_design.md#36-repositories
