# 3. Data Model

## 3.1 Description of Data Objects

Table 3.1 lists the main data objects. Each maps directly to a database entity: the table in the
last column holds one row for each object.

**Table 3.1.** The main data objects. `Built in the Alpha`

| Object | What it is | Main attributes | Database entity |
|---|---|---|---|
| Customer | A delivery address and its contact | Name, phone, address, note, location (degrees), default time window and service time (seconds), state | `orders.customer` |
| Order | Goods for a customer on one date | Delivery date, time window, weight (kg), volume (litres), service time (seconds), priority (1 to 5), reference, state | `orders.customer_order` |
| Import batch | One uploaded order file | File hash, encoding, preview time, state, rows or rejected rows | `orders.import_batch` |
| Depot | Where vehicles start or end | Name, location, opening hours | `fleet.depot` |
| Vehicle | A delivery vehicle | Name, plate, capacity (kg and litres), start and end depot | `fleet.vehicle` |
| Driver | A person who drives routes | Name, phone, default shift and vehicle, status | `fleet.driver` |
| Day roster | Who works on one date | Date; each driver's shift and vehicle. Marking someone unavailable is written, not connected yet | `fleet.day_roster` |
| Plan | The routes intended for one date | Delivery date, status, revision number, dropped orders with reasons | `planning.plan` |
| Route | One vehicle's and driver's work | Route index (1 to 30, its label and colour), vehicle, driver, departure and return time | `planning.route` |
| Stop | An order's place on a route | Order, attempt, arrival, start and departure time, distance (metres) | `planning.planned_stop` |
| Solve job | One request to the optimizer | Plan, solver, time limit (seconds), seed, phase, result and its cost | `planning.solve_job` |

Planned times are seconds from local midnight of the delivery date. An *order status* such as
*delivered* is not stored: the design derives it from the order, the plan and the delivery.

**Delivery** `Designed, not built yet` is what happened at one stop: the arrival and the outcome,
delivered with a proof or failed with a reason. It maps to `liveops.delivery`. Its class and tables
are written, not connected yet. So are changing or cancelling an order, and retiring a vehicle or a driver. Of a plan's statuses, the system reaches only *draft*, *solving* and
*ready*.

## 3.2 Data Objects Relationships

Figure 3.1 groups the objects by *aggregate*. An aggregate is a set of objects that is loaded and
saved as one unit, through one root object, so that the root can check its rules over all of them.
For example, a `Plan` is saved with its routes and stops.

The multiplicities come from the code and the database:

- A date has at most one plan that is not cancelled (`BR-34`).
- A stop serves exactly one order. A plan holds at most one stop for each *attempt*, which is one
  try at delivering the order.
- A plan has at most 15 working routes, one for each vehicle, but its route numbers go to 30: a route taken off mid-day
  keeps its number beside the vehicle's new one. The depots and vehicles are saved together, as the `FleetRegister`.
- A route always has one vehicle and one driver. The daily solve sends only vehicles that have an
  available driver on the date's roster, so a vehicle without a driver gets no route.
- An import also creates the new customers its rows need. The database does not record which batch
  created an order.

A solid arrow is a reference by ID: the object holds the other's identifier, not the object. So
saving an order cannot change its customer by accident. Many such references also cross modules: a
route in Planning names a vehicle and a driver in Fleet.

<!-- figure height=98 -->
```mermaid
classDiagram
    direction TB
    class ImportBatch {
        encoding, state
    }
    class Customer {
        address, location
    }
    class Order {
        date, window
        weight, volume
    }
    class Plan {
        date, status
    }
    class SolveJob {
        lane, phase
    }
    class Route {
        <<in Plan>>
        index, times
    }
    class PlannedStop {
        <<in Plan>>
        arrival, departure
    }
    class DayRoster {
        date
    }
    class RosterEntry {
        <<in DayRoster>>
        shift, availability
    }
    class Driver {
        default shift
    }
    class Vehicle {
        <<in FleetRegister>>
        plate, capacity
    }
    class Depot {
        <<in FleetRegister>>
        location, hours
    }
    class Delivery {
        <<not built yet>>
        arrival, outcomes
    }
    ImportBatch ..> Order : creates
    Customer "1" <-- "0..*" Order
    Plan "1" *-- "0..30" Route
    Plan "1" <-- "0..*" SolveJob
    Route "1" *-- "0..*" PlannedStop
    Order "1" <-- "0..*" PlannedStop
    DayRoster "1" *-- "0..*" RosterEntry
    Route "0..*" --> "1" Vehicle
    Route "0..*" --> "1" Driver
    RosterEntry "0..*" --> "1" Driver
    RosterEntry "0..*" --> "0..1" Vehicle
    Vehicle "0..*" --> "1..2" Depot
    PlannedStop "1" <-- "0..1" Delivery
```
*Figure 3.1: The main data objects. A diamond marks a part saved with its aggregate, a solid arrow a reference by ID, and the dashed arrow what an import creates. `Built in the Alpha`, except the box marked "not built yet".*

## 3.3 Databases

The system uses one PostgreSQL database. Each of the eight modules has its own *schema*, a named
group of tables, and a ninth, `events`, holds the stored events. The migrations create 78 tables:
`access` 7, `audit` 2, `fleet` 8, `liveops` 7, `messaging` 8, `orders` 9, `planning` 31,
`reporting` 5 and `events` 1. Some of them, such as those of `liveops` and `messaging`, are written, not connected yet.

### Main tables

Table 3.2 shows the main tables. Columns ending in `id`, and those that name another row, are
`uuid`. Each aggregate root's table also has `version bigint`. In the modules' tables, a `CHECK`
constraint limits every status column, stored as `text`, to its known values.

**Table 3.2.** The main tables. `Built in the Alpha`

| Table and key | Main columns | Most important constraint |
|---|---|---|
| `orders.customer`, `id` | `name`, `phone`, `address` (`text`); `location_latitude`, `location_longitude` (`double precision`) | Coordinates exist exactly when the location is not `MISSING` |
| `orders.customer_order`, `id` | `customer`; `date` (`date`); `starts_at`, `ends_at` (`timestamp`); `weight_kg`, `volume_l` (`numeric`) | A reference is unique among a date's uncancelled orders |
| `fleet.vehicle`, `id` | `name`, `plate` (`text`); `weight_kg`, `volume_l` (`numeric`); `start_depot`, `end_depot` | Unique names and plates are checked in code; the register's version stops two people adding one at once |
| `fleet.driver`, `id` (the account's) | `status`, `name`, `phone` (`text`); `default_shift_starts_at` (`time`); `default_vehicle` | An anonymized driver has no name or phone |
| `fleet.roster_entry`, no primary key | `day_roster_id` (foreign key); `driver`; `vehicle`; `starts_at`, `ends_at` (`time`) | One entry per driver in a roster |
| `planning.plan`, `id` | `delivery_date` (`date`); `status` (`text`); `revision` (`integer`) | One uncancelled plan per date (a partial unique index) |
| `planning.route`, `id` | `plan_id` (foreign key); `route_index` (`integer`); `vehicle_id`, `driver_id` | A route index is unique in its plan |
| `planning.planned_stop`, `id` | `plan_id`, `route_id`, `order_id`; `position` (`integer`); `arrival_seconds` (`bigint`) | The route belongs to the same plan |
| `planning.solve_job`, `id` | `plan_id`; `phase` (`text`); `seed` (`bigint`); `requested_at` (`timestamptz`) | One unfinished daily job per plan |

### Entity-relation diagram

The full diagram of `planning` is too wide for a page. Figure 3.2 shows the main tables of
`orders`, `fleet` and `planning`. The repository's `docs/architecture/data-model.md` holds the full
diagram of every schema.

<!-- figure height=107 -->
```mermaid
erDiagram
    customer ||..o{ customer_order : places
    day_roster ||--o{ roster_entry : lists
    plan ||--o{ route : has
    plan ||..o{ solve_job : "solved by"
    route ||--o{ planned_stop : serves
    plan ||--o{ planned_stop : owns
    customer_order ||..o{ planned_stop : "served at"
    roster_entry }o..|| driver : names
    roster_entry }o..o| vehicle : assigns
    route }o..|| driver : "driven by"
    route }o..|| vehicle : uses
    vehicle }o..|{ depot : "starts, ends"
    customer {
        uuid id PK
        text normalized_address
    }
    customer_order {
        uuid id PK
        uuid customer
        date date
    }
    day_roster {
        uuid id PK
        date date UK
    }
    roster_entry {
        uuid day_roster_id FK
        uuid driver
        uuid vehicle
    }
    plan {
        uuid id PK
        date delivery_date
        text status
    }
    route {
        uuid id PK
        uuid plan_id FK
        uuid vehicle_id
        uuid driver_id
    }
    planned_stop {
        uuid id PK
        uuid plan_id FK
        uuid route_id FK
        uuid order_id
    }
    solve_job {
        uuid id PK
        uuid plan_id
        text phase
    }
    driver {
        uuid id PK
    }
    vehicle {
        uuid id PK
        uuid start_depot
        uuid end_depot
    }
    depot {
        uuid id PK
    }
```
*Figure 3.2: Main tables of `orders`, `fleet` and `planning`. A solid line is a foreign key; a dashed line is an ID that the database does not check. `Built in the Alpha`*

### Main transactions

A transaction is a set of writes that succeeds or fails as a whole. A command changes **one
existing aggregate**. It may also create new aggregates of its own module and write technical
records: the audit record, queued work and stored events. A change to a second existing aggregate
follows later, through an *event*, a note that something happened. Calls to the optimizer happen
before the transaction, so it never waits on the network.

In Table 3.3, "audit" means the audit record and the list of objects it names.

**Table 3.3.** The main transactions. `Built in the Alpha`

| Transaction | What it writes | What protects it |
|---|---|---|
| Register a customer | Inserts `customer`, `geocode_request` (queues the address lookup), audit | Nothing can clash with a new row |
| Confirm an import | Updates `import_batch`; deletes `import_row`; inserts rejected rows, customers, flags, address lookups, orders, audit | A lock for confirmations and one for each date; the batch's version |
| Place an order | Inserts `customer_order` and audit | A lock on the date, held until the end, so that two orders can't both be its 200th |
| Request a solve | Updates `plan` to *solving*; inserts `solve_job`, audit | A lock on the job queue; the plan's version |
| End a successful solve job | Updates `solve_job`; inserts its result rows, audit, a stored event; stores the travel times | The job's version |
| Apply the result | Updates `plan`; inserts, updates or deletes `route`, `planned_stop`, drops and excluded vehicles; inserts audit | The plan still waits for this job; its version |
| Change a driver's shift | Inserts or updates `day_roster` and `roster_entry`; inserts audit | The roster's version; one roster per date |
| Place a customer's location | Updates `customer`; deletes its address flags; inserts audit | The customer's version |

**Publish a plan** `Designed, not built yet`. The publishing method is in the code, and its use
case is only declared. It updates `plan` to *published*, revision 1, updates routes and stops with
re-checked times, deletes the edit history, and inserts the revision into `plan_revision` and its
two child tables.

**Two people changing the same thing** `Built in the Alpha`. We use *optimistic locking*: nobody
locks a record while editing it. Every save raises the root's `version` by one. A screen sends back
the version it read, and if the record changed since, the server refuses with `STALE_VERSION`
(`BR-76`). Rules over many rows, such as the 200-order limit of a date, use a named database lock
that is released when the transaction ends. Unique indexes are the last line of defence.

The *isolation level* sets what a transaction sees of other writes. The default is
`READ COMMITTED`: each statement sees what was committed before it
began, so a read made after waiting for a lock is up to date. Screen reads, and the read that
builds the request to the optimizer, use `REPEATABLE READ`, so that every query in the transaction sees the same data.

### Design choices `Built in the Alpha`

- **One schema per module, and no foreign key across schemas.** Modules stay separable. The cost is
  that the database cannot reject an ID that points to nothing.
- **The application owns no table.** It connects as the role `app`, with only the rights it needs:
  on the audit tables it can insert and read, not change or delete.
- **Flyway.** Numbered SQL files (`V1` to `V24`) create the schema. At startup the server checks
  that its classes match the tables, and never changes them.
