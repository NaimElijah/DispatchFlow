# DispatchFlow — Data model

The tables `core` stores its aggregates in, as the migrations in
`src/backend/core/src/main/resources/db/migration/` build them. What the system must do is in
[requirements.md](../requirements/requirements.md). How each class carries its mapping, how it is
versioned, loaded and saved, and how the stored state is tested is in [ADR-126][ADR-126] and
[ADR-127][ADR-127]. The aggregates, their rules and their states are in
[domain layer design §4](domain_layer/domain_layer_design.md#4-aggregates-context-by-context); this
file does not restate them. Where this file and a migration differ, the migration wins.

Every module has tables: `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning`
and `reporting`, 77 in all. A ninth schema, `events`, holds the one table that belongs to no module,
Spring Modulith's event publication registry ([ADR-166][ADR-166]).

## Conventions

### Migrations

`V1__create_module_schemas.sql` creates the eight schemas of [ADR-041][ADR-041], one per module and
named after its package. Each module then adds its tables in one migration of its own
([ADR-127][ADR-127], decision 9), `V14` and `V19` later add one more each to `orders`, `V20`
adds a column to its orders, `V21` adds two more to `orders`, `V15`, `V17` and `V18` change
`planning`'s solve job, `V16` seeds `access`'s company profile, `V22` lets an audit record name a
roster, `V23` adds a column to `orders`' import rows, and `V24` adds one table to `planning`:

| Version | File | Module |
|---|---|---|
| `V2` | `V2__access.sql` | `access` |
| `V3` | `V3__audit.sql` | `audit` |
| `V4` | `V4__fleet.sql` | `fleet` |
| `V5` | `V5__liveops.sql` | `liveops` |
| `V6` | `V6__messaging.sql` | `messaging` |
| `V7` | `V7__orders.sql` | `orders` |
| `V8` | `V8__planning.sql` | `planning` |
| `V9` | `V9__reporting.sql` | `reporting` |
| `V10` | `V10__list_positions_start_at_0.sql` | every module's list tables |
| `V11` | `V11__app_role_grants.sql` | what `app` may do on every module's tables |
| `V12` | `V12__audit_purge.sql` | `audit`: the purge function and its cutoff |
| `V13` | `V13__event_publication.sql` | `events`: the schema and Spring Modulith's event publication table |
| `V14` | `V14__import_rejected_rows.sql` | `orders`: a confirmed import's rejected rows |
| `V15` | `V15__solve_job_objective_and_stats.sql` | `planning`: a solve job's objective and stats, one unfinished daily job per plan, and a duplicate index dropped |
| `V16` | `V16__access_company_profile_row.sql` | `access`: the company's one profile row |
| `V17` | `V17__solve_job_seed_in_range.sql` | `planning`: a solve job's seed within the optimizer's range |
| `V18` | `V18__solve_job_stats_without_a_reached_count.sql` | `planning`: a solve job's stats with or without a replay count |
| `V19` | `V19__orders_geocode_cache.sql` | `orders`: the geocode cache |
| `V20` | `V20__orders_placed_at.sql` | `orders`: the time an order joined its date |
| `V21` | `V21__orders_geocode_requests.sql` | `orders`: the geocoding outbox and its count of tries per day |
| `V22` | `V22__audit_names_day_rosters.sql` | `audit`: a record may name a date's roster |
| `V23` | `V23__import_row_cell_texts.sql` | `orders`: an unreadable import row's cell texts |
| `V24` | `V24__planning_plan_matrix.sql` | `planning`: each plan's stored travel matrix |

Every number from `V1` to `V24` is taken, and a later migration takes the next free number. `V0_*`
is reserved for the test-only fixture in `src/test/resources/db/fixture/`, which only the tests run.
`ModuleSchemasIT` fails when a module has no schema of its name, or a schema other than
PostgreSQL's own, the fixture's and `events` belongs to no module.

- **Grants.** Flyway runs as `dispatchflow_owner`, which owns every schema and table, and the core
  connects as `app`, which owns none ([ADR-041][ADR-041], [ADR-145][ADR-145]). `V11` grants `app`
  `USAGE` on the eight schemas and, on each table, only what its adapter runs: all four of `SELECT`,
  `INSERT`, `UPDATE` and `DELETE` where rows change and go, no `DELETE` where none is ever deleted,
  no `UPDATE` where rows are only added and removed, `SELECT` and `INSERT` where they are appended
  once, `SELECT` and `INSERT` on the audit trail's two tables, and `INSERT` alone on a published
  plan's revisions. Each later migration grants on the schemas and tables it creates
  ([ADR-127][ADR-127], decision 8), as `V13` does on `events` and `V14` does on `orders.import_rejected_row`
  (`SELECT` and `INSERT`), and `DatabaseRolesIT` fails on a table that grants `app` nothing or more than its
  rows, on a function open to every role, on a function `app` may execute other than the audit
  purge, and on a schema `app` may create in ([ADR-146][ADR-146], [ADR-149][ADR-149]).
- **`ddl-auto=validate`.** At startup Hibernate checks every mapping against the migrated schema and
  never changes it (`application.properties`). It checks that each mapped table and column exists
  with a compatible type, not constraints or nullability, so the integration tests are what check
  the `CHECK` constraints below.

### How a table is mapped

Every table that an entity of ours maps is one of five kinds, and its kind decides its key. The few
that none maps are described with their schemas.

| Kind | Mapped as | Key |
|---|---|---|
| Root | An `@Entity` extending `AggregateRoot`, with a `version bigint NOT NULL` column | `id uuid` |
| Child entity | An `@Entity` the root owns through `@OneToMany` and `@OrderColumn`, listed by `position` | Its own `id uuid` |
| Value rows | An `@ElementCollection` of a value with no ID of its own ([ADR-127][ADR-127], decision 3) | None of its own: a unique over the owner and `position`, or over what the value is |
| Record | An `@Immutable` entity in the module's persistence adapter, inserted and never updated, with no version ([ADR-127][ADR-127], decision 6) | The record's natural key, or a UUID the adapter draws |
| Adapter table | An `@Entity` in an adapter's persistence package that no domain type maps, updated in place, with no version ([ADR-204][ADR-204]) | Its natural key, as an `@Id`, or an `@IdClass` for several columns |

### Keys and versions

- A root's key is its typed ID's UUID. A root keyed by another aggregate's ID uses that UUID:
  `fleet.driver` takes its account's, `liveops.delivery` and `messaging.stop_messages` their
  stop's, `liveops.route_run` its route's and `reporting.baseline` its plan's.
- A singleton keys on a constant UUID that its class documents, and a `CHECK` pins the column to it
  (`company_profile_one_row`, `fleet_register_one_row`, `messaging_settings_one_row`,
  `planning_settings_one_row`).
- `fleet.day_roster` is found by its date, so it takes a UUID beside a `date` column that is unique.
  The audit trail names the roster by that UUID ([ADR-220][ADR-220]).
- A first save stores version 0, and every save moves the version by exactly 1
  ([ADR-126][ADR-126], [ADR-057][ADR-057]).
- A foreign key runs from a child table to its root's table. `planning` adds composite ones, from a
  stop to a route of its own plan and from a revision's rows to the revision, and `reporting` one
  more, below. Two adapter tables have one as well: `orders.geocode_request` to its customer and
  `planning.plan_matrix` to its plan.
  A column that names another aggregate's row (an order's `customer`, a vehicle's `start_depot`, a
  roster entry's `driver`) is a plain `uuid` with no foreign key. `ON DELETE CASCADE` appears only
  where retention deletes the parent with its children: `access.refresh_token`,
  `access.session_contact`, `messaging.outgoing_message` and `audit.audit_record_named_record`.
  A delivery is never deleted, because retention erases its personal data and keeps its records,
  and a solve job, a proposal, a plan and a plan's revisions are never deleted either
  ([domain layer design §9.7](domain_layer/domain_layer_design.md#97-how-things-end)). A plan's route
  and stop rows are deleted only by that plan's own changes.

### Types and constraints

- **Enums** are `text`, stored by name ([ADR-126][ADR-126]), with a `CHECK … IN (…)` constraint
  whose name starts with its table and ends in `_known`. Most are `<table>_<column>_known`
  (`plan_drop_reason_known`). Some drop a word the table and column share (`baseline_outcome_known`,
  `route_lock_known`), though `delivery_outcome_outcome_known` keeps it, and a CHECK on two columns
  is named for both (`plan_redo_locks_known`). `EnumChecksIT` holds each `_known` CHECK to the
  constants of the enum its column stores, each column that stores an enum to having one, and every
  other CHECK, partial index and default to naming only those constants, as
  `plan_drop_pin_has_one_target` names `'PIN_NOT_HONOURED'` ([ADR-180][ADR-180],
  [ADR-183][ADR-183]).
- **A state with data** is a `state` or `kind` column beside nullable columns, and a `CHECK` per
  state says which columns each state fills (for example `user_account_state_times`). The migration
  is the second line of defence: the `@PostLoad` check on the root is the first.
- **Ordered lists** have a `position integer NOT NULL` column and a `UNIQUE (owner, position)` that
  is `DEFERRABLE INITIALLY DEFERRED`, because Hibernate rewrites the indexes row by row. Nothing in
  the schema keeps the positions contiguous, and Hibernate loads a missing one as a `null` element,
  so every root's load check refuses a gap first, through the kernel's `StoredLists`. `V10` checks
  `position >= 0` on each list table, because Hibernate fails on a negative position while it loads
  the list, before any check runs ([ADR-128][ADR-128], decision 4).
- **Instants** are `timestamptz`, kept to the microsecond, so an instant the domain compares after a
  load is cut to the microsecond before it is stored: `CorrectedTime` cuts a device's instants, and
  the `Clock` port requires its `now()` to be cut ([ADR-128][ADR-128], decision 5). An Israel-local
  date and time (`IsraelDateTime`) is `timestamp(6)` with no zone, a date is `date`, and a time of
  day is `time`, and the session runs in UTC ([ADR-088][ADR-088]).
- **Weights and volumes** are `numeric(8, 2)` kilograms and `numeric(9, 2)` litres
  ([ADR-061][ADR-061]). The figures that a drop or a violation reports are plain `numeric`.
- **Durations.** A bare `java.time.Duration` is `bigint` nanoseconds, through the shared adapter's
  `DurationConverter`, so every module stores one the same way and exactly ([ADR-128][ADR-128],
  decision 3). `planning` does: a leg's travel time (`leg_in_travel`, `leg_to_end_travel`), a late
  stop's `late`, a violation's `exceeded_by` and the fixed cost per vehicle. A solve limit is
  nanoseconds too, through its own converter. A service time is whole seconds in a `bigint`
  (`default_service_time`, `service_time_seconds`), and `reporting.baseline.driver_hours` is
  `bigint` nanoseconds through its own converter, so that a fraction of a second is kept
  ([ADR-109][ADR-109]). A time of day inside a plan is `bigint` seconds (`*_seconds`) beside a
  `date`.
- **Personal data** is nullable where retention anonymizes a row in place (`user_account`, `driver`,
  `customer`, `customer_order`). In each, a `CHECK` keeps every column that anonymizing clears null
  in an anonymized row, and the load check enforces it too.
- **Advisory locks** are taken with `pg_advisory_xact_lock(hashtext('<module>:<lock>:' || value))`,
  so each module's locks have their own names and are released at commit
  ([ADR-127][ADR-127], decision 9). The modules take `access:active-admins`, `access:seed`,
  `liveops:alert-dedupe-key:<key>`, `messaging:daily-cap:<day>`, `orders:confirm-import`, which a
  confirmation takes before its dates' locks, `orders:date-capacity:<date>`,
  `orders:geocode-cap:<day>`,
  `planning:plan-date:<date>` and `planning:solve-lane:<lane>`. A solve job is claimed with
  `FOR UPDATE SKIP LOCKED` and no lane lock: the lane's lock guards its count of queued jobs and
  which plans hold one, and a claim only moves a job from queued to started on the same plan, so a
  request that races it reads the lane no emptier than it is ([ADR-187][ADR-187]). Each reads
  after its lock, which sees the rows committed while it
  waited only under READ COMMITTED, so every connection pins that level in its login options,
  which no role's or database's setting overrides. A read-only transaction, which takes no row or
  advisory lock, may ask for REPEATABLE READ instead, and a view's does; Spring, or Hikari where
  Spring could not, sets the level back after it ([ADR-178][ADR-178], [ADR-179][ADR-179]). A
  transaction takes its advisory lock before any row lock of the records it guards, so it never
  deadlocks over an advisory lock. One that takes two keys takes them in one fixed order, by key
  text: the import preview takes one per date in ascending date order, which is that key-text order
  ([ADR-162][ADR-162] decision 6).

### Choices worth knowing

- **An import row's errors are JSON text.** `orders.import_row.errors` holds a list of `DomainError`
  records through `RowErrorsConverter`, which admits only records under `com.dispatchflow`
  ([ADR-127][ADR-127], decision 7). An unreadable row's `field_errors` column and a confirmed
  import's `import_rejected_row.errors` use the same converter. The only other JSON in the modules' schemas
  is an unreadable row's `cell_texts`, its cells' text by column, which is personal data and only
  shown ([ADR-228][ADR-228]), and a stored matrix's `plan_matrix.locations`, personal data too
  ([ADR-231][ADR-231]). Every other value is relational. Because `import_rejected_row` is never
  deleted, renaming or moving an error record an import can raise, its enclosing interface or one of
  its components, kernel records included, needs a migration that rewrites
  `import_rejected_row.errors` too, for as long as the table exists ([ADR-172][ADR-172]). Renaming an
  import column needs one that also clears or rewrites `import_row.cell_texts`, or a preview open at
  the deploy can't be loaded, and so never expires.
  `RowErrorsConverterTest.GivenTheStoredFormOfAnErrorAnImportKeeps_WhenRead_ThenItIsThatError`
  pins the stored form of every such error and fails the build until the migration is written.
- **A session's contact times are a set.** `access.session_contact` is keyed by the session and the
  instant, with no position, so a contact is one inserted row and a drop deletes only the old ones
  ([ADR-127][ADR-127], decision 10).
- **`orders.customer.normalized_address` is stored, not derived.** `Customer` sets it with the
  address, so that `listMatchCandidatesAt` finds a match by index. It holds the result of the normalization
  rules of the day it was set. If those rules change, every stored value goes stale and an import
  would miss matches until a migration recomputes the column.
- **The customer search scans the table.** The dispatcher's substring search runs `ILIKE`/`LIKE`
  over `orders.customer` by name, normalized address and E.164 phone (FR-134, FR-398, #196), with
  no index of its own: at a pilot's scale the scan is well under the budget, and `pg_trgm` is not
  adopted ([ADR-192][ADR-192]).
- **Records through adapter entities.** The records of
  [domain layer design §3.2](domain_layer/domain_layer_design.md#32-records) stay free of
  annotations, and an `@Immutable` entity in the adapter stores each: `audit.audit_record`,
  `liveops.kept_position`, `messaging.inbound_reply` and `messaging.opt_out`. Reporting's
  `baseline_outcome` and planning's `plan_revision` are stored the same way.
- **A child that moves between parents is owned by the root.** A plan's stops move between its routes
  and keep their IDs, so `Plan` holds every stop in one collection of its own that alone creates and
  deletes them, and a route's list only says which stops it serves
  ([ADR-127][ADR-127], decision 11). See [`planning`](#planning-v8-v15-v17-v18-v24).
- **A date the adapter writes after the insert.** `liveops.route_run.delivery_date` and
  `liveops.alert.delivery_date` are columns the aggregates do not map ([ADR-127][ADR-127],
  decision 12). See [`liveops`](#liveops-v5).
- **Columns the database fills.** `fleet.driver.registration_order` and `messaging.opt_out.appended`
  are `GENERATED ALWAYS AS IDENTITY`. The entities do not write them, and a query orders by them.
- **State no entity maps.** `reporting.baseline.outcome` is a column its default writes and the key
  `baseline_settles_its_plan` reads, and `messaging.counted_answer` and `orders.geocode_tries` are
  tables only native SQL writes and reads ([ADR-128][ADR-128], decision 2; ADR-204 decision 8).
  None holds personal data.
  `PersonalColumnsIT` fails on a column of a module schema that no entity maps and these choices
  don't name, so personal data can't sit out of the marks' sight ([ADR-181][ADR-181]).
  `ddl-auto=validate` and `just core-schema-draft` don't see them or the two dates above, so a
  migration drafted from the mapping must keep them.

## Schemas

### `access` (V2, V16)

The aggregates `UserAccount`, `Session` and `CompanyProfile`
([§4.1](domain_layer/domain_layer_design.md#41-access)).

```mermaid
erDiagram
    user_account ||--o{ user_account_role : "has"
    user_account ||--o{ credential_link : "is sent"
    session ||--o{ refresh_token : "holds"
    session ||--o{ session_contact : "records"
    user_account {
        uuid id PK
        bigint version
        text email UK
        text state
    }
    session {
        uuid id PK
        uuid account "no foreign key"
        text state
    }
    company_profile {
        uuid id PK "one constant key"
    }
```

| Table | Holds | Key |
|---|---|---|
| `user_account` | An account: email and who set it, password hash, state, language, generation, terms acceptance | `id` |
| `user_account_role` | One row per role, `ADMIN`, `DISPATCHER` or `DRIVER` | `(user_account_id, role)` |
| `credential_link` | A set-password, recovery or email-change link: token hash, issue and expiry times, status. A child entity | `id`, and a deferred unique on `(user_account_id, position)` |
| `session` | A sign-in: the account, both generations, state, opening and last-password times | `id` |
| `refresh_token` | A session's tokens, each `CURRENT`, `EXCHANGED`, `REPLACED` or `SUPERSEDED`. A child entity | `id`, and a deferred unique on `(session_id, position)` |
| `session_contact` | The instants a session was contacted. Value rows | `(session_id, contacted_at)` |
| `company_profile` | The company's name, language, default delivery window and default service time. A singleton | A constant UUID |

What the constraints enforce:

- **An account's state.** `user_account_state_times`: an `ACTIVE` account has neither a deactivation
  nor an anonymization time, a `DEACTIVATED` one has the first, an `ANONYMIZED` one has both.
- **One account per address** (BR-45). `user_account_email_unique` is a unique over `email`. A
  `NULL` is distinct, so anonymized accounts hold no address between them, and the adapter answers a
  violation of that one constraint, by name, with `EmailInUse`. `user_account_email_set_whole` has
  `email_set_by` and `email_set_at` both null or both set. `user_account_anonymized_holds_nothing`:
  an `ANONYMIZED` account holds no email, no record of who set it, and no password hash.
- **A link's kind.** `credential_link_email_change_whole`: only an email-change link carries
  `new_email` and `requested_by`.
- **A token's state.** `refresh_token_state_has_time`: every state but `CURRENT` has a `state_at`.
  `refresh_token_exchanged_has_successor`: only an `EXCHANGED` token names its successor.
- **A session's end.** `session_revoked_has_time`: a `REVOKED` session has `revoked_at`.
- **Partial indexes** for the lookups the ports make: the active Admins
  (`user_account_role_admin`, where `role = 'ADMIN'`), the accounts whose deactivation is due
  (`user_account_deactivated_at`), a user's open links (`credential_link_open`) and a session's
  current token (`refresh_token_current`). Links and tokens are found by their token's hash, never
  by the token, and each hash is unique across every link or every token
  (`credential_link_token_hash`, `refresh_token_token_hash`), because each lookup expects one row.
- **Deletion.** An account is anonymized in place, never deleted, so its children have no cascade.
  A session is to be deleted 30 days after it ends, its tokens and contacts with it; that purge
  isn't built yet.
- **The company profile's one row.** A migration seeds the single `company_profile` row (V16) at
  version 0, under the constant key `company_profile_one_row` pins, so every database has the
  profile from the first boot and no code creates it ([ADR-190][ADR-190]). It starts as
  `DispatchFlow`, in Hebrew, with a default window of 08:00–20:00 and no default service time until
  FR-89 is built.

### `audit` (V3, V12, V22)

The append-only audit trail ([§4.8](domain_layer/domain_layer_design.md#48-audit),
[ADR-110][ADR-110]). It holds only IDs, codes, enums, numbers and instants.

```mermaid
erDiagram
    audit_record ||--o{ audit_record_named_record : "names"
    audit_record {
        uuid id PK "drawn by the adapter"
        timestamptz at
        text operation
        text outcome
    }
```

| Table | Holds | Key |
|---|---|---|
| `audit_record` | One record: when, account, session, app and its version, operation, outcome, error code, trace ID. A record, never updated | A random `id` the adapter draws, so two records with the same content are two rows |
| `audit_record_named_record` | The records an audit record names, in the order given: a kind and an ID. Value rows | A deferred unique on `(audit_record_id, position)` |

- `audit_record_app_whole`: `app` and `app_version` are both null or both set, and `app` is `WEB` or
  `PHONE`.
- `audit_record_refused_has_code`: a `REFUSED` record has an `error_code`, and no other does.
- `audit_record_named_record_kind_known` lists the 15 kinds a record may name
  (`V22` adds `DAY_ROSTER`, [ADR-220][ADR-220]).
- `audit_record_at` serves the purge of records older than a year.
- `app` may only insert and read both tables (`V11`, [ADR-041][ADR-041]), so the core can neither
  change nor delete a record.

Two functions of `V12`, both owned by `dispatchflow_owner`, are the only way a record is deleted
([ADR-041][ADR-041], [ADR-075][ADR-075], [ADR-149][ADR-149]):

| Function | Does | Who may run it |
|---|---|---|
| `audit.purge_expired_records()` | Deletes every record made before `audit.retention_cutoff(now())`, its named records by cascade, and returns how many records it deleted. It takes no date, runs with its owner's rights (`SECURITY DEFINER`) and a `search_path` fixed to `pg_catalog, pg_temp`, and its cutoff, a `STABLE` expression, lets it read `audit_record_at` | `app`, and no other role but the owner |
| `audit.retention_cutoff(asked_at)` | The instant before which a record is past its year: the same `Asia/Jerusalem` local time a year earlier, which `AuditRecord.retentionCutoff` computes too. A year before 29 February is 28 February. A local time the clocks skipped or repeated stands for the earlier of its two instants, so no record goes before its year is up. `STABLE`, with a SQL-standard body | The owner alone, so only the purge calls it |

- Nothing calls the purge yet: `JpaAuditRecords.purgeExpired` and `PurgeExpiredAuditRecords`
  throw `UnsupportedOperationException` until the nightly retention run calls it at 03:00
  ([ADR-121][ADR-121], decision 9).
- `AuditTrailGuaranteesIT` proves both guarantees as `app`: an `UPDATE` or `DELETE` on either table
  is refused with SQLSTATE `42501`, the purge keeps a record exactly at its cutoff and deletes one
  a microsecond older, and another role may run neither function. It also compares the database's
  cutoff with the domain's at every clock change and leap day up to 2036.
- `app` may insert, so the trail is append-only, not unforgeable: a compromised core could add a
  backdated record or a named record ([ADR-149][ADR-149], Risk).

### `fleet` (V4)

The aggregates `Driver`, `FleetRegister` and `DayRoster`
([§4.2](domain_layer/domain_layer_design.md#42-fleet)). Nothing deletes a driver, the register or a
roster, so no foreign key cascades.

```mermaid
erDiagram
    driver ||--o{ driver_weekly_shift : "works"
    fleet_register ||--o{ depot : "lists"
    fleet_register ||--o{ vehicle : "lists"
    day_roster ||--o{ roster_entry : "rosters"
    day_roster ||--o{ unavailable_vehicle : "marks"
    driver {
        uuid id PK "the account's UUID"
        bigint registration_order "database-drawn"
        text status
    }
    fleet_register {
        uuid id PK "one constant key"
    }
    day_roster {
        uuid id PK
        date date UK
    }
```

| Table | Holds | Key |
|---|---|---|
| `driver` | A driver: status, retirement and anonymization times, name and phone, default shift and vehicle | `id`, the driver's account UUID |
| `driver_weekly_shift` | The weekly shift template, at most one shift per weekday. Value rows | `(driver_id, day)` |
| `fleet_register` | The register itself, which has no column but its key and version. A singleton | A constant UUID |
| `depot` | A depot: name, location, opening hours, retirement time. A child entity | `id`, and a deferred unique on `(fleet_register_id, position)` |
| `vehicle` | A vehicle: name, plate, capacity, start and end depot, retirement time. A child entity | `id`, and a deferred unique on `(fleet_register_id, position)` |
| `day_roster` | A date's roster | `id`, and a unique `date` |
| `roster_entry` | A driver's entry: shift, vehicle choice, availability. Value rows, in the order rostered | Deferred uniques on `(day_roster_id, position)` and on `(day_roster_id, driver)` |
| `unavailable_vehicle` | The vehicles marked unavailable on the roster's date. Value rows | A deferred unique on `(day_roster_id, position)` |

- **A driver's status.** `driver_active_has_no_times`, `driver_retired_has_retired_at` and
  `driver_anonymized_has_anonymized_at` tie each status to its times. `driver_contact_whole` has
  `name` and `phone` both null or both set, and `driver_anonymized_has_no_contact` has both null
  for an `ANONYMIZED` driver.
- **One roster per date.** `day_roster_one_per_date` is a unique over `date`. A second roster for a
  date is a race that `DayRosterRepository.add` answers with `StaleVersion`.
- **One entry per driver.** `roster_entry_driver_once` is deferred, as the position unique is,
  because Hibernate rewrites a list's rows one by one.
- **A vehicle choice.** `roster_entry_assigned_has_vehicle`: an entry's `vehicle` is set exactly
  when its `vehicle_choice` is `ASSIGNED`. The other choices are `NOT_SET` and `NO_VEHICLE`.
- **Wholeness.** `depot_location_whole` has latitude and longitude both null or both set, and
  `depot_hours_whole` has `opens` and `closes` both null or both set.
- **`driver_retired_at`** is a partial index, where `status = 'RETIRED'`, for the retention job.
- **Registration order.** `registration_order` orders `DriverRepository.listAll()`.
- **Who writes and reads a roster** (#210). `FillDayRoster`, `ChangeShift`, `AssignVehicle` and
  `UnassignVehicle` store a date's roster through `DayRosterRepository`, which a first change opens:
  a roster row appears only once a dispatcher rosters someone on the date, and a fill that rosters
  nobody stores none. They add entries and rewrite them in place, so `app` needs no `DELETE` on
  these tables. `JpaFleetViews.getRoster` reads the version, the entries and the unavailable vehicles by
  path, without loading the aggregate (ADR-178), and `FleetFactsService` loads the aggregate for a
  solve. A date with no row reads as an empty roster with no version.

### `liveops` (V5)

The aggregates `Delivery`, `RouteRun` and `Alert`, and the position record
([§4.5](domain_layer/domain_layer_design.md#45-live-operations)).

```mermaid
erDiagram
    delivery ||--o{ delivery_outcome : "records"
    delivery ||--o{ held_report : "holds"
    route_run ||--o{ route_run_pending_stop : "leaves"
    delivery {
        uuid id PK "the stop's UUID"
        uuid order_id "no foreign key"
        integer attempt
    }
    route_run {
        uuid id PK "the route's UUID"
        text status
        date delivery_date "written after the insert"
    }
    alert {
        uuid id PK
        text kind
        text dedupe_key UK
        date delivery_date "written after the insert"
    }
    kept_position {
        uuid id PK "drawn by the adapter"
        uuid route
        timestamptz recorded_at
    }
```

| Table | Holds | Key |
|---|---|---|
| `delivery` | A stop's delivery for one attempt: its order, the attempt and the driver's arrival | `id`, the stop's UUID |
| `delivery_outcome` | The outcome records, the original first and then each correction: a delivered or failed outcome with its proof or reason, who recorded it, and its origin. Value rows | A deferred unique on `(delivery_id, position)` |
| `held_report` | A report held for a dispatcher: an outcome, the driver, route, revision and times, what it overrides, and its state. A child entity | `id`, the `HeldReportId`, and a deferred unique on `(delivery_id, position)` |
| `route_run` | A route's run: who started it and why, its status, who finished it and when, the confirmed revision | `id`, the route's UUID |
| `route_run_pending_stop` | The stops a finished run left without an outcome, in the route's order. Value rows | A deferred unique on `(route_run_id, position)` |
| `alert` | An alert: its kind and the subject columns that kind names, its dedupe key, raise time, state and acknowledgement | `id`, and a unique `dedupe_key` |
| `kept_position` | A position a route kept: route, driver, point, recorded and received times. A record | A random UUID the adapter draws |

- **An outcome is a kind plus its columns.** `delivery_outcome_delivered_whole` and
  `delivery_outcome_failed_whole`: `left_at_door` is set exactly for `DELIVERED`, and
  `failure_reason` exactly for `FAILED`. A proof belongs to a delivered outcome only, a proof's note
  needs its file and its file needs its kind, and `failure_text` goes only with `OTHER`
  (`delivery_outcome_proof_only_delivered`, `_proof_file_has_kind`, `_proof_note_has_file`,
  `_failure_text_only_other`). `held_report` carries the same outcome columns with the same
  constraints, under the prefix `held_report_`.
- **An outcome's origin.** The origin is `REPORTED`, `CONFIRMED_HELD`, `ON_BEHALF` or `CORRECTION`,
  and each sets its own columns: a route for `REPORTED` and `ON_BEHALF`
  (`delivery_outcome_route_named`), a revision and three report times for `REPORTED` only
  (`delivery_outcome_report_whole`, BR-44, BR-110), a confirmed report for `CONFIRMED_HELD`
  (`delivery_outcome_confirmation_named`), and a time for `CORRECTION`, the only origin with a
  reason (`delivery_outcome_correction_dated`, `delivery_outcome_reason_only_correction`).
- **The arrival.** `delivery_arrival_whole`: the five `arrival_*` columns are all null or all set.
- **A held report's state.** `held_report_decision_dated`: every state but `OPEN` has `state_at`.
  `held_report_dispatcher_named`: only `CONFIRMED` and `REFUSED_BY_DISPATCHER` name a dispatcher
  in `state_by`. `held_report_open` is a partial index, where `state = 'OPEN'`, for the dispatcher's
  list.
- **A run's end.** `route_run_finished_whole`: a `FINISHED` run has `finished_at` and `finished_by`.
- **An alert's subject.** `alert_kind_known` lists the 10 kinds, and each subject column is set
  exactly for the kinds that name it: `route` for all but `LOW_RATING`, `stop` for six kinds,
  `revision` for `STOP_AT_RISK` and `ROUTE_CHANGE_UNCONFIRMED`, `driver` for `DRIVER_PROBLEM` and
  `REPORT_REFUSED`, and `problem`, `held_report`, `refused_fact` and `rating_request` each for one
  kind (the `alert_*_named` constraints). `alert_acknowledged_whole`: an `ACKNOWLEDGED` alert has
  `acknowledged_by` and `acknowledged_at`.
- **One alert per key.** `alert_dedupe_key_unique` allows one alert for a dedupe key, open or
  acknowledged ([ADR-107][ADR-107]). It is the backstop: `JpaAlertRepository.addUnlessKeyTaken` takes
  the key's advisory lock, `liveops:alert-dedupe-key:<key>`, and looks for the key with a query. It
  stores the alert only when none holds it. A taken key is therefore found by a query and not by a
  failed insert, so the caller's transaction stays usable and the alert's events are not published.
- **Retention.** The partial indexes `delivery_outcome_personal_data` and `held_report_personal_data`
  find the rows whose proof file, failure text or correction reason retention may erase (NFR-31,
  NFR-184). `kept_position_received_at` is for the deletion of positions 7 days after receipt, and
  `kept_position_latest` finds a route's last two positions, newest first. The erasing
  itself isn't built yet.
- **`delivery_order_attempt`** serves the lookup of one attempt's delivery for an order.

**The `delivery_date` columns.** A route's run and an alert hold no date, since the date belongs to
the route's plan, and the classes do not map one. The `liveops` adapter still keeps it beside the
row: `listForDate` reads a date's runs by it (`route_run_delivery_date`), and `alert_open_on` indexes a
date's open alerts. `add` first inserts the row, through Hibernate, and then writes the date with one
native `UPDATE … WHERE delivery_date IS NULL` in the same transaction. It throws `AssertionError` when
that does not update exactly one row, which means the caller added an aggregate it had loaded.

- **Why it is nullable:** Hibernate inserts the row first, without the date.
- **What it costs:** the schema cannot refuse a row stored without its date, and a run or alert
  without one is invisible to the lookups by date. Only the adapter writes these tables, so the
  rule rests on that.
- **What it buys:** the date stays out of the domain classes, and the lookups by date use an index.

**Where the records live.** Of the public values that `Delivery` keeps in columns of its own,
`ArrivalRecord` sits beside it in `domain.delivery`, and `OutcomeRecord`, `HeldReport`, `HeldState`,
`Origin` and `CorrectionReason` sit in `com.dispatchflow.liveops.domain.outcome`, because each is
about an outcome. No class there depends on `domain.delivery`, so the two packages form no cycle
([ADR-125][ADR-125]). The package-private `StoredOutcomeRecord`,
`StoredOutcome` and `StoredHeldReport` in `domain.delivery` store them: an outcome record, which has
no ID, as an embeddable with its origin as a kind plus nullable columns, and a held report as a child
entity ([ADR-127][ADR-127], decision 3).

### `messaging` (V6)

The aggregates `StopMessages`, `RatingRequest` and `MessagingSettings`, the day's counted answers
and two records ([§4.6](domain_layer/domain_layer_design.md#46-recipient-messaging),
[ADR-108][ADR-108]).

```mermaid
erDiagram
    stop_messages ||--o{ outgoing_message : "sends"
    rating_request ||--o{ rating_request_comment : "collects"
    stop_messages {
        uuid id PK "the stop's UUID"
    }
    outgoing_message {
        uuid id PK
        text type
        integer sequence
        text state
    }
    messaging_settings {
        uuid id PK "one constant key"
    }
    counted_answer {
        uuid answer_id PK
        date day
    }
    inbound_reply {
        text provider_id PK
    }
    opt_out {
        uuid id PK
        bigint appended "database-drawn"
    }
```

| Table | Holds | Key |
|---|---|---|
| `stop_messages` | A stop's messages, which has no column but its key and version | `id`, the stop's UUID |
| `outgoing_message` | One message: type, sequence, phone, text, state, provider reference, drop cause. A child entity | `id`, a unique on `(stop_messages_id, type, sequence)`, and a deferred unique on `(stop_messages_id, position)` |
| `counted_answer` | The reply answers counted toward a day's cap. No entity: native SQL writes and reads it | `answer_id` |
| `rating_request` | A rating request: its stop, phone, rating, and the state of its reminder and its thank-you | `id` |
| `rating_request_comment` | The comments received, in order. Value rows | A deferred unique on `(rating_request_id, position)` |
| `messaging_settings` | The company's two switches and its dispatch phone. A singleton | A constant UUID |
| `inbound_reply` | An SMS reply kept, with its phone, text and time. A record | `provider_id`, the provider's own identifier |
| `opt_out` | The opt-out history: a phone's hash, `OPTED_OUT` or `OPTED_IN`, the time, the dispatcher. A record | A UUID the adapter assigns |

- **Sent at most once.** `outgoing_message_once` is a unique over a message's stop, type and
  sequence (NFR-191). It is not deferred, and the position unique is.
- **A message's state.** `outgoing_message_accepted_has_reference`: only an `ACCEPTED` message has a
  `provider_reference`. `outgoing_message_dropped_has_cause`: only a `DROPPED` one has a
  `drop_cause`.
- **A request's rating.** `rating_request_rated_whole` has `rating` and `rated_at` both null or both
  set. `reminder` and `thank_you` are `NOT_YET`, `SENT` or `SKIPPED`.
- **An opt-in.** `opt_out_opt_in_has_dispatcher`: only a dispatcher removes an opt-out (FR-380).
  `opt_out` keeps a hash, never the phone, and a phone's latest entry is the one with the highest
  `appended`, whatever its time ([ADR-108][ADR-108]).
- **A reply is kept once** by `provider_id` (NFR-199), and is to be deleted after 90 days (NFR-184).
  Neither receiving a reply nor deleting one is built yet.
- **Partial indexes** for the lookups the ports make: the messages the sender may claim
  (`outgoing_message_claimable`, where `state` is `PENDING` or `UNKNOWN`, oldest trigger first), when
  a phone was last messaged (`outgoing_message_accepted_to`, where `state = 'ACCEPTED'`) and the
  latest request sent to a phone (`rating_request_open_for`, where `phone IS NOT NULL`).

### `orders` (V7, V14, V19, V20, V21, V23)

The aggregates `Customer`, `Order` and `ImportBatch`
([§4.3](domain_layer/domain_layer_design.md#43-customers--orders)). Nothing deletes a customer, an
order or an import, so no foreign key cascades, and no foreign key joins two aggregates: an order
names its customer by ID only.

```mermaid
erDiagram
    customer ||--o{ customer_address_flag : "is flagged"
    customer ||--o{ geocode_request : "waits to be geocoded"
    import_batch ||--o{ import_row : "previews"
    import_batch ||--o{ import_rejected_row : "keeps once confirmed"
    customer {
        uuid id PK
        text normalized_address "stored beside address"
        text state
    }
    customer_order {
        uuid id PK
        uuid customer "no foreign key"
        date date
        text state
        timestamptz placed_at
    }
    import_row {
        integer position
        text kind
        text errors "JSON text"
        text cell_texts "JSON text"
    }
    import_rejected_row {
        integer position
        integer row_number
        text errors "JSON text"
    }
    geocode_cache {
        text address_norm PK
        text provider PK
        text quality
    }
    geocode_request {
        uuid customer_id PK, FK
        text address_norm PK
        timestamptz requested_at PK
        timestamptz tried_at
    }
    geocode_tries {
        date day PK
        integer tried
    }
```

| Table | Holds | Key |
|---|---|---|
| `customer` | A customer: name, phone, address and its normalized form, note, location kind and point, match quality, default window and service time, state | `id` |
| `customer_address_flag` | The doubts about a customer's location, each flag once. Value rows | `(customer_id, flag)` |
| `customer_order` | An order: customer, date, window, weight, volume, service time, priority, recipient and access details, attempt, state, the time it joined its date (`placed_at`, BR-71) and its last change. `order` is reserved in PostgreSQL | `id` |
| `import_batch` | An uploaded file: its hash, encoding (`UTF_8` or `WINDOWS_1255`), preview time, state | `id` |
| `import_row` | A preview's rows, in row order. Value rows, and a batch that leaves the preview keeps none | A deferred unique on `(import_batch_id, position)` |
| `import_rejected_row` | The rows a confirmed import left out, in row order: each one's number and reasons, never its contents. Value rows, written once at confirmation and kept with the batch, which nothing deletes | A deferred unique on `(import_batch_id, position)` |
| `geocode_cache` | A geocoder's found answer for one cut address text: the point, our match quality, the provider's own answer type and score, when it was fetched and last used (FR-13, ADR-173 decision 3). An adapter table, which no aggregate maps; a lookup inserts a row and moves its last use, and nothing deletes one until retention is built (NFR-259) | `(address_norm, provider)` |
| `geocode_request` | The geocoding outbox: a customer's normalized address waiting to be geocoded, when it was requested and last tried (FR-12, FR-64, DL §12). An adapter table, which no aggregate maps; a registration or an import's confirmation writes a row in its transaction, the geocoding job claims the due ones and deletes each once it is answered or given up on, or without a lookup when its customer no longer has that address or was placed by hand | `(customer_id, address_norm, requested_at)` |
| `geocode_tries` | How many requests the geocoding job claimed on each Israel day, which NFR-135 caps at 1,000. An adapter table in native SQL, with no personal data (ADR-204 decision 8) | `day` |

- **A customer's location.** `customer_location_has_point`: a `MISSING` location has no point and
  the others have one. `customer_location_point_whole` has latitude and longitude both null or both
  set. `customer_geocoded_has_quality`: only a `GEOCODED` location has a `match_quality`.
- **A customer's state.** `customer_state_since`: an `ACTIVE` customer has no `state_since`, and a
  retired or anonymized one has. `customer_normalized_with_address`: `address` and
  `normalized_address` are both null or both set. `customer_anonymized_holds_nothing`: an
  `ANONYMIZED` customer has a `MISSING` location and none of its personal columns.
- **An order's state.** `customer_order_cancelled_at`: a `CANCELLED` order has `cancelled_at`. The
  window is `starts_at` and `ends_at`, because PostgreSQL reserves `end`. `placed_at` (V20) is when
  the order joined its date: placing it, rescheduling it and putting it back to another date set it,
  and a publication compares it with the solve's request (BR-71). The load check refuses a
  `cancelled_at` or a `placed_at` after `last_changed_at`.
- **One reference per date** (FR-211). `customer_order_reference_unique_on_date` is a partial
  unique index on `(date, reference)` over the uncancelled orders that have a reference. Placing,
  moving and putting back an order read the date's orders under its lock first, so the index is
  the backstop for a write that skipped the lock.
- **A batch's state.** `import_batch_state_since`: a `PREVIEWED` batch has no `state_since`, and a
  confirmed, discarded or expired one has.
- **A row's kind.** `import_row_parsed_has_line`: a `PARSED` row has an address, date, weight,
  volume, priority and leave-at-door flag. `import_row_unreadable_has_no_line`: an `UNREADABLE` row
  has none of the line's 18 columns, and it has `field_errors`
  (`import_row_unreadable_has_field_errors`). `import_row_parsed_has_no_cell_texts`: only an
  `UNREADABLE` row may have `cell_texts`. The parser, not a check, gives none to a row whose cells
  don't line up with the header.
- **A rejected row's number.** `import_rejected_row_number_after_header`: `row_number >= 2`, the
  header being row 1 and a data row 2 or more (FR-412). `import_rejected_row_not_negative`:
  `position` is 0 or more, as `V10` makes every list's. The table holds no personal value, only
  IDs, dates and codes (an `AmbiguousAddress` holds customer IDs), as the event publication table
  holds. A customer ID stops pointing to anyone once the customer is anonymized (NFR-260), so a
  confirmed batch keeps the table while it keeps none of `import_row`'s contents (FR-414, FR-417,
  [ADR-172][ADR-172]).
- **The geocode cache.** `geocode_cache_quality_known` lists `EXACT`, `PARTIAL` and `AMBIGUOUS`;
  `geocode_cache_point_in_range` keeps the point in degrees, and `geocode_cache_used_after_fetched`
  a row's last use at or after its fetch. The key holds the provider, `esri` or `esri-fake`, so an
  answer the fake gave is never served once Esri is selected. `address_norm`, `lat` and `lon` are
  personal data, which the data inventory lists; `app` may read, insert and update, and not delete.
- **The geocoding outbox.** `geocode_request_tried_after_requested` keeps a try at or after its
  request, and its key names a request by its customer, address and time, which is how the job
  deletes it; ties between requests made at one instant are broken by the customer. The job claims the oldest due rows with `FOR UPDATE SKIP LOCKED`, so two
  runs never claim one, and adds them to the Israel day's `geocode_tries` in one upsert;
  `geocode_tries_not_negative` keeps a count at 0 or more. The flagged-addresses page's backlog
  reads both tables, and each request's customer, without a lock (`CustomerSummaries.getGeocodingBacklog`, #396). `address_norm` is personal data, which
  the data inventory lists; `app` may read, insert, update and delete requests, and read, insert
  and update counts. A waiting request's `address_norm` must stay in normal form, so a change to the
  normalizer, such as a new abbreviation, rewrites this column too, as it rewrites the customers'.
  A row the job can't rebuild is marked tried, left out of the claim and logged at ERROR by its
  customer, so it never stops the others.
- **Partial indexes** for the lookups the ports make: an import row's match, which reads only active
  customers (`customer_active_by_address`), a date's uncancelled orders
  (`customer_order_uncancelled_by_date`), the hourly sweep of open previews
  (`import_batch_previewed_at`, where `state = 'PREVIEWED'`), and the retention job's lookups of
  retired and active customers and of orders not yet anonymized.
- **`customer_order.anonymized`** records that the row's recipient, note, access details and
  reference are null, which `customer_order_anonymized_holds_nothing` enforces, as the load check
  does.

### `planning` (V8, V15, V17, V18, V24)

The aggregates `SolveJob`, `ReoptimizationProposal`, `PlanningSettings` and `Plan`, and a plan's
revisions ([§4.4](domain_layer/domain_layer_design.md#44-planning)). Jobs, proposals, settings,
plans and revisions are never deleted, so no foreign key cascades.

```mermaid
erDiagram
    solve_job ||--o{ solve_job_violation : "fails with"
    solve_job ||--o{ solve_job_route : "results in"
    solve_job ||--o{ solve_job_stop : "results in"
    solve_job ||--o{ solve_job_drop : "results in"
    solve_job ||--o{ solve_job_excluded_vehicle : "results in"
    reoptimization_proposal ||--o{ reoptimization_proposal_route : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_stop : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_drop : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_excluded_vehicle : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_withdrawal : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_late_stop : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_vehicle_without_position : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_driver_change : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_changed_order : "proposes"
    reoptimization_proposal ||--o{ reoptimization_proposal_goods_hand_over : "proposes"
    plan ||--o{ route : "has"
    plan ||--o{ planned_stop : "creates and deletes"
    route ||--o{ planned_stop : "serves, in order"
    plan ||--o{ plan_drop : "drops"
    plan ||--o{ plan_excluded_vehicle : "excludes"
    plan ||--o{ plan_pin : "pins"
    plan ||--o{ plan_violation : "reports"
    plan ||--o{ plan_undo : "journals"
    plan ||--o{ plan_redo : "journals"
    plan ||--o{ plan_revision : "appends"
    plan_revision ||--o{ plan_revision_route : "holds"
    plan_revision ||--o{ plan_revision_stop : "holds"
    plan ||--o| plan_matrix : "was solved with"
    solve_job {
        uuid id PK
        uuid plan_id "no foreign key; one unfinished daily job each"
        text lane
        text phase
        bigint objective_travel "one of seven terms"
        text solver_version "one of four stats"
    }
    plan {
        uuid id PK
        date delivery_date "unique while uncancelled"
        text status
    }
    plan_matrix {
        uuid plan_id PK, FK
        bytea locations_hash "SHA-256"
        jsonb locations "nullable"
    }
    route {
        uuid id PK
        uuid plan_id FK
    }
    planned_stop {
        uuid id PK
        uuid plan_id FK
        uuid route_id FK "with plan_id, to route"
        integer position
    }
    plan_revision {
        uuid plan_id PK
        integer revision PK
    }
    planning_settings {
        uuid id PK "one constant key"
    }
```

| Table | Holds | Key |
|---|---|---|
| `solve_job` | A call to the optimizer: plan, lane (`DAILY` or `REOPTIMIZATION`), solver, solve limit, seed, basis revision, phase with the times each phase keeps, a failed job's reason, a succeeded daily job's seven objective terms, and the search's stats: the solver's version, the budget reached when the search returned a solution, and the search time | `id`, the `JobId` |
| `solve_job_violation`, `solve_job_route`, `solve_job_stop`, `solve_job_drop`, `solve_job_excluded_vehicle` | A job's failure violations, and a succeeded daily job's routes, stops, drops and excluded vehicles. Value rows | A deferred unique on `(solve_job_id, position)`. A stop's is also unique on `(solve_job_id, route_position, stop_position)` |
| `reoptimization_proposal` | A re-optimization's result waiting for a dispatcher: plan, job, basis, the seven objective terms, state and who declined it | `id`, the `ProposalId` |
| `reoptimization_proposal_route`, `_stop`, `_drop`, `_excluded_vehicle`, `_withdrawal`, `_late_stop`, `_vehicle_without_position`, `_driver_change`, `_changed_order`, `_goods_hand_over` | A proposal's routes, stops, drops, excluded vehicles, withdrawals, late stops, vehicles without a position, driver changes, and each change's orders and goods handed over. Value rows | A deferred unique on `(proposal_id, position)`. A stop's is also unique on `(proposal_id, route_position, stop_position)` |
| `planning_settings` | The company's morning and evening peak windows and factors, off-peak factor, buffer, default solve limit, fixed vehicle cost and departure allowance. A singleton | A constant UUID |
| `plan` | One delivery date's plan: date, status, a solving plan's basis, the current revision, when it was cancelled, its applied solve | `id`, the `PlanId` |
| `route` | A plan's route, in its order: vehicle, driver, lock, check state, withdrawal cause, confirmed return, times. A child entity | `id`, the `RouteId`, deferred uniques on `(plan_id, position)` and `(plan_id, route_index)`, and a unique on `(id, plan_id)` |
| `planned_stop` | A stop: order, attempt, times, whether it was served late. A child entity | `id`, the `StopId`, which it keeps when it moves between routes, and deferred uniques on `(route_id, position)` and `(plan_id, order_id, attempt)` |
| `plan_drop`, `plan_excluded_vehicle`, `plan_pin`, `plan_violation` | A plan's drops, excluded vehicles, pins and violations. Value rows | A deferred unique on `(plan_id, position)` |
| `plan_undo`, `plan_redo` | The undo and redo journals, oldest first. Value rows | A deferred unique on `(plan_id, position)` |
| `plan_revision` | One revision of a published plan: effective time, cause, the proposal it accepted, who made it. A record | `(plan_id, revision)` |
| `plan_matrix` | The travel matrix a plan's latest successful solve was built with: the job that built it, its locations as a `jsonb` list of `[latitude, longitude]` pairs, their SHA-256, and the seconds and metres, each deflated (BR-37, [ADR-052][ADR-052], [ADR-231][ADR-231]). An adapter table, which no aggregate maps; nothing deletes a row | `plan_id`, a foreign key to `plan` |
| `plan_revision_route`, `plan_revision_stop` | A revision's routes and, flattened into one table, their stops. Value rows | A deferred unique on `(plan_id, revision, position)`. A stop's is also unique on `(plan_id, revision, route_position, stop_position)` |

- **A job's phase.** `solve_job_phase_known` lists `QUEUED`, `BUILDING_MATRIX`, `RUNNING`,
  `SUCCEEDED` and `FAILED`. A job has `claimed_at` while it is `BUILDING_MATRIX`,
  `RUNNING` or `SUCCEEDED` (`solve_job_claimed_has_claim`) and `search_started_at` while `RUNNING` or
  `SUCCEEDED` (`solve_job_searched_has_search`), so a `FAILED` job keeps neither. It has `ended_at` when `SUCCEEDED` or `FAILED`
  (`solve_job_ended_has_end`), and a `failure_reason` when `FAILED` only
  (`solve_job_failed_has_reason`). `solve_job_basis_only_for_reoptimization`: a `basis_revision` goes
  with the `REOPTIMIZATION` lane only. A failed job's violations are present exactly for a rejection
  or an unhonoured lock, which the job's load check enforces, because a `CHECK` cannot read the job's
  row.
- **A job's seed** is 0 to 2,147,483,647, the range the optimization API takes
  (`solve_job_seed_in_range`, V17).
- **A job's objective and stats** (NFR-11, [ADR-187][ADR-187]). The seven `objective_*` columns are
  all or none (`solve_job_objective_whole`). The stats' `solver_version` and `search_time` go
  together (`solve_job_stats_whole`), and their replay count, `reached_counted` and
  `reached_count`, goes together (`solve_job_reached_whole`) and only with them
  (`solve_job_reached_only_with_stats`): a failed answer's stats have no count, since its search
  returned nothing (V18). `solve_job_reached_counted_known` lists `ITERATIONS` and `SOLUTIONS`, and
  the count and the search time are not negative; the terms may be any whole number, as a
  proposal's are. Which phase holds them is checked here and by the job's load check: only a
  succeeded daily job has an objective (`solve_job_objective_only_when_daily_succeeded`), it has
  stats (`solve_job_succeeded_daily_has_stats`) with their count, so its solution can be replayed
  (`solve_job_succeeded_daily_has_reached`, NFR-13), as does a job that refused a solution, a
  validator's rejection or an unhonoured lock (`solve_job_refused_solution_has_reached`,
  [ADR-198][ADR-198]), and no job has stats before it ends
  (`solve_job_stats_only_once_ended`); a failed job has them when the optimizer answered. So a
  re-optimization's stats need no migration.
- **One re-optimization per plan.** `solve_job_one_reoptimization_per_plan` is a partial unique
  index on `plan_id`, where the lane is `REOPTIMIZATION` and the phase is `QUEUED`, `BUILDING_MATRIX`
  or `RUNNING` (BR-38). The lane's advisory lock comes first, so the index is the backstop: the
  adapter answers its violation, by name, with `ReoptimizationAlreadyRunning`, and lets any other
  violation through. `solve_job_unfinished` serves the worker's claim, the lane's queue and the
  watchdog.
- **One daily job per plan.** `solve_job_one_daily_per_plan` is the same partial unique index for
  the `DAILY` lane. The plan's status already keeps a plan to one unfinished daily job, and the
  lane's lock orders the requests, so the adapter lets its violation through as the bug it would
  be.
- **A proposal's state.** `reoptimization_proposal_declined_by_whom` and
  `reoptimization_proposal_declined_when`: a `DECLINED` proposal has `declined_by` and
  `declined_at`, and a `READY` one has neither.
- **A drop's reason is a kind beside its fact's columns.** The same constraints stand on
  `solve_job_drop`, `reoptimization_proposal_drop` and `plan_drop`, under their own prefixes. The 11
  reasons are in the `_reason_known` constraint, and each fact is present exactly for the reasons
  that have it: a pin target and `pin_target_out` for `PIN_NOT_HONOURED` (`_pin_has_one_target`,
  `_pin_says_if_out`), four figures for `CAPACITY` (`_capacity_has_figures`), and a limit and an
  earliest time for `TIME_WINDOW`, `SHIFT` and `DEPOT_HOURS` (`_time_has_fact`).
- **Times are all or none.** A route's times are five columns (`route_plan_whole`), a stop's six
  (`planned_stop_plan_whole`), a revision stop's arrival two (`plan_revision_stop_arrival_whole`),
  and a plan's applied solve three (`plan_applied_whole`). Each is `num_nonnulls(…)` in a set of two
  values: none, or all.
- **A plan's status.** `plan_status_known` lists `DRAFT`, `SOLVING`, `READY`, `PUBLISHED`, `COMPLETED`,
  `CANCELLED` and `ABANDONED`. A `SOLVING` plan names the job it waits for, with its request time
  (`plan_solving_has_basis`). A `PUBLISHED`, `COMPLETED` or `CANCELLED` plan has a `revision`
  (`plan_published_has_revision`), and a `CANCELLED` one has `cancelled_at`
  (`plan_cancelled_has_time`).
- **One uncancelled plan per date** (BR-34). `plan_one_uncancelled_per_date` is a partial unique index
  on `delivery_date`, where `status <> 'CANCELLED'`. `PlanRepository.add` takes the date's advisory
  lock, `planning:plan-date:<date>`, then reads the date's uncancelled plan and refuses with
  `PlanAlreadyExists` if there is one. The index is the backstop for a write that skipped the lock,
  and its violation passes through as the bug it would be.
- **A stop stays on a route of its own plan** ([ADR-127][ADR-127], decision 11, says why). The
  plan's own collection creates and deletes a stop through `planned_stop.plan_id`, and its route's
  list places it through `route_id` and `position`. The composite foreign key
  `planned_stop_on_a_route_of_its_plan`, from `(route_id, plan_id)` to `route (id, plan_id)`, which
  `route_of_its_plan` makes possible, keeps the two on one plan. It is `DEFERRABLE INITIALLY
  DEFERRED`, because Hibernate may insert a stop before its new route and delete a route before the
  stops that leave with it.
- **One index, one stop, one pin.** `route_index_once`, `planned_stop_order_once` and
  `plan_pin_order_once` are deferred uniques: a plan gives each route its own index, serves an
  order and attempt once, and pins an order once. They back the load check, and are deferred
  because Hibernate rewrites those rows in place.
- **The journals.** `plan_undo` and `plan_redo` have one shape: a `kind` (`MOVED_STOP`, `TOOK_OFF`,
  `PLACED`, `PINNED`, `UNPINNED`, `LOCKED` or `UNLOCKED`) beside the columns that kind uses, and a
  `CHECK` per column group says which kinds fill it: the stop, the order and attempt, the origin
  and the destination, the locked route, the times of a taken-off stop, the reason a placed order
  was dropped for, and the pin or lock before and after.
- **Revisions are appended, never loaded.** A plan's revision is inserted as rows when the plan is
  saved, once, and is never changed or loaded with the plan
  ([ADR-059](../ADRs/ADR-059-plan-revisions-are-stored-as-rows.md)). `StoredPlanRevision` is an
  `@Immutable` entity keyed by its plan and number. `plan_revision_cause_known` lists the 7 causes,
  and `plan_revision_proposal_only_accepted` has a `proposal_id` exactly for
  `REOPTIMIZATION_ACCEPTED`. Nothing reads a revision back yet.
- **Settings.** `planning_settings_enabled_cost_has_duration`: `fixed_vehicle_cost_per_vehicle` is
  set exactly when `fixed_vehicle_cost` is `ON`. The morning and evening peaks are a start, an end
  and a factor each, beside an off-peak factor.
- **The stored matrix** ([ADR-231][ADR-231]). `JpaStoredMatrices` writes a row in one native
  upsert, which leaves a row over the same list, by its hash, as it is, and `StoredMatrix` is an
  `@Immutable` entity that reads it. The seconds and the metres are each the JDK's Deflate of
  little-endian `int32` values, row-major, with -1 for no route. `plan_matrix_hash_is_sha256` keeps
  the hash at 32 bytes, and `plan_matrix_locations_are_a_list` the locations a JSON array. The
  locations are personal data; retention is to empty them 90 days after the plan's date and keep
  the hash and the numbers ([ADR-121][ADR-121] decision 8). `plan_matrix_parts_are_not_empty` refuses
  an empty part, which no matrix has. `eraseLocationsDatedBefore`, which would do that, throws until retention is built.
- **Lookups.** `plan_by_date` and `solve_job_by_plan` serve the midnight job,
  `planned_stop_order_once`'s index, which leads with `plan_id`, the plan's load of its stops, and
  `route_not_yet_checked` the re-check job (FR-395). `V15` dropped `planned_stop_by_plan`, which
  only duplicated it.
- **Not built yet.** The watchdog, the midnight job and the re-check job, which the indexes above are
  for. `SolveJobRepository`'s two erasing methods throw `UnsupportedOperationException`
  until M13, because nothing stores a job's input yet. `listUnfinishedOn` reads a job's date through its
  plan, in the plan table, since a job keeps no date of its own.

### `reporting` (V9)

The aggregate `Baseline`, and how each plan's publication baseline was settled
([§4.7](domain_layer/domain_layer_design.md#47-reporting), [ADR-109][ADR-109]). A baseline holds no
personal data and stays as long as its plan, so nothing here is deleted.

```mermaid
erDiagram
    baseline_outcome ||--o| baseline : "settles, as computed"
    baseline ||--o{ baseline_planned_order : "plans"
    baseline ||--o{ baseline_withdrawal : "withdraws"
    baseline ||--o{ baseline_added_order : "adds"
    baseline_outcome {
        uuid plan_id PK
        text outcome
        text refusal_cause
    }
    baseline {
        uuid id PK "the plan's UUID"
        text outcome FK "always COMPUTED"
    }
```

| Table | Holds | Key |
|---|---|---|
| `baseline_outcome` | How a plan was settled, `COMPUTED` or `REFUSED`, and a refusal's cause. A record | `plan_id`, and a unique on `(plan_id, outcome)` |
| `baseline` | A plan's baseline: distance in whole metres, driver-hours in nanoseconds, cause (`PUBLISHED` or `RECOMPUTED`), time computed | `id`, the plan's UUID |
| `baseline_planned_order` | Every order of the day, with its window and whether it was `SERVED` or `DROPPED`. Value rows | A deferred unique on `(baseline_id, position)` |
| `baseline_withdrawal` | The vehicles withdrawn so far, with a cause. Value rows | A deferred unique on `(baseline_id, position)` |
| `baseline_added_order` | The orders added so far. Value rows | A deferred unique on `(baseline_id, position)` |

**A plan holds a baseline or a refusal, never both** (FR-39). Three constraints carry it:

1. `baseline_outcome.plan_id` is the primary key, so a plan has one settlement.
2. `baseline.outcome` is a column that the entity does not map. It defaults to `COMPUTED`, and
   `baseline_is_computed` forbids any other value.
3. `baseline_settles_its_plan` is a composite foreign key from `baseline (id, outcome)` to
   `baseline_outcome (plan_id, outcome)`, which `baseline_outcome_with_its_outcome` makes possible.
   A baseline can therefore refer only to an outcome row that is `COMPUTED`, so no baseline sits
   beside a refusal.

The adapter settles the plan first, with a native `INSERT … ON CONFLICT DO NOTHING` that adds no
row when the plan is settled already, and ends in `StaleVersion` when it adds none. Only then does
it store the baseline. A refusal has a cause, and only a refusal does
(`baseline_outcome_refused_has_cause`).

- **A planned order's start.** `baseline_planned_order_served_has_start`: a `SERVED` order has a
  `start_date` and a `DROPPED` one has none, and `start_date` and `start_seconds` are both null or
  both set. Its window is `timestamp(6)`, Israel local time.
- **Causes.** `baseline_withdrawal_cause_known` lists `VEHICLE_UNAVAILABLE`, `NO_DRIVER` and
  `SHIFT_RAN_OUT`, and `baseline_outcome_refusal_cause_known` lists `SOLVER_FAILED`,
  `NO_SOLUTION_WITHIN_BUDGET` and `VALIDATOR_REJECTED`.

### `events` (V13)

Spring Modulith's JDBC event publication registry ([ADR-064][ADR-064], [ADR-166][ADR-166]). Each
event a change publishes is stored here in the change's own transaction, once for every listener
bound to the commit, and stays incomplete until that listener returns. It belongs to no module, so
it has a schema of its own, which `spring.modulith.events.jdbc.schema` names.

| Table | Holds | Key |
|---|---|---|
| `event_publication` | One publication: the listener's ID, the event's type and its JSON, when it was published and completed, its state (`PUBLISHED`, `PROCESSING`, `COMPLETED`, `FAILED` or `RESUBMITTED`), its attempts, and when it was last resubmitted | An `id` Spring Modulith draws |

- **Modulith's schema, not ours.** The columns and indexes copy Modulith 2.1.3's V2 PostgreSQL
  schema, so they follow its conventions: `status` and `completion_attempts` may be null, nothing
  checks `status`'s values, and there is no `version`. Modulith's own schema initialization is off,
  so `V13` is the table's only source.
- `event_publication_event_type_ours`, the one constraint beyond Modulith's schema: `event_type`
  names one of the core's classes, since the registry deserializes a stored event into it.
- A hash index on `serialized_event` serves completing a publication by its event, and one on
  `completion_date` the purge.
- `app` may read, insert, update and delete it (`V13`): the registry writes each state change, and
  the kernel's `EventPublicationRetries` deletes the completed publications older than 7 days. It
  resubmits each failed one every minute, at most 5 times; at startup Modulith delivers every
  incomplete one again but one left mid-resubmission.
- Every event the core publishes today is a `DomainEvent`, whose fields `DomainShapeRules` holds to
  IDs, kernel values that aren't personal, enums, instants and numbers ([ADR-064][ADR-064]), so the
  table holds no personal data.

## Where the stored state is tested

Each module has integration tests against the PostgreSQL container, in its `adapter/out/persistence`
folder under `src/test/java/com/dispatchflow/`. Where a root has a stored state to check, they save
a valid aggregate, damage one stored value with SQL, and load it again. They expect
`StoredStateInvalid` or, where a `CHECK` already forbids the value, that the database refuses the
write ([ADR-127][ADR-127], decision 1). The adapters run as `app`, so passing proves its grants;
the damage runs as `dispatchflow_owner`, so a refusal comes from the schema, except a damage the
load shares a transaction with, which runs as `app` ([ADR-145][ADR-145], decision 8).
`DatabaseRolesIT` tests the roles themselves.

| Module | Integration tests |
|---|---|
| `access` | `UserAccountPersistenceIT`, `SessionPersistenceIT`, `CompanyProfilePersistenceIT` |
| `audit` | `AuditRecordsPersistenceIT`, `AuditTrailGuaranteesIT` (the append-only trail and its purge) |
| `fleet` | `DriverPersistenceIT`, `FleetRegisterPersistenceIT`, `DayRosterPersistenceIT` |
| `liveops` | `DeliveryPersistenceIT`, `RouteRunPersistenceIT`, `AlertPersistenceIT`, `PositionLogPersistenceIT` |
| `messaging` | `StopMessagesPersistenceIT`, `RatingRequestPersistenceIT`, `MessagingSettingsPersistenceIT`, `ReplyLogPersistenceIT`, `OptOutListPersistenceIT` |
| `orders` | `CustomerPersistenceIT`, `OrderPersistenceIT`, `ImportBatchPersistenceIT`, `GeocodeCachePersistenceIT` and `GeocodeRequestsPersistenceIT` (in `geocoding/`) |
| `planning` | `SolveJobPersistenceIT`, `ProposalPersistenceIT`, `PlanningSettingsPersistenceIT`, `PlanPersistenceIT` (in `plan/`), `StoredMatricesPersistenceIT` (in `matrix/`) |
| `reporting` | `BaselinePersistenceIT` |
| `shared` (the kernel's adapter) | `VersionedSaveIT` (the save helper, the kernel's values and instantiators), `ListPositionsIT` (every list table refuses a negative position, [ADR-128][ADR-128], decision 4) |
| `events` | `EventPublicationRegistryIT` (a publication commits and rolls back with a JPA change, the table comes from `V13` and matches Modulith's bundled schema, and an event type outside the core is refused), `EventPublicationRetriesIT` (the kernel job's resubmissions, their limit, a full batch of capped publications starving none, and the purge, in `shared/adapter/in/schedule`) |

The test helpers they share are in [code-structure.md](code-structure.md#srcbackendcore).

[ADR-041]: ../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-052]: ../ADRs/ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md
[ADR-057]: ../ADRs/ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md
[ADR-061]: ../ADRs/ADR-061-capacity-is-weight-and-volume.md
[ADR-064]: ../ADRs/ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-075]: ../ADRs/ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md
[ADR-088]: ../ADRs/ADR-088-israel-local-time-for-every-date-and-schedule.md
[ADR-107]: ../ADRs/ADR-107-live-operations-alerts-once-per-key-corrects-a-put-back-by-event-and-treats-a-reschedule-as-a-cancellation.md
[ADR-108]: ../ADRs/ADR-108-messaging-appends-opt-ins-holds-its-fixed-wording-and-cuts-comments-to-500-characters.md
[ADR-109]: ../ADRs/ADR-109-reporting-computes-exact-on-time-shares-from-current-facts-and-keeps-no-personal-data.md
[ADR-110]: ../ADRs/ADR-110-audit-records-hold-only-ids-codes-enums-numbers-and-instants-record-refusals-and-are-kept-a-year.md
[ADR-121]: ../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-125]: ../ADRs/ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-126]: ../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ../ADRs/ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-128]: ../ADRs/ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md
[ADR-145]: ../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[ADR-146]: ../ADRs/ADR-146-the-jar-takes-only-options-but-for-its-command-and-the-roles-guards-cover-every-object-and-log.md
[ADR-149]: ../ADRs/ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md
[ADR-162]: ../ADRs/ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
[ADR-166]: ../ADRs/ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md
[ADR-172]: ../ADRs/ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md
[ADR-178]: ../ADRs/ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md
[ADR-179]: ../ADRs/ADR-179-a-read-only-transaction-may-ask-for-repeatable-read-where-its-reads-must-agree.md
[ADR-180]: ../ADRs/ADR-180-a-test-holds-each-enum-check-to-its-enum-and-the-shared-lists-stay-copies.md
[ADR-181]: ../ADRs/ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[ADR-183]: ../ADRs/ADR-183-the-audit-of-adr-180-to-182-tightens-the-hooks-the-title-check-the-secret-scan-and-the-schema-tests.md
[ADR-187]: ../ADRs/ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
[ADR-190]: ../ADRs/ADR-190-the-migration-creates-the-one-company-profile-and-company-not-set-up-is-dropped.md
[ADR-192]: ../ADRs/ADR-192-the-customer-search-scans-the-table-and-pg-trgm-is-not-adopted.md
[ADR-198]: ../ADRs/ADR-198-the-core-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-and-a-failed-search-keeps-its-stats-without-a-replay-count.md
[ADR-204]: ../ADRs/ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md
[ADR-220]: ../ADRs/ADR-220-a-roster-changes-audit-record-names-the-roster.md
[ADR-228]: ../ADRs/ADR-228-an-unreadable-import-row-keeps-its-cells-text-to-show-and-for-nothing-else.md
[ADR-231]: ../ADRs/ADR-231-a-plans-matrix-is-deflated-and-found-by-a-sha-256-of-its-locations.md
