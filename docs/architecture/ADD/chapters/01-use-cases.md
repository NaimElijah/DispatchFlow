# 1. Use Cases

This chapter updates Chapter 2 of the ARD. The fourteen use cases keep their numbers and goals.
The *Alpha*, our first working version, takes a dispatcher from the fleet to planned routes.

## 1.1 Use-case diagram

Figure 1.1 shows every use case with the people and outside parties that take part. An Admin may also do all that
a Dispatcher does.

[Figure 1.1: The use cases, who starts each one (solid) and who else takes part (dotted). UC-03 to UC-06 are `Built in the Alpha`; the others are `Designed, not built yet`](../../../requirements/use-cases.md)
<!-- figure source="docs/requirements/use-cases.md" heading="Overview" nth=1 height=104 labels=380 -->

## 1.2 The fourteen use cases

Table 1.1 says which use cases run today. Sign-in is not built, so these run without it.

**Table 1.1.** The use cases, their actors and their state.

| ID and goal | Actor | Label | Built, or what waits |
|---|---|---|---|
| UC-01 Set up DispatchFlow | Admin; server operator; email | `Designed, not built yet` | Written, not connected yet |
| UC-02 Give people access | Admin; email | `Designed, not built yet` | Only seeded test accounts |
| UC-03 Set up the fleet | Dispatcher | `Built in the Alpha` | Waits: marking a driver or vehicle unavailable, retiring records, weekly shifts |
| UC-04 Keep customers current | Dispatcher; geocoder | `Built in the Alpha` | Waits: change, retire, CSV import, fallback geocoder |
| UC-05 Load the day's orders | Dispatcher | `Built in the Alpha` | Waits: Excel, copying a date |
| UC-06 Plan the day | Dispatcher | `Built in the Alpha` | Waits: pre-flight check, manual edits, timeline |
| UC-07 Publish the plan | Dispatcher; Driver | `Designed, not built yet` | Written, not connected yet |
| UC-08 Drive the route | Driver; Waze or Google Maps | `Designed, not built yet` | No driver screens |
| UC-09 Watch the day | Dispatcher | `Designed, not built yet` | Written, not connected yet |
| UC-10 Recover from a disruption | Dispatcher | `Designed, not built yet` | Written, not connected yet |
| UC-11 Change a published route without optimizing | Dispatcher; Driver | `Designed, not built yet` | Written, not connected yet |
| UC-12 Review the day | Dispatcher | `Designed, not built yet` | Written, not connected yet |
| UC-13 Compare the solvers | Team (research); Admin | `Designed, not built yet` | Only the order generator |
| UC-14 Know when the delivery comes, and rate it | Recipient; SMS provider; Admin | `Designed, not built yet` | Written, not connected yet |

*Written, not connected yet* means that its classes and tables exist and are tested, but no screen or request reaches
them.

## 1.3 UC-05: Load the day's orders

`Built in the Alpha`

**Actor.** Dispatcher or Admin. **Precondition.** A delivery date needs its orders.

**Main flow.**

1. The dispatcher uploads a CSV file saved as UTF-8, of at most 5 MB and 1,000 data rows.
2. The system checks every row and matches it to one customer by its address text. A row that
   matches none will create a customer from its name and phone, flagged for a location check.
3. A preview shows how many rows should import, and each rejected row by its spreadsheet number
   with its reasons.
4. The dispatcher confirms within one hour.
5. The system checks every row again, creates the orders and new customers of the rows that pass,
   and lists the rows it left out.
6. A background job finds each new address's coordinates and flags a doubtful one (UC-04).

For a single order, the dispatcher fills the *New order* form instead.

**Alternatives and failures.**

- **1a.** The whole file is refused, with the reason: for example too large, an Excel workbook, not
  UTF-8, a missing column or a broken quote.
- **2a.** A row is rejected, for example for an address that several customers share, a past date,
  a repeated reference, or a date that already holds 200 orders. The other rows stay valid.
- **4a.** Every row is rejected. A confirmation is refused, since nothing would be imported.
- **4b.** The dispatcher discards the preview, or the hour ends. Nothing is imported.
- **5a.** A row that passed before fails now, for example because its date filled up. It is left
  out and listed.

**Postcondition.** The orders of the valid rows exist on their dates.

`Designed, not built yet`: Excel and Windows-1255 files, a template file, copying an earlier
date's orders, and the leave-at-door mark on the form.

## 1.4 UC-06: Plan the day

`Built in the Alpha`

**Actor.** Dispatcher or Admin. **Precondition.** The date is today or later, and its roster gives drivers a shift and a
vehicle.

**Main flow.**

1. The dispatcher opens *Plan* for a date and presses *Open a plan*.
2. The dispatcher presses *Plan routes*, which queues a *solve*: the computation of the routes.
3. In the background, the system gets the driving time between every pair of locations from the
   road-routing service. The optimization service then searches, for 60 seconds by default.
4. A *validator*, separate code that checks every planning rule, judges the result.
5. The screen follows the solve without a reload until the plan is *ready*.
6. The screen shows the validator's verdict, the totals, a card per route and the routes on a map.
7. It lists each *dropped order*, one the plan does not serve, with its reason, and each vehicle
   left out, with the cause.
8. The dispatcher chooses a route to see its stops and planned arrival times, and may plan again.

**Alternatives and failures.**

- **1a.** The date has passed. No plan can be opened.
- **2a.** The plan changed since the screen read it, or the queue is full. The request is refused.
- **3a.** The solve fails, for example because the date has no orders or a service cannot be
  reached. The screen gives the reason and the next step.
- **4a.** The validator rejects the result. The routes are not used.
- **7a.** Not every order fits, or an address has no location. The plan is still ready.

**Postcondition.** Every order given to a successful solve is on a route or listed as dropped.

`Designed, not built yet`: the pre-flight check for known problems, moving stops by hand, the
timeline, fixing a stop to its route, and our own solver.

## 1.5 UC-07, UC-08 and UC-10 in short

`Designed, not built yet` Table 1.2 gives the three use cases that follow a solved plan. UC-10 is the live re-planning that the title
page promises.

**Table 1.2.** The published day, in short.

| Use case | Main flow | Failures |
|---|---|---|
| UC-07 Publish the plan | The dispatcher reviews each route and publishes. The system checks vehicles, drivers and new orders again, and the validator re-checks every route. Each driver is alerted | A check fails: nothing is published, and every cause is named |
| UC-08 Drive the route | The driver checks the load, starts, navigates to each stop, and reports it delivered with a proof or failed with a reason. At the end the driver finishes the route | No connection: reports wait on the phone and are sent later. The route changes on the way: the driver confirms the change |
| UC-10 Recover from a disruption | The dispatcher marks a vehicle or driver unavailable, or adds or changes orders, and asks for a re-optimization of the stops that remain. A preview shows what changes for each driver. The dispatcher accepts, and only then the routes change | The preview is declined, or the search fails: the plan stays. Something changed since the preview: nothing is applied, and the change is named |

## 1.6 Revised and extended since the ARD

Table 1.3 lists the changes. The use cases it doesn't name keep the ARD's goals and main flows.

**Table 1.3.** Changes to the use cases since the ARD.

| Use case | Change | Label |
|---|---|---|
| UC-01, UC-02 | An expired set-password link can be renewed. | `Designed, not built yet` |
| UC-03 | A depot without a location keeps its vehicles out of a solve, and they are named. | `Built in the Alpha` |
| UC-04 | A location can be placed by click or keyboard, not only by dragging. | `Built in the Alpha` |
| UC-04 | A warning comes before saving a likely duplicate customer. | `Built in the Alpha` |
| UC-04 | The geocoding provider is Esri ArcGIS, no longer GovMap. | `Built in the Alpha` |
| UC-05 | A bad row no longer rejects the file. The valid rows import. | `Built in the Alpha` |
| UC-06 | The time limit is 5 to 60 seconds, 60 by default, and the screen no longer asks for it. It was 5 to 45, and 45. | `Built in the Alpha` |
| UC-06 | A leave-at-door order's window is as strict as any other for now. The ARD lets it be served late, at a cost. | `Designed, not built yet` |
| UC-06 | When the validator rejects a result, the screen says so, but doesn't list the broken rules as the ARD asks. | `Built in the Alpha` |
| UC-07 | A published plan can be cancelled, as long as no route has started. | `Designed, not built yet` |
