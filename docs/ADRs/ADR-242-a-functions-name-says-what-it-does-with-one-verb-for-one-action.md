# ADR-242: A function's name says what it does, with one verb for one action

- **Status:** Accepted
- **Date:** 2027-01-01

## Context

About 7,900 functions were read for [#546], with the 2,079 record fields that are read as functions
too. In about 2,460 of them, a line that calls the function did not say what happens:

- **A word that could mean anything.** `at` returned a place, a solve time, a version or the minutes
  after eight, and `stored` named twelve different things.
- **A hidden action.** `auditLog.succeeded(…)` writes a record, `GeocodeCache.find` also marks the
  entry used, and `delivery.deliver(…)` delivers nothing: it records what the driver reported, or
  holds the report.
- **Several styles for one thing.** A lookup was `get`, `of`, `uncancelledOn`, `withEmail` or a bare
  noun, sometimes in one interface, and `get` could come back empty.

Each of the team must be able to explain this code from the line that uses it ([ADR-174] asked the
same of types). Accepted ADRs name more than 70 of these functions, and an accepted ADR is not edited.

## Decision

Decided on 2027-01-01. This amends [ADR-174], some of whose names change again, and extends
[ADR-120], whose point 5 stands.

**The test.** Read a line that calls the function, together with its type. If it does not say what
happens, the name is wrong. A clear name stays, even if it is one word.

**The verbs.** One action has one verb in every component:

| What the function does | Its name |
|---|---|
| Looks up one thing that must exist | `get…` |
| Looks up one thing that may be missing | `find…`, a repository's `find(id)` included |
| Looks up several things | `list…` |
| Counts | `count…` |
| Checks, and passes, returns or refuses | `require…` |
| Checks, and answers with what it found | `check…` |
| Answers yes or no | a question: `isAvailable`, `hasMore`, `contains` |
| Converts one thing into another | `to…` |
| Reads a value out of text, and may refuse it | `parse…` |
| Makes an object from several inputs | `build…` |
| Makes a new domain record | `create…` |
| Loads rows into an object the transaction already holds | `fetch…` |
| Takes a lock, then reads | `…UnderLock` |
| Adds to a collection or a repository, or takes out | `add…`, `remove…` |
| Writes an aggregate through its repository | `save` |
| Writes anything else to a store | `store…` |
| Fills an aggregate's own columns, inside it | `store…` or `change…`, never `set…` ([DL §3.10]) |
| Deletes rows or files for good | `delete…` |
| Removes personal data | `erase…` or `anonymize…` |
| Returns what the object holds | a plain noun: `plan.routes()` |
| Returns a copy with one thing changed | `with…` or `without…` |

**These keep their names:**

- a command's single method, named for its verb ([ADR-120], point 5);
- the factories `of`, `from` and `ofStored`, `apply` on a `…Change`, and `on(event)` on a listener;
- what a framework, a contract or the database reads: overridden methods, the client API's
  operations, Spring Data's derived queries, and the fields of events, errors, settings, stored
  values and JSON.

**What the accepted ADRs call them.** Their decisions stand, and none is edited. This table maps
their names to the new ones.

| Type | Name in the ADR | Name now | ADR |
|---|---|---|---|
| every repository | `get` | `find` | [126] |
| `UserAccountRepository` | `activeAdminsUnderLock` | `readActiveAdminsUnderLock` | [129], [136] |
| `UserAccountRepository` | `activeGenerationOf` | `findActiveGeneration` | [130] |
| `SessionRepository` | `liveGenerationOf` | `findLiveGeneration` | [130] |
| `SessionRepository` | `deleteEndedBefore` | `deleteEndedUpTo` | [129] |
| `Session` | `changedBeyondContactTimes` | `hasChangesBeyondContactTimes` | [128] |
| `RoleSet` | `grant` | `grantFor` | [104] |
| `Company` | `profile` | `getProfile` | [120], [190] |
| `AuditLog` | `succeeded` | `recordSuccess` | [149] |
| `AuditLog` | `refused` | `recordRefusal` | [120], [129], [140], [149], [150] |
| `Refusals` | `recordedBy` | `runAndRecordAnyRefusal` | [150] |
| `StoredStateInvalid` | `whileRestoring` | `restoreOrThrow` | [106], [111], [126], [127], [178] |
| `RuleViolation` | `inField` | `buildOrRefuseField` | [215] |
| `TraceIds` | `fresh` | `generate` | [187] |
| `EventPublicationRetries` | `purgeCompleted` | `deleteOldCompleted` | [168] |
| `Caller` | `mayChange` | `canRequestChangeData` | [223] |
| `DayRoster` | `assign` | `assignVehicle` | [062], [174] |
| `FleetFacts` | `assignability` | `checkAssignable` | [121] |
| `FleetQueries` | `register`, `drivers` | `getFleetRegister`, `listDrivers` | [203] |
| `OrderRepository`, `SolveJobRepository` | `capacityUnderLock` | `readCapacityUnderLock` | [129] |
| `CustomerQueries` | `show`, `flagged` | `get`, `listFlaggedAddresses` | [203] |
| `CustomerQueries` | `likelyDuplicates`, `geocodingBacklog` | `listLikelyDuplicates`, `getGeocodingBacklog` | [203] |
| `GeocodeCache` | `find` | `findAndMarkUsed` | [204] |
| `OrderQueries` | `ofDate` | `listForDate` | [214] |
| `OrderPlacement`, and `PlanningViews` behind it | `placementOf`, `placementsOn` | `getPlacement`, `listPlacementsOn` | [121], [214] |
| `StopProgress` | `statesOn` | `listStatesOn` | [214] |
| `RecipientContactFact` | `orderRecipient`, `customerContact` | `recipientPhone`, `customerPhone` | [165] |
| `Plan` | `afterMove`, `afterTakeOff`, `afterPlacing`, `afterPin`, `afterUnpin`, `afterUndo`, `afterRedo`, `afterHandOver` | the same with `layoutAfter…`, as in `layoutAfterMove` | [112] |
| `Plan` | `solveFailed` | `endFailedSolve` | [101], [112] |
| `SolveJob`, `RunSolveJobChange` | `searchStarted` | `startSearch` | [112] |
| `SolveJobRepository` | `claimNext` | `lockOldestQueued` | [129], [187] |
| `RouteOptimizer` | `solvers` | `listSolvers` | [187] |
| `FeasibilityChecker` | `unavailableFor` | `createUnavailableEvaluation` | [121] |
| `SolveStats` | `reached` | `reachedCount` | [120], [198] |
| `SolutionShape` | `brokenBy` | `ruleBrokenBy` | [177] |
| `TimeOrder` | `notBefore` | `laterOf` | [177] |
| `NewDriver` | `activeDriver`, `available` | `isActiveDriver`, `isAvailable` | [174] |
| `VehicleAsSolved` | `stillAsSolved` | `isAvailableWithSolvedDriver` | [174] |
| `PositionSender` | `currentDriver`, `available` | `isCurrentDriver`, `isAvailable` | [174] |
| `RouteRun` | `checkPositionAt` | `requirePositionAccepted` | [174] |
| `RouteRun` | `acknowledge` | `confirmRevision` | [114] |
| `RouteRun` | `start` on a run that exists; the factory keeps its name | `refuseSecondStart` | [114] |
| `Delivery` | `eraseExpired` | `eraseExpiredData` | [107] |
| `RouteRunRepository` | `startedOn` | `listForDate` | [127] |
| `LiveOpsViews` | `unacknowledgedAt` | `listOpenAlertsAsOf` | [127] |
| `KeptPosition` | `at` | `coordinates` | [181] |
| `StopMessagesRepository` | `countAnswer` | `addAnswerIfCapHasRoom` | [128], [129] |
| `StopMessagesRepository` | `capOn` | `readDailyCapUnderLock` | [129] |
| `OptOutQueries` | `statusOf` | `getStatus` | [174] |
| `MessagePlanRevisedChange` | `stopsOf` | `listJoinedAndDroppedStops` | [179] |
| `MessageRouteStartedChange` | `stopsOf` | `listRouteStops` | [179] |
| `ProjectArrivalsChange` | `stopsOn` | `listTodaysStops` | [179] |
| `ReportingViews` | `planStatusOf` | `findPlanStatus` | [174] |
| `ComputeBaselineChange` | `requestFor` | `buildRequest` | [178] |
| `RecomputeBaselineChange` | `requestFor` | `buildRequestIfNeeded` | [178] |
| the web app's `coreCalls.ts` | `answerOf` | `requireAnswer` | [154], [161], [217] |
| the web app's `coreCalls.ts` | `retryRead` | `shouldRetryRead` | [154] |
| the web app's `planProblem.ts` | `planProblem` | `decideWhereProblemShows` | [215] |
| the core's test helper `AsSaved` | `asSaved` | `saveInMemory` | [127] |
| research's `fake_esri.py` | `normalize` | `normalize_address` | [219] |

The renames land one part at a time, in the pull requests that say *Part of #546*. Until a part is
merged, its code still has the old names.

## Consequences

- **Easy:** a teammate explains a use case from its lines, without opening each function.
- **Easy:** a hidden write, lock or refusal shows where it is called.
- **Easy:** a new function takes its verb from the table, so two people choose the same name.
- **Hard:** names are longer, and more lines wrap.
- **Hard:** the accepted ADRs, the comments of applied migrations and the git history keep the old
  names. This ADR is the map.
- **Cost:** no money. Nine pull requests touch most of the code files, so a branch started before them
  conflicts when it merges `dev`.
- **Risk:** a name that a string repeats, such as a test's method source or an architecture rule, is
  not renamed by the compiler. Each pull request compares the compiled code before and after, and
  runs the full tests of its component.

## Alternatives considered

- **Rename only the functions that nobody could explain.** Rejected: one interface would mix
  `findByEmail` with `uncancelledOn`, and the next author would have two styles to copy.
- **Start every function with a verb, `getRoutes` included.** Rejected: an accessor is not an action,
  and Java's records name theirs after the field.
- **Rename as each file is next changed.** Rejected: [ADR-174]'s words would stay mixed for months,
  and a rename would hide inside a change of behaviour.
- **Check the verbs with a linter.** Rejected for now: no rule can tell whether a name is true, and a
  reviewer already reads each new one.

## Revisit when

- **A review finds the same verb used for two actions, or two verbs for one.** Correct the table with a
  new ADR, and the code with it.
- **New code keeps missing the table.** Then an architecture test for the ports' verbs is worth its cost.

[#546]: https://github.com/NaimElijah/DispatchFlow/issues/546
[DL §3.10]: ../architecture/domain_layer/domain_layer_design.md#310-a-rich-model
[ADR-120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[ADR-174]: ADR-174-the-types-once-named-standing-are-named-for-what-they-answer.md
[062]: ADR-062-fleet-checks-the-driver-role-when-it-reads.md
[101]: ADR-101-completed-plans-take-late-outcomes-as-revisions-and-routes-keep-an-index.md
[104]: ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md
[106]: ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[107]: ADR-107-live-operations-alerts-once-per-key-corrects-a-put-back-by-event-and-treats-a-reschedule-as-a-cancellation.md
[111]: ADR-111-attempt-is-a-shared-kernel-value-and-names-and-addresses-drop-invisible-fillers.md
[112]: ADR-112-a-re-optimization-keeps-every-order-and-route-a-solve-that-breaks-a-lock-fails-and-publishing-clears-locks.md
[114]: ADR-114-live-operations-reaches-planning-from-its-own-listener-and-names-every-fact-it-judges.md
[120]: ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md
[121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[128]: ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md
[129]: ADR-129-transactions-start-only-in-the-service-layer.md
[130]: ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[136]: ADR-136-the-core-waits-two-seconds-for-a-lock-and-a-lock-it-cannot-get-is-retried.md
[140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[149]: ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md
[150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[165]: ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md
[168]: ADR-168-every-layer-of-a-module-keeps-to-the-spi-its-arrows-name-and-the-registry-job-is-tested-as-scheduled.md
[174]: ADR-174-the-types-once-named-standing-are-named-for-what-they-answer.md
[177]: ADR-177-the-plan-package-stays-whole-past-30-files-because-the-language-binds-its-aggregates.md
[178]: ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md
[179]: ADR-179-a-read-only-transaction-may-ask-for-repeatable-read-where-its-reads-must-agree.md
[181]: ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[187]: ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md
[190]: ADR-190-the-migration-creates-the-one-company-profile-and-company-not-set-up-is-dropped.md
[198]: ADR-198-the-core-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-and-a-failed-search-keeps-its-stats-without-a-replay-count.md
[203]: ADR-203-a-query-service-is-wired-once-its-first-called-body-is-built.md
[204]: ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md
[214]: ADR-214-a-class-a-built-use-case-needs-is-wired-before-its-bodies-are-built-and-two-unbuilt-reads-answer-no-entry.md
[215]: ADR-215-the-use-case-names-the-field-whose-text-or-phone-was-refused.md
[217]: ADR-217-the-client-types-each-answer-from-the-contract-so-a-list-stays-a-list.md
[219]: ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
[223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
