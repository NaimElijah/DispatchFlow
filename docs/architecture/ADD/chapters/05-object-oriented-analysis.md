# 5. Object-Oriented Analysis

## 5.1 Class diagrams

The domain model is built from *aggregates*. An aggregate is a small cluster of objects that changes and is
saved as one unit. Its main object, the *aggregate root*, is the only way in. Figures 5.1 and 5.2 show the two
central modules with their main members only. An underlined method is static, `+` marks a public member, `-`
a private one and `~` one that only its package sees. Figure 5.3 adds two classes that Section 5.2 describes. Diagrams of the other modules are in the repository's
`docs/architecture/domain_layer/domain_layer_visual_guide.md`.

<!-- figure height=105 -->
```mermaid
classDiagram
  direction LR
  class Plan {
    <<aggregate root>>
    -DeliveryDate date
    -StatusKind status
    +open()$ Plan
    +requestSolve() SolveJob
    +applySolveResult()
    +publish()
    +cancel()
  }
  class Route {
    -RouteIndex index
    -VehicleId vehicle
    -AccountId driver
    -RouteLock lock
    ~isWithdrawn() boolean
  }
  class PlannedStop {
    -OrderId order
    -Attempt attempt
    -LateOutcome late
  }
  class DroppedOrder {
    <<value>>
    OrderId order
    DropReason reason
  }
  class SolveJob {
    <<aggregate root>>
    -Lane lane
    -SolveLimit limit
    -Seed seed
    +phase() Phase
    +claim(now)
    +startSearch(now)
    +succeed()
    +fail()
    +expireIfOverdue(now)
  }
  class ReoptimizationProposal {
    <<aggregate root>>
    -ProposalBasis basis
    -ObjectiveTerms objective
    +decline(by, now)
  }
  class PlanRevision {
    <<value>>
    RevisionNo number
    Instant effectiveAt
    RevisionCause cause
  }
  Plan "1" *-- "0..30" Route
  Route "1" *-- "0..*" PlannedStop
  Plan "1" *-- "0..*" DroppedOrder
  Plan "1" *-- "0..1" PlanRevision : pending
  SolveJob "0..*" --> "1" Plan
  ReoptimizationProposal "0..*" --> "1" Plan
  ReoptimizationProposal "0..1" --> "1" SolveJob
```
*Figure 5.1: The main classes of the Planning module.*

Aggregates point to each other by ID, not by object reference. A *lane* is a queue of its own, one for daily solves and
one for re-optimizations. A *withdrawn* route is one taken off the road mid-day, kept for the stops it already made. Solving is `Built in the Alpha`. Publishing,
cancelling and proposals are written, not connected yet.

<!-- side by side -->

<!-- figure height=88 -->
```mermaid
classDiagram
  direction LR
  class Customer {
    <<aggregate root>>
    -ContactName name
    -PhoneNumber phone
    -Address address
    -DailyWindow defaultWindow
    +register()$ Customer
    +changeAddress()
    +recordGeocode()
    +placeLocation()
    +retire()
  }
  class Location {
    <<one of>>
    Missing
    Geocoded
    HandPlaced
  }
  class Order {
    <<aggregate root>>
    -DeliveryDate date
    -TimeWindow window
    -Weight weight
    -Volume volume
    -Attempt attempt
    +place()$ Order
    +change()
    +reschedule()
    +cancel()
    +putBack()
  }
  class ImportBatch {
    <<aggregate root>>
    -FileHash hash
    -Instant previewedAt
    +preview()$ ImportBatch
    +confirm() ImportResult
    +discard(now)
    +expire(now)
  }
  class DateCapacity {
    <<value>>
    LIMIT = 200
    +readUnderLock()$ DateCapacity
  }
  class ImportResult {
    <<value>>
    customers
    orders
    rejected
  }
  Customer "1" *-- "1" Location
  Order "0..*" --> "1" Customer : CustomerId
  Order ..> DateCapacity : place() checks
  ImportBatch ..> ImportResult : confirm() returns
```
*Figure 5.2: The main classes of the Customers & Orders module.*

<!-- figure height=56 -->
```mermaid
classDiagram
  direction LR
  class Delivery {
    <<aggregate root>>
    -OrderId order
    -Attempt attempt
    +recordArrival()
    +recordOrHoldDelivered() ReportAnswer
    +recordOrHoldFailed() ReportAnswer
    +confirmHeldReport() ReportAnswer
    +correct()
  }
  class OutcomeRecord {
    <<value>>
  }
  class HeldReport {
    <<value>>
  }
  class Problem {
    <<Python, frozen>>
    orders, vehicles, drivers
    durations, distances
    +validate(solution) ValidationReport
    +cost(solution, timings) Cost
    +explain_drop(order, solution) DropReason
  }
  class TravelTimeModel {
    <<value>>
  }
  Delivery "1" *-- "0..*" OutcomeRecord
  Delivery "1" *-- "0..*" HeldReport
  Problem "1" *-- "1" TravelTimeModel
```
*Figure 5.3: `Delivery` in the Live Operations module, written, not connected yet, and `Problem` in the optimizer, `Built in the Alpha`.*

<!-- end -->

Registering, locating, placing and importing are `Built in the Alpha`. Changing or retiring a customer, and
changing, cancelling, moving or putting back an order, are written, not connected yet.

Table 5.1 shows the design patterns we use. A *port* is an interface that the core owns, and an *adapter* is
the class that connects it to something outside.

**Table 5.1.** Design patterns, where each one is and what it solves.

| Pattern | Where | Problem it solves | Label |
|---|---|---|---|
| Aggregate | `Plan` with `Route` and `PlannedStop` | Rules across routes and stops can't be bypassed | `Built in the Alpha` |
| Repository | `PlanRepository`, `JpaPlanRepository` | The domain loads and saves without SQL | `Built in the Alpha` |
| Ports and adapters | `RouteOptimizer`, `OptimizerRouteOptimizer`; `TravelTimes`, `OsrmTravelTimes` | An outside service can change or be faked in a test | `Built in the Alpha` |
| Factory method | `Plan.open`, `Order.place`, `ProblemFactory.daily` | No object is created in an illegal state | `Built in the Alpha` |
| Strategy | The `Solver` protocol and `SolverRegistry` | Another solver fits without changing the caller; only OR-Tools exists | `Built in the Alpha` |
| Domain event | `SolveSucceeded` | The job does not call the plan directly | `Built in the Alpha` |
| Optimistic lock | The version in `AggregateRoot`; `StaleVersion.requireCurrent` | Two writers can't silently overwrite each other (BR-76) | `Built in the Alpha` |

## 5.2 Class description

An *invariant* is a rule that always holds for an object. A *pre-condition* must hold before a method runs,
and a *post-condition* holds after it. Each refusal below is a named error. The domain classes read no clock:
the caller passes the date and time in, so a test can choose them. Table 5.2 lists the main methods of the seven classes below.

**`Order`: goods for one customer on one date.** Invariants: its time window lies on its date; an
anonymized order, one whose personal data is erased, keeps none of it. Hint: the use case reads
`DateCapacity` under a lock on the date, so two orders can't both take the 200th place.

**`Customer`: a delivery address and its contact.** Invariants: it has a name, phone and address until it is anonymized,
and nothing personal after; a location placed by hand carries no address flag. Hint: a lookup's answer is ignored if the
address changed meanwhile.

**`ImportBatch`: one uploaded orders file.** Invariants: only a preview keeps its rows, and only a confirmed import keeps
rejected ones; it is confirmed within its hour. Hint: confirming checks every row again, since the date may have filled.

**`Plan`: the routes and drops of one date.** Invariants: each order is served or dropped at most once
(BR-07); a vehicle and a driver drive at most one route (BR-39). Hint: a command checks its rules before it
changes a field, and checks the invariants again at the end.

**`SolveJob`: one queued or running solve.** Invariants: only a succeeded daily job holds a result; its
times are in order. Hint: if the server's clock steps back, the job keeps its latest time.

**`Delivery`: the facts about one stop.** Invariants: a correction never comes first; no report stays held
beside an outcome; a driver's *delivered* has its proof (FR-367). Hint: the first outcome wins, and the
version decides a race between two writers.

**`Problem`: everything one solve needs, in the optimizer.** Invariants: its two travel matrices, times and distances, are square, have the same missing roads and hold 0 from a place to
itself; each order has a drop cost; each shift lies
inside the date. Hint: it is frozen and copies its arrays read-only, so a solver can't change the question.

**Table 5.2.** The main methods.

| Method | Pre-condition and error | Post-condition | Label |
|---|---|---|---|
| `Order.place` | Date not past (`DateInPast`); under 200 orders that day (`DateFull`); reference unused (`DuplicateOrderReference`) | An active order, first attempt | `Built in the Alpha` |
| `Order.cancel` | No arrival or outcome (`StopAlreadyHasFact`); not cancelled (`OrderAlreadyCancelled`) | Cancelled; raises `OrderCancelled` | `Designed, not built yet` |
| `Customer.placeLocation` | Active (`CustomerRetired`); point in the service area (`OutsideServiceArea`) | Placed by hand; no flags left | `Built in the Alpha` |
| `ImportBatch.confirm` | Previewed, within its hour (`ImportExpired`); a valid row left (`NothingToImport`) | Its valid rows are orders; its rejected rows are kept | `Built in the Alpha` |
| `Plan.open` | Date not past (`DateInPast`); no plan for it (`PlanAlreadyExists`) | A draft plan | `Built in the Alpha` |
| `Plan.requestSolve` | Date not past (`DateInPast`); draft or ready (`PlanNotDraftOrReady`); queue not full (`SolveQueueFull`) | Plan *solving*; a queued job returned | `Built in the Alpha` |
| `Plan.applySolveResult` | The job the plan waits for, else nothing happens | Plan *ready* with the job's routes and drops | `Built in the Alpha` |
| `Plan.publish` | Ready (`PlanNotReady`); checks pass (`PublishingRefused`) | Revision 1; raises `PlanPublished` | `Designed, not built yet` |
| `SolveJob.claim` | Queued (`JobNotQueued`) | Building the matrix | `Built in the Alpha` |
| `SolveJob.succeed` | Running (`JobNotRunning`); no order twice (`OrderAlreadyInPlan`) | Succeeded; raises `SolveSucceeded` | `Built in the Alpha` |
| `SolveJob.fail` | Not ended (`JobAlreadyEnded`) | Failed; raises `SolveFailed` | `Built in the Alpha` |
| `Delivery.recordOrHoldDelivered` | Proof present (`ProofRequired`); no outcome yet (`OutcomeAlreadyRecorded`) | Outcome recorded, or held if late | `Designed, not built yet` |
| `Delivery.correct` | An outcome exists (`NoOutcomeToCorrect`); it changes (`CorrectionChangesNothing`) | New outcome; the original is kept | `Designed, not built yet` |
| `Problem.validate` | Solution indices inside the problem (`InvalidSolutionError`) | Every violation, not only the first | `Built in the Alpha` |
| `Problem.explain_drop` | The order is not served (`ValueError`) | The reason it was dropped | `Built in the Alpha` |

`Delivery` and the other rows marked `Designed, not built yet` are written, not connected yet.

Two invariants, a pre-condition and a post-condition in OCL, UML's Object Constraint Language:

```text
context Order
  inv WindowOnItsDate: self.window.date = self.date

context Plan
  inv OneRouteEach:
    let active = self.routes->reject(r | r.isWithdrawn()) in
    active->isUnique(r | r.vehicle) and active->isUnique(r | r.driver)

context SolveJob::claim(now : Instant)
  pre:  self.phase.oclIsKindOf(Queued)
  post: self.phase.oclIsKindOf(BuildingMatrix)
```

## 5.3 Packages

The core is one program split into eight *modules*, each a Java package: `access`, `audit`, `fleet`,
`orders`, `planning`, `liveops`, `messaging` and `reporting`. A small `shared` package holds types they all
use, and `web` holds the common handling of requests.

[Figure 5.4: The modules and what each depends on](../../domain_layer/domain_layer_design.md)
<!-- figure source="docs/architecture/domain_layer/domain_layer_design.md" heading="2.1 Module graph" nth=1 height=80 direction=LR -->

In Figure 5.4 an arrow means "depends on", and a dashed one means "implements a port of". The words in brackets come
from our domain design: *(core)* marks the parts that set the product apart, here Planning and the optimizer, and
*(generic)* what any system needs. Every module also writes to Audit; those arrows are left out. Some arrows belong to
code that is written, not connected yet.

Each module has up to four layers: `domain`, `events`, `application` (use cases and ports) and `adapter` (web,
database, jobs and outside services). Dependencies point inward, from `adapter` to `application` to `domain`. We allow one exception: the domain classes
carry the annotations that map them to tables, which saves a second set of classes. They call no database code.
No two modules depend on each other in a cycle, and a module may use only another's published interfaces and
events. The optimizer has `domain`, `application` and `adapters` packages with the same rule. The web app has
`routes`, one folder per feature under `features`, and shared `components` and `lib`; no feature imports
another. `Built in the Alpha`

Tools fail the build when a rule is broken: the module checker Spring Modulith (`ModularityTest`) and the
architecture test library ArchUnit (`ApplicationTest`, `DomainPurityTest`) for the core, import-linter for
the optimizer, and ESLint for the web app.

## 5.4 Unit testing

Each class is tested through its public methods, around its invariants and at the edges of its limits. A test
name reads *given, when, then*. Table 5.3 gives examples.

**Table 5.3.** One boundary test or two for the classes of section 5.2. `Built in the Alpha`

| Test class | Property | Boundary tested |
|---|---|---|
| `OrderTest` | A date holds at most 200 orders | The 200th is placed; the 201st gets `DateFull` |
| `PlanSolvingTest` | A plan takes only the result it waits for | Another job's result changes nothing |
| `CustomerTest` | A location far from any road is flagged | At exactly 300 metres it isn't flagged |
| `ImportBatchTest` | A preview can be confirmed for one hour | Just under an hour it is; at one hour, `ImportExpired` |
| `SolveJobTest` | An overdue job expires only after its deadline | At the deadline nothing changes; after it, it fails |
| `DeliveryRefusalsTest` | A delivery needs proof; the first outcome wins | No proof; a failure after a delivery |
| `test_problem.py` | A contradictory problem is never built | One wrong part is refused |
| `test_violation_catalogue.py` | A limit has a tolerance of one millionth | Within it, accepted; past it, the rule is named |
