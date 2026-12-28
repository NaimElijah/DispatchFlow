# ADR-231: A plan's matrix is compressed with the JDK's Deflater and found by a SHA-256 of its locations

- **Status:** Proposed; would amend ADR-052 and ADR-127
- **Date:** 2026-12-28

## Context

[ADR-052] has each plan store the matrix it was solved with, "a compressed `bytea` column (zstd) and a
`jsonb` list of locations", found again by the hash of the list, so a second solve over the same
locations doesn't call OSRM. [ADR-121] decision 8 has retention drop the list after 90 days and keep the
numbers and the hash. [#191][ISSUE-191] builds that table. Two things are still open:

- **The codec.** The JDK has no zstd. A zstd library would be a new dependency, which [TS §1][TS-1] rule
  3 adopts only through a row in the tech stack. The JDK's `java.util.zip.Deflater` is there already.
- **The hash:** its function, and the form of the points it is taken over.

Measured on 2026-12-28, with Python's `zlib`, which is the same Deflate format, on a stand-in for a
215-point matrix (15 depots and 200 customers, [ADR-060]): random points in Be'er Sheva's box, with
the straight-line distance times a random road factor of 1.2 to 1.6, and a speed of 8 to 12 m/s. Its
values are noisier than OSRM's, so a real matrix should shrink at least as much.

| Part | Raw | Deflate, level 6 | Time |
|---|---|---|---|
| Seconds | 184,900 bytes | 80,728 bytes, 44% | 4.0 ms |
| Metres | 184,900 bytes | 102,717 bytes, 56% | 3.3 ms |

Level 9 saved under 5% more and took 18 ms for each part.

[ADR-127] decision 7 says the import rows' errors "are the only JSON columns". It was written of the
aggregates' tables, and the table [ADR-052] asks for has a `jsonb` list.

## Decision

Decided on 28 December 2026.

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
- **Easy:** a hash needs only the points the caller holds, so a match still works after retention.
- **Hard:** zstd would be smaller and faster. At 4 ms a part and about 180 kB a plan, neither matters
  at one company's 15 vehicles.
- **Cost:** a deflate on each successful solve, and an inflate on each read of a stored matrix.
- **Risk:** the measurement is on a stand-in matrix, not OSRM's. #191's pull request measures a real
  one.
- **Risk:** a point read back with other bits, such as `-0.0` for `0.0`, hashes apart, and the solve
  asks OSRM again. That costs one call, never a wrong matrix.

## Alternatives considered

- **zstd, through `zstd-jni`.** Smaller and faster, but a new dependency with native code for each
  platform, adopted only through the tech stack, for a gain the plans' size doesn't need.
- **No compression.** Simpler, at twice the size: about 370 kB a plan.
- **A hash over the points as text,** such as `31.252,34.7915`. It depends on how a number is printed,
  and the bits don't.
- **Store the list in rows of their own,** one per location, to keep decision 7's rule as written. It
  costs a second table and a join, for a list that is always read whole and dropped whole.

## Revisit when

- a stored matrix's size or its time to compress matters: the plans grow past [ADR-060]'s limits, or a
  read of a stored matrix shows in a profile; or
- the JDK gains a zstd codec; or
- a second adapter table wants a JSON column.

[ADR-052]: ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md
[ADR-060]: ADR-060-hard-limits-on-fleet-and-plan-size.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-204]: ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md
[TS-1]: ../architecture/tech_stack.md#1-what-decides-close-calls
[ISSUE-191]: https://github.com/NaimElijah/DispatchFlow/issues/191
