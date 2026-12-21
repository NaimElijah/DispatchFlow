# ADR-204: An adapter table is mapped by an entity with a natural key and no version

- **Status:** Accepted
- **Date:** 2026-12-20

## Context

Decided on 2026-12-20. Corrected on 2026-12-21, before it reached `dev`, by the second review of
PR #428: decision 5's first answer, and the Hard and Risk consequences.

[ADR-126] maps every aggregate with JPA, and [ADR-127] says how: an aggregate root's `UUID` key,
`AggregateRoot`'s `@Version`, and a port's `@Component` over a package-private Spring Data
`Repository<Root, UUID>`.

Tables that hold no aggregate's state exist already:

- [ADR-127] decision 6 stores four records by their natural key where they have one, such as an
  SMS reply's provider ID, through `@Immutable` entities.
- [ADR-128] decision 2 allows a table that only its adapter's native SQL reads and writes, such as
  `messaging.counted_answer`, which it chose not to map as an entity. Such a table may hold no
  personal data, because the check that every personal column is in the data inventory reads the
  mapping.

#165 adds the geocode cache, `orders.geocode_cache` (FR-13, [ADR-173] decision 3). It differs from
both: its rows change (each lookup moves a row's last use), so it is no `@Immutable` record, and two
of its columns, the cut address text and the point, are personal data, so it can't be ADR-128's
native-SQL table. `PersonalColumnsIT` finds a personal column only through `@PersonalColumn` on a
mapped attribute ([ADR-181]). Its rows are keyed by what was asked, the cut text and the provider,
not by an ID. And the geocoder that reads and writes it runs outside any transaction ([ADR-129]).

No accepted ADR says how such a table is mapped, or how it is written with no service transaction
around it.

## Decision

1. **An adapter table that holds personal data is mapped by a JPA entity in its module's
   persistence package**, never in a domain, so `@PersonalColumn` marks each personal column and
   `PersonalColumnsIT` checks it against the data inventory as it checks an aggregate's.
2. **Its key is the table's natural key**, here the cut address text and the provider. A key of
   several columns is an `@IdClass` with one `@Id` attribute per column, because
   `StoredPlanRevision` already maps its two-column key that way, and the code keeps one style.
   `MappedColumns` lists each key column under its own attribute.
3. **It has no `@Version` where a lost update is harmless, and the entity's Javadoc says so.** No
   user edits a cache row and no `If-Match` reaches one: a lost update of its last use costs one
   lookup at most. `VersionedSave` and `StaleVersion` don't apply to it. A later adapter table whose
   lost update costs more, such as one that keeps tombstones, takes a version.
4. **Its repository is a package-private Spring Data `Repository<Entity, Key>`** with only the
   methods the adapter calls (here `findById` and `save`), never `CrudRepository` or
   `JpaRepository`. This **extends** [ADR-127]'s `Repository<Root, UUID>` rule to adapter tables.
5. **Its adapter may write outside a service's transaction**, each repository call in Spring Data's
   own short transaction. This **amends** [ADR-129]:
   - Decision 3 lists `Geocoder` among the outside-call ports and says the use case never touches
     the database itself. `Geocoder` stays an outside-call port, and `TransactionRules` still counts
     it as one that reaches no data itself: the use case holds it outside its transaction, and its
     adapter reaches only its own cache table, never an aggregate.
   - Decision 6 says every other persistence method relies on the service's transaction and fails
     outside one when it writes. The cache's `find`, which moves a row's last use, and its `store`
     write with no service around them, as this decision allows.
   - A first answer stored is kept: a second `store` of one key, such as one from another run that
     looked the same building up at once, finds the row or meets the primary key, and returns. But
     for a moment: if the first run's row commits between the second's check and its write, the
     second's write replaces it. Both answers come from one provider for one text, so either is
     right.
   - `store` runs outside any transaction, and refuses to run inside one: there the insert would
     meet another run's row only at the caller's commit, and fail it.
6. **The cache's key and its providers.** This **extends** [ADR-173] decision 3: the key is the
   cut text ([ADR-205]) plus the provider, and the providers are `esri`, `esri-fake`, so a fake
   answer is never served in `real` mode, and later `nominatim`. How the pilot's composite reads
   several providers is left to its own ADR.
7. **The ports behind one outside capability form a group.** This **extends** [ADR-125] decision 1:
   `Geocoder`, its match, its failure, its requests and the cache's port move together into
   `orders.application.port.out.geocoding`, since `port/out` had passed 20 files. The domain glossary
   ([DL §17][DL-17]) has no Geocoding term, so the package is named for the capability.
8. **An adapter table that holds no personal data may still use native SQL**, under [ADR-128]
   decision 2: #208's per-day counter, an integer per date, is written by one atomic `UPDATE`,
   which an entity would make a read and a write.

## Consequences

- **Easy:** the cache's mapping is checked as the aggregates' are: `PersistenceRules`,
  `PersonalColumnsIT`, and `GeocodeCachePersistenceIT` for its stored state.
- **Hard:** a row deleted by retention (NFR-259) needs a bulk delete, which a derived query does one
  row at a time. `ForgetUnusedGeocodes` deletes through `Geocoder` before any transaction, and
  `TransactionRules` keeps `Geocoder` out of transactional classes, so the delete can't rely on a
  service's transaction: the cache's retention, still unbuilt, runs it as one native SQL statement
  of its own when it is built, beside the entity that still maps the table.
- **Cost:** one entity, one key class and one repository per adapter table, beside its migration.
- **Risk:**
  - Two runs that look one new address up at once, as #208's claiming of requests with
    `FOR UPDATE SKIP LOCKED` allows, both ask the provider and pay for two lookups. The second store
    keeps the first answer and returns, so nothing fails, but for the moment decision 5 names;
    `GeocodeCachePersistenceIT` holds the race open on the key and checks it.
  - Erasure on request ([NFR-49]): a cache row holds no customer ID, and `app` has no `DELETE` on
    the table, so a personal-data request can't find or delete a customer's cached address today.
    It stays until NFR-259's yearly deletion of unused rows. [#429][ISSUE-429] deletes the rows by
    the cut text, with the grant it needs, beside NFR-259's deletion, and is done before real
    addresses go to Esri ([Q-42]).

## Alternatives considered

- **Native SQL for the cache too.** Simpler, but `PersonalColumnsIT` reads only mapped attributes,
  so the cache's personal columns would escape the inventory check, which ADR-128 decision 2
  forbids.
- **`@EmbeddedId`.** One key object, with `@PersonalColumn` on the key class's address field. It
  marks only that column too, but `MappedColumns` would read the path through the key's attribute,
  and the code's one composite key, `StoredPlanRevision`'s, is an `@IdClass`.
- **`@Version` for uniformity.** It would refuse a concurrent last-use update that does no harm,
  and turn it into a retry.
- **A service transaction around each lookup.** It would hold a database transaction open across
  Esri's HTTP call, which ADR-129 decision 3 exists to prevent.

## Revisit when

- An adapter table gains a row a user edits, or one whose lost update costs more than a repeated
  lookup.
- `PersonalColumnsIT` learns to read native SQL tables.
- The pilot's composite geocoder reads several providers' rows for one address.

[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-128]: ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md
[ADR-129]: ADR-129-transactions-start-only-in-the-service-layer.md
[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-181]: ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[ADR-205]: ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md
[DL-17]: ../architecture/domain_layer/domain_layer_design.md#17-ubiquitous-language
[ISSUE-429]: https://github.com/NaimElijah/DispatchFlow/issues/429
[NFR-49]: ../requirements/requirements.md#nfr-49
[Q-42]: ../requirements/requirements.md#open-questions
