# ADR-180: A test holds each enum's CHECK to its enum, and the shared lists stay copies

- **Status:** Accepted; extended by ADR-181 and ADR-183
- **Date:** 2026-12-09

## Context

The core stores every enum by its constant's name ([ADR-126]), in a `text` column whose migration
lists the allowed names in a `CHECK`: the 77 `*_known` constraints of `V2` to `V9`, and one in the
test fixture `V0_1`. Several lists are copies of one another:
- the 11 drop reasons, five times in `V8__planning.sql`;
- the exclusion causes, three times;
- the withdrawal causes, three times, one of them in `V9__reporting.sql`;
- the failure reasons and the proof kinds, twice each.

Nothing tied a `CHECK` to its enum. Hibernate's `ddl-auto=validate` reads no `CHECK`, and no test
compared the two. A constant added to the enum alone passes `just check` and startup. The first
write of the new value then fails with 23514, a `CHECK` violation: a driver's report or a plan's
save is lost with a 500. The fix is a new migration that drops and adds each copy again, in up to
five tables, because an applied migration is never edited ([ADR-041]).

#246, from the database review of #244, asked for a test that ties each list to its enum. It also
offered an option: one PostgreSQL `DOMAIN` per shared list, so each list is written once.

A domain doesn't fit the mapping as it stands:
- pgjdbc 42.7.14 reads `typtype` for each column and reports a domain column as `Types.DISTINCT`,
  named for the domain.
- Hibernate 7.4.13's schema validation compares a column's type code and type name with the
  mapping's (`ColumnDefinitions.hasMatchingType`), so `validate` refuses such a column at startup.
- So every field on a domain would have to name its column's type in `@Column(columnDefinition =
  …)`, in domain classes that carry their own mapping ([ADR-126]). The five lists #246 names sit
  on 15 columns; every list that repeats, the route locks and the on/off switches among them, on
  35.

Both were read in the installed jars on 2026-12-09.

## Decision

Decided on 2026-12-09.

1. **`EnumChecksIT` checks the migrated database against the mapping:**
   - each `*_known` CHECK allows exactly the constants of the enum its column stores;
   - each `*_known` CHECK guards a column that an entity maps to an enum;
   - each column that stores an enum has a `*_known` CHECK.

   A failure names each CHECK, its table and column, and the mapping's path. So a new constant's
   failure lists every copy the migration must reach.
2. **It finds each column's enum in Hibernate's mapping model,** through the test helper
   `MappedColumns`, not in a hand-kept table. A new enum column is covered with no edit to the test.
   - The helper walks only the model's public interfaces: entities, embeddables, element
     collections, and their owner, order and map-key columns.
   - It throws on a part it doesn't know, such as a to-one association, rather than skip its
     columns. It skips only a formula, which maps no column, and a collection's entity elements,
     whose entity it lists on its own.
3. **It reads each CHECK from `pg_constraint` as `app`,** only where it is defined on its own
   table, not a partition's inherited copy. `KnownCheck` reads only the shapes PostgreSQL prints for
   `col IN (…)` on a `text` column, on one column or on several joined by `AND`, added `NOT VALID`
   or not. It refuses any other shape, so a CHECK that also allows something else is never compared
   as a plain list.
4. **A CHECK on an enum column keeps the name `<table>_…_known`.** The suffix is how the test
   finds it, and the third check fails on an enum column without one.
5. **No domains.** Each shared list stays a copy beside its table, and the test keeps the copies
   equal.
6. **An enum change is a migration.**
   - A new enum column's migration adds its `*_known` CHECK.
   - A new or removed constant's migration drops and adds again each CHECK the test names.
   - A removed constant's migration first rewrites the rows that hold it, or the CHECK can't be
     added again. `ADD CONSTRAINT` scans the table under an exclusive lock, so on a large table the
     CHECK is added `NOT VALID` and validated by a later migration.
7. **This extends [ADR-127]**, which decides where the aggregates' stored state is tested.

## Consequences

- **Easy:**
  - a drift between an enum and its `_known` CHECK fails `just check`, before any write can hit it;
  - the failure lists every CHECK a change must reach, the drop reasons' five included;
  - nobody keeps a table of enum columns: the mapping is the list.
- **Hard:**
  - a new constant in a shared list still means a migration that touches every table that stores
    it, up to five;
  - the test runs in the integration suite, so it needs Docker, as every `*IT` does.
- **Cost:**
  - now: four test classes and this ADR;
  - per run: a catalog query and a walk of the mapping, on the integration tests' shared context.
- **Risk:**
  - an enum stored under other values than its names, such as through a converter to codes, would
    fail the first check with every value. Its `CHECK` is then compared by hand until the helper
    learns the converter, under the trigger below.
  - a CHECK of another kind can still list an enum's constants, such as `user_account_state_times`,
    which says what each account state fills. A new state passes this test and that CHECK still
    refuses it, so the aggregate's persistence test must write each new constant.
  - an enum stored as an array column, or inside a JSON column, is listed under the array's or the
    JSON's type, so the test doesn't see it as an enum. No mapping does either today.
  - a native SQL statement that writes or compares an enum's name as a literal, such as the
    `state = 'LIVE'` in `Sessions`, is held to the enum only by the persistence test that runs it.
    A renamed constant that the CHECK follows passes this test, and such a query then matches no
    row.
  - a `CHECK` on an enum column under another name than `_known` is invisible to the test. The third
    check still fails until a `_known` one is added.

## Alternatives considered

- **A hand-kept table of `(table, column, enum)` in the test.** Rejected: about 80 rows, edited by
  hand for every new enum column. A forgotten row leaves a column unchecked, which is the same
  silent gap the test closes.
- **One `DOMAIN` per shared list.** Rejected: `validate` refuses a domain column, and working around
  it means naming the column type on 15 to 35 fields, in the domain classes. The test already keeps
  the copies equal, so a domain would only save the repeated drop-and-add of a change. A list two
  modules store, such as the withdrawal causes in `planning` and `reporting`, is two enums in two
  schemas, and stays a copy in each whatever `validate` accepts ([ADR-041]).
- **A project dialect that tells `validate` a domain matches `text`.** Not chosen, and not tried.
  `Dialect.equivalentTypes` sees only two JDBC type codes, so the override would accept any domain,
  whatever its base type, for any text column. It saves the per-field annotations but leaves the
  cross-module lists as copies, and the test already keeps every copy equal.
- **PostgreSQL `ENUM` types.** Not chosen: a value can be added to one but never removed without
  recreating the type, and #246 asked only about domains.
- **Editing `V2` to `V9` to share the lists.** Not possible: the dev stack has applied them to every
  developer's database, and an applied migration is never edited ([ADR-041]).

## Revisit when

- Hibernate's `validate` accepts a domain column without a column definition on each field, so a
  domain would cost one migration instead of 15 to 35 annotations.
- A shared list is stored in a sixth table, or one changes more than twice in a semester, so its
  repeated drop-and-add costs more than the annotations would.
- An enum is stored other than by its names. Teach `MappedColumns` the converter, or give that enum
  its own check.

[ADR-041]: ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
