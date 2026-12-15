# ADR-179: A read-only transaction may ask for REPEATABLE READ where its reads must agree

- **Status:** Accepted
- **Date:** 2026-12-07

## Context

[ADR-178] decision 5 runs all of a view's queries in one read-only transaction at REPEATABLE READ,
so they read one copy of the data. It keeps every other transaction, read-write or read-only, at
the login's READ COMMITTED, which [ADR-162] decision 6 pins. `TransactionRules` rule 12 enforces
both: it flags a view's read-only transaction at any level but REPEATABLE READ, and any other
transaction that names a level.

The review of #247 found read-only transactions outside the views whose reads must agree too:
- `SolveRequestAssemblerChange` builds a solve request from Planning's own records and other
  modules' answers: the date's orders, the fleet and the settings (#197, #216). A command that
  commits between two of those reads gives a request whose orders and fleet come from two
  moments.
- Messaging's `ProjectArrivalsChange.stopsOn`, `MessagePlanRevisedChange.stopsOf` and
  `MessageRouteStartedChange.stopsOf` read Planning's published routes, through
  `ArrivalProjectionsService`, beside Live Operations' deliveries. A revision published between
  those reads projects an arrival from one revision's legs and another's stops.

Rule 12 refuses them REPEATABLE READ, so each would need an ADR of its own ([ADR-178], *Revisit
when*).

Putting every read-only transaction at REPEATABLE READ was weighed. It costs too much where it buys
nothing. Besides the 30 classes and methods that read views, 41 services open a read-only
transaction at the login's level. One of them, `SessionValidityService`, is to run for the security
filter on every request and for the stream's heartbeat: two narrow reads that its adapter is to
cache ([ADR-045]). At REPEATABLE READ each of its transactions would cost three more round trips:
the driver asks the level, sets REPEATABLE READ, and sets it back ([ADR-178], *Consequences*).
Spring 7.0.10's `HibernateJpaDialect` takes the connection at the start of every read-only
transaction, at any level, so at the connection the round trips are the whole difference (read in
its bytecode on 2026-12-07). In the database, a REPEATABLE READ transaction also keeps its first
snapshot to its end, so vacuum can't remove the rows that snapshot can still see.

Nothing that makes READ COMMITTED necessary reaches a read-only transaction:
- It takes no row lock: PostgreSQL refuses `FOR UPDATE` and its weaker forms in a read-only
  transaction, which pgjdbc's default `readOnlyMode` opens with `BEGIN READ ONLY`.
- It takes no advisory lock, though PostgreSQL would allow one. Only `OpenTransaction.require`
  keeps them out: it refuses a read-only transaction, and `TransactionRules` rule 6 checks that
  every `@Query` taking such a lock calls it first.
- PostgreSQL never refuses a read-only REPEATABLE READ transaction on the primary for a
  serialization failure.

ADR-178 decision 8 left the test that a pooled connection reads at READ COMMITTED again after a
REPEATABLE READ transaction to the first view. Under this ADR, a read-only transaction outside the
views may be the first to run at that level.

## Decision

Decided on 2026-12-07.

1. **A read-only transaction outside the views may ask for REPEATABLE READ where its reads must
   agree,** with `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`, on the
   class or on a method.
   - The ticket that builds the use case decides, and its doc comment says which reads must agree.
   - A transaction that reads one thing, or whose reads may come from two moments, names no level.
   - The level goes on the `@Transactional` that opens the transaction. A service that only ever
     joins another transaction, as `ArrivalProjectionsService` does, runs at its caller's level, so
     a level written on it does nothing.
2. **The rest of [ADR-178] decision 5 stands.**
   - A read-only transaction in a service that holds a `*Views` port asks for REPEATABLE READ.
   - A read-write transaction names no level, so it keeps the login's READ COMMITTED, which "lock,
     then read" needs.
   - A service joined into another transaction keeps that transaction's level.
3. **No other level.** A read-only transaction names REPEATABLE READ or nothing.
   - SERIALIZABLE buys nothing over REPEATABLE READ while every write runs at READ COMMITTED. It
     would start refusing transactions for serialization failures the day a write runs at
     SERIALIZABLE, and a hot standby refuses it outright.
   - A named READ COMMITTED or READ UNCOMMITTED only repeats the login's level: the first costs a
     round trip to ask the level, the second three.
4. **`TransactionRules` rule 12 checks it**, renamed
   `aViewReadsAtRepeatableReadAndAWriteAtTheLoginsLevel`. In every service, on the class and on each
   method:
   - a view's read-only `@Transactional` asks for REPEATABLE READ;
   - any other read-only one asks for REPEATABLE READ or nothing;
   - a read-write one names no level.

   `TransactionTest` checks the same on the levels Spring resolves.
5. **ADR-178 decision 8's reset test lands now,** in `DispatchFlowApplicationIT`, not with the
   first view. A read-only REPEATABLE READ transaction that commits, and one that throws, are each
   followed by a transaction on the same connection, compared by `pg_backend_pid()`. That
   transaction reads at READ COMMITTED, outside READ ONLY. The test of the login's pin takes a
   connection the pool has just opened, since a REPEATABLE READ transaction leaves its level on its
   connection as a session setting.
6. **The tickets that build these reads decide under decision 1:**
   - #197 and #216, for `SolveRequestAssemblerChange`'s reads of the facts a daily request and an
     evaluation carry;
   - the tickets that build Messaging's `ProjectArrivalsChange.stopsOn`,
     `MessagePlanRevisedChange.stopsOf` and `MessageRouteStartedChange.stopsOf`, when they are
     written.
7. This amends [ADR-178] decisions 5 and 8, and extends [ADR-162] decision 6 and [ADR-129]
   decisions 4 and 8.

## Consequences

- **Easy:**
  - a use case whose reads must agree takes one copy with one attribute, and no ADR;
  - the session check, and every other read that needs no copy of its own, pays nothing;
  - the rule still refuses a level on a write, where a level would do harm;
  - the reset that every lock-then-read relies on is tested before any REPEATABLE READ transaction
    runs.
- **Hard:**
  - whether a read-only use case's reads must agree is a judgement per use case, which review
    checks, not a rule;
  - a joined service still reads at its caller's level, as [ADR-178] says. So
    `MessageDeliveryChanged`, a write, reads the projected arrivals at READ COMMITTED.
- **Cost:**
  - now: this ADR, the rule's change and its fixtures, and the reset tests;
  - at run time, for each transaction that asks for the level: three round trips, and a snapshot
    held for the transaction's length.
- **Risk:** a use case whose reads must agree, and that doesn't ask, mixes two copies, as every one
  could before. Its review and its integration tests catch it.

## Alternatives considered

- **Every read-only transaction at REPEATABLE READ.** Rejected: three round trips on each of 41
  services, the session check on every request among them, for reads that gain nothing from it.
- **Keep ADR-178 decision 5 as it is.** Rejected: each read-only use case whose reads must agree
  would need an ADR of its own, for a choice that carries no architectural risk.
- **REPEATABLE READ by rule for every read-only service that holds two or more ports.** Rejected:
  `SessionValidityService` holds two and needs no copy of its own. How many ports a service holds
  doesn't say whether its reads must agree.
- **Any level on a read-only transaction.** Rejected: SERIALIZABLE buys nothing while the writes run
  at READ COMMITTED, and it can fail once one doesn't; a named READ COMMITTED only costs round
  trips.

## Revisit when

- More than 5 read-only use cases outside the views ask for REPEATABLE READ, so it should become
  the default for read-only transactions.
- A transaction that asks for it is hot enough that the load test (NFR-239) shows its round trips,
  or runs longer than a few seconds, holding its snapshot.
- A read-write use case must see one copy, or a view reads from a replica ([ADR-178], *Revisit
  when*).

[ADR-045]: ADR-045-generation-counters-revoke-tokens.md
[ADR-129]: ADR-129-transactions-start-only-in-the-service-layer.md
[ADR-162]: ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
[ADR-178]: ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md
