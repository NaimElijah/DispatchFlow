# ADR-204: An adapter table is mapped by an entity with a natural key and no version

- **Status:** Proposed
- **Date:** 2026-12-20

## Context

[ADR-126] maps every aggregate with JPA, and [ADR-127] says how: an aggregate root's `UUID` key,
`AggregateRoot`'s `@Version`, and a port's `@Component` over a package-private Spring Data
`Repository<Root, UUID>`. [ADR-128] decision 2 lets an adapter run native SQL where no aggregate
is involved.

#165 adds the first table that belongs to an adapter rather than to an aggregate: the geocode
cache, `orders.geocode_cache` (FR-13, ADR-173 decision 3). No domain type maps it. Its rows are
keyed by what was asked, the cut address text and the provider, not by an ID. Two of its columns,
the address and the point, are personal data, which `PersonalColumnsIT` finds only through
`@PersonalColumn` on a mapped attribute ([ADR-181]). #208's per-day lookup counter is the next such
table.

No accepted ADR says how such a table is mapped, so the first one sets the pattern.

## Decision

1. **An adapter table that holds personal data is mapped by a JPA entity in its adapter's
   persistence package**, never in a domain, so `@PersonalColumn` marks each personal column and
   `PersonalColumnsIT` checks it against the data inventory as it checks an aggregate's.
2. **Its key is the table's natural key**, as an `@IdClass` with one `@Id` attribute per column,
   rather than an `@EmbeddedId`: each key column keeps an attribute of its own, so the personal one
   alone carries `@PersonalColumn`.
3. **It has no `@Version`.** No user edits an adapter row, and no `If-Match` reaches one: a lost
   update of a cache's last use costs one lookup at most. `VersionedSave` and `StaleVersion` don't
   apply.
4. **Its repository is a package-private Spring Data `Repository<Entity, Key>`** with only the
   methods the adapter calls (here `findById` and `save`), never `CrudRepository` or
   `JpaRepository`, as ADR-127 has it for aggregates. Each call runs in the repository's own
   transaction, so the adapter needs none of its own and the geocoder stays outside the service's
   transaction ([ADR-129]).
5. **An adapter table that holds no personal data may use native SQL instead**, under ADR-128
   decision 2: #208's per-day counter, an integer per date, is written by one atomic `UPDATE`,
   which an entity would make a read and a write.

## Consequences

- **Easy:** the cache's mapping is checked as the aggregates' are: `PersistenceRules`,
  `PersonalColumnsIT`, and `GeocodeCachePersistenceIT` for its stored state.
- **Hard:** a row deleted by retention (NFR-259) needs a bulk delete, which a derived query does one
  row at a time; the cache's retention, still unbuilt, chooses between a `@Modifying` query in a
  service's transaction and native SQL when it is built.
- **Cost:** one entity, one key class and one repository per adapter table, beside its migration.
- **Risk:** two lookups of one new address at once would both insert, and the second fails on the
  key. The geocoding job looks addresses up one at a time, so that waits for a job that doesn't.

## Alternatives considered

- **Native SQL for the cache too.** Simpler, but `PersonalColumnsIT` reads only mapped attributes,
  so the cache's personal columns would escape the inventory check.
- **`@EmbeddedId`.** One key object, but `@PersonalColumn` would mark the whole key, provider
  included, or neither column.
- **`@Version` for uniformity.** It would refuse a concurrent last-use update that does no harm,
  and turn it into a retry.

## Revisit when

- An adapter table gains a row a user edits, or one whose lost update costs more than a repeated
  lookup.
- `PersonalColumnsIT` learns to read native SQL tables.

[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-128]: ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md
[ADR-129]: ADR-129-transactions-start-only-in-the-service-layer.md
[ADR-181]: ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
