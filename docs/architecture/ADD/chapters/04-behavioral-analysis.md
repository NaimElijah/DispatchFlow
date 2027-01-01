# 4. Behavioral Analysis

## 4.1 Sequence diagrams

Figures 4.1 to 4.5 show five use cases. The first four show DispatchFlow as one participant, and the text under each
names the classes and methods that carry it. The last, UC-06, shows the classes themselves. A *controller* receives an HTTP request. A *use case* here is a
class that runs one command. A *port* is an interface the core owns for something outside it.

The other nine use cases have a sequence diagram each in the repository's `docs/requirements/use-cases.md`, left out
to keep within 30 pages. Table 4.1 names the classes that carry them.

**Table 4.1.** The classes behind the other nine use cases.

| Use case | Main classes | Label |
|---|---|---|
| UC-01 Set up | `CreateFirstAdmin`, `ChangeCompanyProfile`, `UserAccount`, `CompanyProfile` | `Designed, not built yet` |
| UC-02 Give access | `OpenAccount`, `SignIn`, `UserAccount`, `Session` | `Designed, not built yet` |
| UC-03 Set up the fleet | `AddDepot`, `AddVehicle`, `RegisterDriver`, `ChangeShift`, `FleetRegister`, `DayRoster` | `Built in the Alpha` |
| UC-07 Publish | `PublishPlan`, `CancelPlan`, `Plan.publish`, `Plan.cancel`, `PlanRevision` | `Designed, not built yet` |
| UC-09 Watch the day | `LiveQueries`, `AlertQueries`, `ArrivalProjection`, `Alert` | `Designed, not built yet` |
| UC-11 Change a route | `HandOverRoute`, `Plan.handOver`, `CancelOrder`, `Plan.removeStopOf` | `Designed, not built yet` |
| UC-12 Review the day | `SummaryQueries`, `ComputeBaseline`, `Baseline`, `Delivery.correct` | `Designed, not built yet` |
| UC-13 Compare solvers | The `Solver` protocol, `Problem.validate`, `Problem.cost`, the research harness | `Designed, not built yet` |
| UC-14 Tell the recipient | `MessageRouteStarted`, `SendDueMessages`, `ReceiveReply`, `RatingRequest` | `Designed, not built yet` |

[Figure 4.1: Keeping customers current, UC-04](../../../requirements/use-cases.md)
<!-- figure source="docs/requirements/use-cases.md" heading="UC-04: Keep customers current" nth=1 height=97 -->

`CustomerController` calls `RegisterCustomer`, which calls `Customer.register` and queues an address lookup.
The job `GeocodeCustomers` asks the `Geocoder` port and `Customer.recordGeocode` keeps the answer; a fix goes
through `PlaceCustomerLocation` to `Customer.placeLocation`. `Built in the Alpha`

[Figure 4.2: Loading the day's orders, UC-05](../../../requirements/use-cases.md)
<!-- figure source="docs/requirements/use-cases.md" heading="UC-05: Load the day's orders" nth=1 height=96 -->

`OrderImportController` calls `PreviewOrderImport` (`ImportBatch.preview`), then `ConfirmOrderImport`
(`ImportBatch.confirm`) or `DiscardOrderImport` (`ImportBatch.discard`); a typed order goes through
`PlaceOrder` to `Order.place`. `Built in the Alpha` for CSV files and typed orders, without the template
download, Excel files or copying an earlier date.

[Figure 4.3: Recovering from a disruption, UC-10](../../../requirements/use-cases.md)
<!-- figure source="docs/requirements/use-cases.md" heading="UC-10: Recover from a disruption" nth=1 height=122 -->

`RequestReoptimization` will queue a job of its own kind, whose result becomes a `ReoptimizationProposal`, and
`AcceptProposal` will call `Plan.accept`. The domain classes are written, not connected yet. `Designed, not built yet`

[Figure 4.4: Driving the route, UC-08](../../../requirements/use-cases.md)
<!-- figure source="docs/requirements/use-cases.md" heading="UC-08: Drive the route" nth=1 height=172 -->

`StartRoute` will call `RouteRun.start`, `ReportStop` will call `Delivery.recordArrival`, `recordOrHoldDelivered` or `recordOrHoldFailed`, and
`FinishRoute` will call `RouteRun.finish`. These methods are written, not connected yet, and the phone
app shows only a heading. `Designed, not built yet`

**UC-06, planning the day,** is the heart of the Alpha. Figure 4.5 shows it class by class. `OpenPlan` first calls
`Plan.open`. The controller then answers *Plan routes* with `202 Accepted` at once, and a background worker does the
slow part. `SolveRequestAssembler`, which the worker calls, asks OSRM for travel times unless the plan's stored
table of times still fits. `Built in the Alpha`, without the pre-flight check and editing by hand:
`Plan.moveStop`, `takeOffRoute` and `placeDropped` are written, not connected yet.

<!-- figure height=138 -->
```mermaid
%%{init: {"sequence": {"mirrorActors": false, "actorMargin": 10, "width": 105, "messageMargin": 26}}}%%
sequenceDiagram
    participant W as Web app
    participant C as Planning<br/>controllers
    participant R as RequestSolve
    participant DB as PostgreSQL
    participant J as RunSolveJob<br/>(worker)
    participant T as OsrmTravel<br/>Times
    participant O as Optimizer<br/>RouteOptimizer
    participant A as ApplySolve<br/>Result
    W->>C: Plan routes
    C->>R: request()
    R->>DB: Plan.requestSolve()
    Note over R,DB: plan solving, job queued
    C-->>W: 202 and job ID
    J->>DB: SolveJob.claim()
    J->>T: between(locations)
    T-->>J: TravelMatrix from OSRM
    J->>DB: SolveJob.startSearch()
    J->>O: solve(request)
    O-->>J: DailyAnswer
    alt solved
        J->>DB: SolveJob.succeed()
        J-)A: SolveSucceeded, after commit
        A->>DB: Plan.applySolveResult()
        Note over DB,A: routes stored, plan ready
    else failed
        J->>DB: SolveJob.fail()
        Note over DB,A: RecordSolveFailure calls Plan.endFailedSolve()
    end
    W->>C: getSolveProgress, every 2 s
    C-->>W: phase
    W->>C: getPlan
    C-->>W: routes and stops
```
*Figure 4.5: UC-06 class by class, from the button Plan routes to the stored routes. A call on Plan or SolveJob that ends at PostgreSQL means: change this object and save it.*

## 4.2 Events

A *domain event* is a small record that says something happened, such as `SolveSucceeded`. It holds IDs and
a few values. The method of the object that changed raises it. `Built in the Alpha`

- **Stored with the change.** One database transaction saves both, so neither exists without the other.
- **Delivered after it,** to a *listener*, the code that reacts, on another thread.
- **Retried when it fails.** A listener that loses a race with another writer tries 3 more times immediately.
  An event whose listener failed is sent again every minute, at most 5 times. One not finished after 2 minutes counts as
  failed. Every restart of the core sends all unfinished events again.

So a listener may get an event twice, and the second time must change nothing. Table 4.2 lists the main
events.

**Table 4.2.** The main events and the reaction to each.

| Event | Raised by | Reaction | Label |
|---|---|---|---|
| `SolveSucceeded` | `SolveJob.succeed` | `ApplySolveResult` gives the plan its routes | `Built in the Alpha` |
| `SolveFailed` | `SolveJob.fail`, `expireIfOverdue` | `RecordSolveFailure` returns the plan to *draft* or *ready* | `Built in the Alpha` |
| `PlanPublished` | `Plan.publish` | Drivers are alerted; the comparison plan is computed | `Designed, not built yet` |
| `PlanRevised` | `Plan.accept`, `handOver` and others | Drivers and recipients are told of the change | `Designed, not built yet` |
| `OrderCancelled` | `Order.cancel` | The stop leaves the plan; the recipient is told | `Designed, not built yet` |
| `RouteStarted` | `RouteRun.start` | Recipients get an "out for delivery" message | `Designed, not built yet` |
| `OutcomeRecorded` | `Delivery.recordOrHoldDelivered`, `recordOrHoldFailed` and others | The plan is matched to it; the recipient is told | `Designed, not built yet` |
| `DriverRetired` | `Driver.retire` | The account loses the Driver role | `Designed, not built yet` |

### Outside events

**The optimizer is down or slow.** The core waits for the job's time limit plus 30 seconds. The job then
fails with its reason, the plan returns to *draft* or *ready*, and the dispatcher can plan again. Nothing
retries by itself. A failure of OSRM ends the job the same way. `Built in the Alpha`

**The core restarts during a solve.** A waiting job is a row in the database, so it survives. We killed the core with
one solve running and one waiting. The core was back after 25 seconds and took the waiting job at once. It
succeeded when the optimizer was free, and failed when the optimizer was still searching for the killed job.
`Built in the Alpha`

The killed job itself is the weak point. It stays *running* and its plan *solving*, and nothing in the application
frees them: the recovery at startup (`RecoverSolveJobsAtStartup`) and the check for overdue jobs
(`ExpireOverdueSolveJobs`) are declared and not written. BR-32, that no plan stays *solving*, is not met yet. Until
it is, one of us has to free the date by hand in the database, or the dispatcher can't plan it again.
`Designed, not built yet`

**An event's listener keeps failing.** After the 5 retries the event waits in the database for the next
restart, and the log holds an error line. Meanwhile its effect is missing: a solve can succeed while its plan
still shows *solving*. No alert reaches the team yet. `Built in the Alpha`

**The geocoder is down.** The customer is saved without a location. The lookup runs again every 15 minutes
for 24 hours. Then the customer is flagged, and a dispatcher places the location by hand, which is possible
at any time. A solve drops an order with no location as *missing location* (BR-14). The second geocoder that
FR-419 asks for is not written. `Built in the Alpha`

[Hosting part: losing the server](../hosting-aws/losing-the-server.md)

## 4.3 States

Figures 4.6 to 4.8 show the states of the three objects with the longest lives. An arrow names the action, or the cause,
that moves the object on. A method checks the current state first and refuses with a named error. Two smaller states
matter as well. A user will be signed in or out, and an ended session is refused at the next request. A phone will be
online or offline: offline, it keeps the route readable and its reports waiting. Both are `Designed, not built yet`.

[Figure 4.6: The states of a solve job](../../domain_layer/domain_layer_design.md)
<!-- figure source="docs/architecture/domain_layer/domain_layer_design.md" heading="9.2 SolveJob" nth=1 height=70 direction=LR -->

A job that has ended, *succeeded* or *failed*, never changes again. In the figure, *lock not honoured* means that the
result moved a stop the dispatcher had fixed, and *a defect* is an error in our own code. `Built in the Alpha`, except that the
deadlines and the restart and date causes have nothing that triggers them yet.

[Figure 4.7: The states of a plan](../../domain_layer/domain_layer_design.md)
<!-- figure source="docs/architecture/domain_layer/domain_layer_design.md" heading="9.1 Plan (BR-12)" nth=1 height=90 -->

A plan is published only from *ready*, is not solved again once published, and is read-only once *abandoned*.
`Built in the Alpha` from *draft* to *ready*; publishing and what follows is written, not connected yet.

<!-- figure height=60 -->
```mermaid
stateDiagram-v2
  direction LR
  [*] --> pending
  pending --> arrived : arrive
  pending --> delivered : deliver
  pending --> failed : fail
  pending --> held : late report
  arrived --> delivered : deliver
  arrived --> failed : fail
  arrived --> held : late report
  held --> delivered : confirm
  held --> failed : confirm
  held --> pending : refuse
  held --> arrived : refuse
  delivered --> failed : correct
  failed --> delivered : correct
```
*Figure 4.8: The states of a delivery, the facts about one stop (the main moves).*

A driver can't change a stop once it is *delivered* or *failed*; only a dispatcher's correction can (BR-18).
A *held* report is a late one that waits for a dispatcher. `Designed, not built yet`

An import batch, one uploaded order file, is confirmed at most once, and a discarded or expired one is never
confirmed. `Built in the Alpha`
