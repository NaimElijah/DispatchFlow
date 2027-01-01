# ADR-174: The types once named standing are named for what they answer

- **Status:** Accepted; amended by ADR-242
- **Date:** 2026-12-05

## Context

The core had eight types, or sets of types, with "standing" in their names. Each answers a
different question, in seven modules:

- Access: whether an account may drive.
- Fleet: whether a driver or a vehicle may be rostered or registered, and, as Fleet tells other
  modules, whether a driver may be planned now.
- Planning: the facts about the driver a route is handed to, and whether a vehicle is still as it
  was solved.
- Live Operations: who sent a position.
- Messaging: whether a phone is opted out.
- Customers & Orders and Reporting: whether the plan that holds an order still counts, and where
  a published plan is now.

The forces:

- **The word says nothing.** A reader who meets `Standing` or `DriverStanding` can't tell what
  question the value answers. They open the type's Javadoc to find out, and the same word in the
  next module means something else.
- **One name, different sets of values.** `PlanStanding` named three enums with three sets of
  values: one nested in the Customers & Orders domain's `Placement`, one nested in the Customers &
  Orders `spi`'s `PlacementFact`, and one in Reporting. The visual guide lists the first and the
  last among its names that look alike ([visual guide §11][VG-11]).
- **A record that repeats the question.** Access's record holds an account and one `boolean`.
  When a caller asks about one ID, the account repeats what the caller already holds, so the only
  news is the `boolean`.
- **Accepted ADRs can't be edited.** Seven of them use the old names or the word itself (listed in
  the Decision). A rename that left them unmapped would leave records that name types that no
  longer exist.

## Decision

Decided on 2026-12-05: every type, method, parameter and record component named for a standing
takes the name of what it answers. The domain document's §17 keeps the word out of the language.

Access's record `AccountStanding` is deleted, not renamed. `Accounts` answers with a `boolean` for
one account and a set for several. The others are renamed one for one, and change no behaviour.

| # | Module | Old | New | What it answers |
|---|---|---|---|---|
| 1 | Access | record `AccountStanding(account, activeDriver)`; `Accounts.standingOf(id)`; `Accounts.standingsOf(ids)` | record deleted; `boolean Accounts.isActiveDriver(AccountId)`; `Set<AccountId> Accounts.activeDriversAmong(List<AccountId>)` | Is this account an active driver, that is, active and holding the Driver role? |
| 2 | Fleet, domain | enum `Standing` {ACTIVE, NOT_ACTIVE}; `FleetRegister.standingOf(vehicle)`; parameters `standing`, `driverStanding`, `vehicleStanding`; `RosterDefault.standing` | enum `ActiveState` {ACTIVE, NOT_ACTIVE}; `FleetRegister.activeStateOf(vehicle)`; parameters `activeState`, `driverActiveState`, `vehicleActiveState`; `RosterDefault.driverActiveState` | May this driver or vehicle be rostered or registered? |
| 3 | Fleet, api | enum `DriverStandingFact` {ACTIVE, NOT_A_DRIVER, RETIRED, ANONYMIZED}; `RosteredDriver.standing`; `RosterView.Line.standing` | `DriverStatusFact`; component `status` | May this driver be planned now, and if not, why? |
| 4 | Planning | record `DriverStanding(driver, activeDriver, available)`; `Plan.handOver(routeId, DriverStanding, …)` | `NewDriver`, with the same components; parameter `newDriver` | Facts about the driver a route is handed over to |
| 5 | Planning | record `VehicleStanding(vehicle, meetsBr20)`; `ChangesSinceBasis.standing` | `VehicleAsSolved(vehicle, stillAsSolved)`; `ChangesSinceBasis.vehiclesAsSolved` | Is the vehicle still as solved ([BR-20]) when a proposal is accepted? |
| 6 | Live Operations | record `TrackingStanding(currentDriver, available, shiftEnd)`; `RouteRun.checkPositionAt(time, TrackingStanding)`; `RouteRun.acceptsPositionAt(time, TrackingStanding)` | `PositionSender`, with the same components; parameter `sender` | Who sent a position: who drives the route now, whether they are available, and their shift end |
| 7 | Messaging | `OptOutStandingView`; `OptOutQueries.standing(actor, phone)` | `OptOutStatusView`; `OptOutQueries.statusOf(actor, phone)` | Is this phone opted out, and by whose latest change? |
| 8 | Customers & Orders, domain | nested enum `Placement.PlanStanding` {IN_FORCE, ABANDONED, CANCELLED}; `Placement.Planned.standing`; `Placement.Dropped.standing` | `Placement.PlanStatus`; component `planStatus` | Does the plan that holds the order still count? |
| 8 | Customers & Orders, spi | nested enum `PlacementFact.PlanStanding` {UNPUBLISHED, PUBLISHED, ABANDONED, CANCELLED} | `PlacementFact.PlanStatus`; component `planStatus` | The same, as Planning tells Customers & Orders |
| 8 | Reporting | enum `PlanStanding` {PUBLISHED, COMPLETED, CANCELLED}; `ReportingViews.standingOf(plan)`; `Baseline.compareWith(…, PlanStanding, …)` | `PlanStatus`; `ReportingViews.planStatusOf(plan)` | Where a published plan is now |

How the Access methods answer:

- `isActiveDriver` throws `NotFound` when no account has the ID.
- `activeDriversAmong` returns the asked accounts that are active drivers, as an unmodifiable set
  in no particular order: its callers only ask whether an account is in it. An ID asked twice
  comes back once. An ID that no account has throws `NotFound` naming the first such ID asked.

The domain document's §17 **Words not used** paragraph gains "standing" for what a type answers.
A new name says what the answer is, for example *active state* or *status*
([§17][DL-17]).

The word stays where it is ordinary English and names no type: the requirements' "standing order"
(FR-88) and a customer's "standing notes" (FR-135), which the Javadoc that cites them keeps.

**The accepted ADRs that use the old names.** Their decisions stand, and none is edited. This
table maps their words to the names above.

| ADR | Its words | Now |
|---|---|---|
| [ADR-062] | "the account's standing", taken by Fleet's methods; "the new driver's standing", read by a hand-over; "standings", read by Planning's use cases | `ActiveState` (row 2); `NewDriver` (row 4); `Accounts.isActiveDriver` and `Accounts.activeDriversAmong` (row 1) |
| [ADR-103] | "the driver's standing", taken by the roster's checks; "drivers whose standing is active" | `ActiveState` (row 2); active drivers |
| [ADR-107] | `TrackingStanding` | `PositionSender` (row 6) |
| [ADR-108] | "a phone's standing" | the phone's opt-out status, which `OptOutQueries.statusOf` returns as an `OptOutStatusView` (row 7) |
| [ADR-109] | "the plan's standing"; Reporting's `PlanStanding` | `PlanStatus` (row 8) |
| [ADR-112] | "the new driver's standing"; "the standing" | `NewDriver` (row 4) |
| [ADR-121] | "the driver's standing" in a roster read; P21, "drivers whose standing is active" | `DriverStatusFact`, component `status` (row 3); active drivers |

## Consequences

- **Easy:** a reader learns what a value answers from its type's name, without opening its
  Javadoc.
- **Easy:** Access's callers stop unpacking a record. `isActiveDriver` returns what they use, and
  `activeDriversAmong` returns only the accounts that matter, so a caller can't read the wrong
  component or forget to test it.
- **Easy:** each answer is named for its question, so two modules that once shared a word no longer
  look as if they shared a meaning.
- **Hard:** the accepted ADRs keep the old names, and git history does too. A reader who finds
  `TrackingStanding` in [ADR-107] and searches the code for it finds nothing. This ADR is the map,
  and the domain document and the visual guide carry the new names.
- **Hard:** `PlanStatus` is still one name for three enums with different values, one of them in
  `PlacementFact` ([visual guide §11][VG-11] lists the names that look alike). The rename gives
  each a name that says what it answers; it does not merge them.
- **Hard:** `Accounts.activeDriversAmong` returns only the active drivers, so a caller gets no
  reason for an account that is missing from the set. An account that does not exist throws
  `NotFound` instead.
- **Cost:** no money. One pull request renames the types, their tests and the documents that name
  them, and the text of ten Backlog tickets that use the old names is rewritten.
- **Risk:** `Status` now appears in more names, and Fleet's domain already holds a status of its own
  for the driver record. A reader can take `DriverStatusFact` for that status, or
  `OptOutStatusView` for the opt-out history it summarises. The closest overlap is Planning's own
  `Plan.Status`: Customers & Orders' two `PlanStatus` enums answer whether the plan holding an order
  still counts, not which state the plan is in, so `PlacementFact.PlanStatus.PUBLISHED` also covers
  a completed plan. Each type's Javadoc says which.

## Alternatives considered

- **Rename only Access's names.** Rejected: the other seven answers have the same problem, and
  renaming one leaves the word in the language ([§17][DL-17]) for the next type to take.
- **Rename Access's record and keep it, as `AccountDriverStatus`.** Rejected: the record holds
  the account the caller asked about and one `boolean`, so the caller learns nothing from the
  account. A `boolean` and a set carry the same information with nothing to unpack, and the
  set drops the accounts the caller does not need.
- **Use booleans for Fleet's `ActiveState`.** Rejected: a call such as `assign(d, v, true, false)`
  hides which answer is which, and it compiles when the two are swapped. The two-valued enum names
  each answer at the call, and `assign` takes `driverActiveState` and `vehicleActiveState`.
- **Write no ADR, and rename in code and documents.** Rejected: the accepted ADRs would name types
  that no longer exist, and a rule of this project is that an accepted ADR is never edited. A
  record that maps the names keeps them readable.

## Revisit when

- A new type is about to be named with "standing", or with a similarly opaque word such as *state*
  or *info* on its own. Name the answer instead, and add the word to §17.
- The team's Hebrew screen terms need these concepts on screen. Then the English names and the
  Hebrew terms need a row each in §17, and a name here may change to match the company's word.
- A caller of `Accounts.activeDriversAmong` needs the accounts that are *not* active drivers, or the
  reason an account is not one. Then a richer answer, such as Fleet's `DriverStatusFact` gives for
  a driver, comes back to Access.

[ADR-062]: ADR-062-fleet-checks-the-driver-role-when-it-reads.md
[ADR-103]: ADR-103-fleet-normalizes-plates-keeps-one-pair-of-depot-hours-holds-no-vehicle-in-weekly-shifts-and-retires-and-anonymizes-drivers-through-events.md
[ADR-107]: ADR-107-live-operations-alerts-once-per-key-corrects-a-put-back-by-event-and-treats-a-reschedule-as-a-cancellation.md
[ADR-108]: ADR-108-messaging-appends-opt-ins-holds-its-fixed-wording-and-cuts-comments-to-500-characters.md
[ADR-109]: ADR-109-reporting-computes-exact-on-time-shares-from-current-facts-and-keeps-no-personal-data.md
[ADR-112]: ADR-112-a-re-optimization-keeps-every-order-and-route-a-solve-that-breaks-a-lock-fails-and-publishing-clears-locks.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[BR-20]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[DL-17]: ../architecture/domain_layer/domain_layer_design.md#17-ubiquitous-language
[VG-11]: ../architecture/domain_layer/domain_layer_visual_guide.md#11-names-that-look-alike
