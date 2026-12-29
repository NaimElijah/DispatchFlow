# ADR-220: A roster change's audit record names the roster

- **Status:** Accepted
- **Date:** 2026-12-24

## Context

Every call that changes something leaves one audit record, which names the records it touched
([NFR-23], [NFR-93]). The four roster operations of [#465][PR-465] name the driver, and
`assignVehicle` the vehicle too. A shift and a vehicle belong to one date, and no record says which:
the trail can say that a driver's shift was changed, but not on which day.

The trail couldn't name a roster. [ADR-110] names a record by its kind and its ID, with one kind for
each typed ID of the shared kernel, and a roster had no typed ID: its date finds it, and a plain UUID
keys its row beside the date ([ADR-127] decision 5). [ADR-162] decision 5 has five aggregates that are
keyed by no record the trail names, and so name nothing. `DayRoster` was one of them, so a change
refused because another came first named nothing at all.

## Decision

Decided on 24 December 2026.

1. **A roster gets a typed ID and a kind of its own.** `DayRosterId` joins the shared kernel, which
   holds the ID of every aggregate that another context refers to (DL §2.3 rule 5), as Audit now
   does. The kind is `DAY_ROSTER`, in Audit's API, its domain and the database's check (`V22`). The
   ID wraps the key the row already has, so no stored roster changes. The date stays the roster's
   identity.
2. **A stored change names the roster first,** then the driver, then the vehicle. The roster's row
   holds the date. That goes for every stored change of a roster, so also for the three that aren't
   built yet: a driver's and a vehicle's availability, and the move that follows a hand-over. A fill
   names the date's roster when one is stored, and then the drivers it filled, so a fill that found
   nothing to do still says which roster it read.
3. **A change refused with `STALE_VERSION` names the roster,** through [ADR-162]'s name table, where
   `DayRoster` now maps to `DAY_ROSTER`.
4. **A change that a rule refuses keeps naming what the request names by ID:** the driver, and the
   vehicle for `assignVehicle`. A refused fill names nothing. None of them changed a roster. The
   class that records a refusal opens no transaction and so reads no data ([ADR-129] decision 3),
   and it knows only the date the request gave. A refused `openPlan` names no plan for the same
   reason.

This extends [ADR-110] and amends [ADR-162] decision 5.

## Consequences

- **Easy:** every stored change of a date's roster is found from the date, in the database: the date
  gives the roster's row, and its ID the records. A stored roster is never deleted, so its row stays
  for as long as its records do.
- **Hard:** a reader of one record needs the roster's row to learn the date, and nothing outside the
  database links the two yet. The audit search ([FR-126]) needs a read of Fleet's that gives a date's
  roster ID, and a roster ID's date, since Audit reads no other module's tables.
- **Cost:** one more row for each roster change.
- **Risk:** the records of roster changes made before this one still name no roster. Only
  development databases hold any.
- **Risk:** a change that sends a version for a date nobody rostered, or that loses the race for a
  date's first roster, is refused with an ID that no stored roster has. The answer's `params` carry
  the same ID. So a refused record's roster may have no row, which doesn't mean that one was deleted.
  It is rare, and it changed nothing.
- **Risk:** a record of a change that a rule refused doesn't say which date it was for, even when the
  date is why it was refused. The log doesn't either: it holds the refusal's code, not the request.

## Alternatives considered

- **Store the date in the audit record.** Rejected: a record holds only IDs, codes, enums, numbers
  and instants ([ADR-110]). A date would be a new field on every record, for one aggregate.
- **Make the roster's ID out of its date,** so that a refusal could name it without a read. Rejected
  for now: it gives an ID a meaning, unlike every other ID here, and needs every stored roster and
  its rows rekeyed.
- **Read the roster's ID when a rule refuses a change.** Rejected for now: it is a query and a second
  way to record a refusal, for a change that touched no roster.
- **Name only the date's plan.** Rejected: a date may have a roster and no plan.

## Revisit when

- An investigation, or the audit search ([FR-126]), needs the date of a change that a rule refused.
- A roster can be deleted, or purged before the records that name it.

[ADR-110]: ADR-110-audit-records-hold-only-ids-codes-enums-numbers-and-instants-record-refusals-and-are-kept-a-year.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-129]: ADR-129-transactions-start-only-in-the-service-layer.md
[ADR-162]: ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
[FR-126]: ../requirements/requirements.md#company-users-and-roles
[NFR-23]: ../requirements/requirements.md#nfr-23
[NFR-93]: ../requirements/requirements.md#nfr-93
[PR-465]: https://github.com/NaimElijah/DispatchFlow/pull/465
