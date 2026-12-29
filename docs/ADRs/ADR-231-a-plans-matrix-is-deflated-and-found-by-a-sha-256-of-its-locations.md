# ADR-231: A plan's matrix is compressed with the JDK's Deflater and found by a SHA-256 of its locations

- **Status:** Accepted
- **Date:** 2026-12-28

## Context

[ADR-052] has each plan store the matrix it was solved with, "a compressed `bytea` column (zstd) and a
`jsonb` list of locations", found again by the hash of the list, so a second solve over the same
locations doesn't call OSRM. [ADR-121] decision 8 has retention drop the list after 90 days and keep the
numbers and the hash. [#191][ISSUE-191] builds that table. Two things are still open:

- **The codec.** The JDK has no zstd. A zstd library would be a new dependency, which [TS §1][TS-1] rule
  3 adopts only through a row in the tech stack. The JDK's `java.util.zip.Deflater` is there already.
- **The hash:** its function, and the form of the points it is taken over.

Measured on 2026-12-28 with Python's `zlib`, which is the same Deflate format, on a real 215-point
table (15 depots and 200 customers, the most [ADR-052] counts for a plan): OSRM 26.11 over the Be'er
Sheva extract, for random points in the city's box, each value a fraction rounded up as the core rounds
it. A stand-in built from straight-line distances with random noise gave 44% and 56%.

| Part | Raw | Deflate, level 6 | Time |
|---|---|---|---|
| Seconds | 184,900 bytes | 76,699 bytes, 41% | 4.0 ms |
| Metres | 184,900 bytes | 101,958 bytes, 55% | 2.9 ms |

Level 9 saved under 5% more and took 18 ms for each part. The times are of one laptop, and only their
order matters.

Two other ways were measured on a second table of 215 random points, in bytes:

| Part | Deflate, level 6 | zstd, level 3 | zstd, level 9 | Raw, left to PostgreSQL 18.7 |
|---|---|---|---|---|
| Seconds | 74,361 | 79,485 | 70,468 | 98,363 |
| Metres | 103,057 | 104,077 | 99,456 | 184,900, not compressed |

zstd at level 3 took under two thirds of Deflate's time. PostgreSQL leaves a deflated value as it is.

[ADR-127] decision 7, which [ADR-228] amended, names the import rows' JSON columns as the only ones. It
was written of the aggregates' tables, and the table [ADR-052] asks for has a `jsonb` list.

## Decision

Decided on 29 December 2026.

1. **The seconds and the metres are each a `bytea` of the JDK's Deflate, at its default level,** over
   the little-endian `int32` values in row-major order, as they travel to the optimizer ([ADR-052]),
   with −1 for no route. This amends [ADR-052]'s zstd.
2. **The list's hash is SHA-256, from the JDK's `MessageDigest`,** over each point's latitude and then
   its longitude, in the list's order, each as the 8 bytes of its IEEE 754 double, big-endian
   (`Double.doubleToLongBits`). Two lists match only when they hold the same points in the same order.
   It is stored as a 32-byte `bytea`.
3. **The list of locations stays a `jsonb` column,** as [ADR-052] has it: an array of
   `[latitude, longitude]` pairs, nullable because retention drops it ([ADR-121] decision 8).
4. **[ADR-127] decision 7 covers the aggregates' tables.** An adapter table such as this one, mapped as
   [ADR-204] says, may hold a JSON column where its own ADR says so. This amends [ADR-127].

## Consequences

- **Easy:** no new dependency, and no row in the tech stack. A row is about 180 kB, not 370 kB.
- **Easy:** the hash finds a match, and spares a rewrite, with no need for the stored list.
- **Hard:** zstd would be faster, at about the same size. At a few milliseconds a part, that doesn't
  matter at one company's 15 vehicles.
- **Cost:** a deflate on each successful solve, and an inflate on each read of a stored matrix.
- **Risk:** a point read back with other bits, such as `-0.0` for `0.0`, hashes apart, and the solve
  asks OSRM again. That costs one call, never a wrong matrix.
- **Risk:** the locations alone find a matrix, so a plan solved again over the same ones reuses its
  times however old the road data behind them is. [ADR-052] accepted that for up to 60 days
  ([NFR-129]), but nothing enforces the 60 days, and an order may be dated a year ahead ([BR-141]).
- **Risk:** the hash and the numbers are not anonymous. With some of the plan's points known, such as its
  depots, the numbers can give a customer's point back, and with all its other points known, so can the
  hash. [ADR-121] decision 8 keeps both after 90 days, which has to be looked at again before retention
  is built, and before real data arrives.
- **Risk:** stored numbers that can't be read are logged as an error and count as no match, so each solve
  over those locations asks OSRM, until a successful solve over other locations replaces the row or the
  database's owner deletes it.

## Alternatives considered

- **zstd, through `zstd-jni`.** Faster, at about the same size, but a new dependency with native code for
  each platform, adopted only through the tech stack, for milliseconds a solve doesn't notice.
- **Raw values, as `bytea` or `int4[]`, left to PostgreSQL's own compression.** No codec in the core, but
  about 283 kB a plan and not 177 kB, because it doesn't shrink the metres.
- **A hash over the points as text,** such as `31.252,34.7915`. It depends on how a number is printed,
  and the bits don't.
- **Store the list in rows of their own,** one per location, to keep decision 7's rule as written. It
  costs a second table and a join, for a list that is always read whole and dropped whole.

## Revisit when

- a stored matrix's size or its time to compress matters: the plans grow past [ADR-060]'s limits, or a
  read of a stored matrix shows in a profile; or
- the monthly refresh of the road data is built ([NFR-129]), which leaves stored matrices behind it; or
- retention is about to be built, or real data to arrive: what the hash and the numbers give away is
  looked at again; or
- a second adapter table wants a JSON column.

[ADR-052]: ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md
[ADR-060]: ADR-060-hard-limits-on-fleet-and-plan-size.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-204]: ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md
[ADR-228]: ADR-228-an-unreadable-import-row-keeps-its-cells-text-to-show-and-for-nothing-else.md
[BR-141]: ../requirements/requirements.md#orders-records-and-history
[NFR-129]: ../requirements/requirements.md#nfr-129
[TS-1]: ../architecture/tech_stack.md#1-what-decides-close-calls
[ISSUE-191]: https://github.com/NaimElijah/DispatchFlow/issues/191
