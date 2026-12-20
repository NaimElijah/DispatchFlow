# ADR-192: The customer search scans the table, and `pg_trgm` is not adopted

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

Decided on 2026-12-17.

#196 builds `searchCustomers`, the dispatcher's substring search over `orders.customer` by name,
phone or address ([FR-134], [FR-398]). Its first version ran an `ILIKE '%text%'` query and added a
migration, `V17`, that enabled the `pg_trgm` extension and created GIN trigram indexes on the name,
the normalized address and the phone, so the search would not scan the table.

Adopting a PostgreSQL extension is a technology choice, and a technology choice needs an ADR; none
was written for `pg_trgm`. [ADR-007] holds PostGIS back in the same way, until a feature needs it.
#196 step 2 also asked for an index only if the search needs one.

**Measured** in a throwaway `postgres:18.7`, with `V1`, `V7` and `V17` applied as
`dispatchflow_owner`, running the query #196's search sends:

| Customers | Without the indexes | With `V17`'s indexes |
|---|---|---|
| 5,000 | 33–63 ms | 0.3–11 ms |
| 50,000 | 100–140 ms | 0.7–17 ms |

The indexes are about ten times faster, but the scan is far under [NFR-59]'s 500 ms budget without
them, and a pilot day is 100 to 200 orders ([NFR-34]), so the table stays small.

**The cost of keeping the indexes.** `pg_trgm` installs 31 functions owned by `postgres`, not by
`dispatchflow_owner`. `app` may execute all of them, and the owner cannot revoke that: `REVOKE
EXECUTE ON FUNCTION public.similarity(text,text) FROM PUBLIC` answers "no privileges could be
revoked". `DatabaseRolesIT` checks only the owner's functions, so it cannot see this grant surface
or keep it exact.

## Decision

1. **`searchCustomers` scans the table.** The search runs `ILIKE`/`LIKE` over `orders.customer`
   with no index of its own. Beyond decision 3, the query escapes the name term's `LIKE`
   wildcards, guards the address and phone matches on an empty term so a letterless or
   punctuation-only text does not match everyone, and orders by name then ID (FR-134).
2. **`pg_trgm` is not adopted.** `V17` is deleted, with its text in `data-model.md` and
   `code-structure.md`. The extension is not installed, so no function grant surface is added.
3. **The phone branch matches `c.phone` directly.** A stored phone is E.164, only `+` and digits
   (`PhoneNumber.ofStored` checks it), so the earlier `regexp_replace(c.phone, '\D', '', 'g')` adds
   nothing and is dropped.

## Consequences

- **Easy:** one plain query, no extension, no new function grants for `DatabaseRolesIT` to track.
- **Hard:** nothing; the search already ran `ILIKE`, which needs no index to be correct.
- **Cost:** a sequential scan per search, measured at tens of milliseconds for a pilot-scale table
  and about 140 ms at 50,000 customers, well under the 500 ms budget.
- **Risk:** the scan slows as the customer table grows. It is bounded by the revisit below, and the
  load test would catch it before a pilot does.

## Alternatives considered

- **Trigram indexes (`pg_trgm`), as `V17` had them.** Rejected now: they add an extension and a
  function grant surface the owner cannot revoke, for a speed-up the pilot scale does not need.
- **Full-text search (`tsvector` with a GIN index).** Heavier, needs a text-search configuration
  per language, and still does not need adopting at this scale.
- **A prefix-only search (a B-tree on `lower(name)`).** Cannot answer an infix match, and the
  Hebrew and abbreviation matching the address needs its normalized form, which a prefix index on
  the raw text would not give.

## Revisit when

`searchCustomers` nears [NFR-59]'s 500 ms p95 in [NFR-10]'s load test. Adding the indexes then
means a table with rows in it, so they are built `CONCURRENTLY`, as [ADR-145] decision 3 describes.

[ADR-007]: ADR-007-postgresql-with-flyway-migrations.md
[ADR-145]: ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[FR-134]: ../requirements/requirements.md#customers-and-orders
[FR-398]: ../requirements/requirements.md#customers-and-orders
[NFR-10]: ../requirements/requirements.md#nfr-10
[NFR-34]: ../requirements/requirements.md#nfr-34
[NFR-59]: ../requirements/requirements.md#nfr-59
