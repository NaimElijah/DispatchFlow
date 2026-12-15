# ADR-177: `planning.domain.plan` stays one package past 30 files, because the language binds its three aggregates

- **Status:** Accepted
- **Date:** 2026-12-07

## Context

[ADR-125] left `planning.domain.plan` flat at 30 files on 2026-11-22: bound, with groups of 3 and 2
free. The mapping in #244 ([ADR-127]) deleted 4 of its files (`Layout`, `PlanSnapshot`,
`SolveJobSnapshot` and `ReoptimizationProposalSnapshot`) and added 9 stored forms, so it holds 35,
not counting `package-info.java`. That fired two triggers:

- [ADR-118]'s "An aggregate package passes 30 files with no DL §17 family to move out";
- ADR-125's "A folder this ADR leaves over 20, such as `planning.domain.plan`, passes 30 with no group
  of 4 free".

What binds the package:

- **Two restricted factories.** Every aggregate is made by a static factory on its root
  ([DL §3.5][DL-35]). These two are package-private, so each has one caller:
  - Only `Plan.requestSolve` and `Plan.requestReoptimization` call `SolveJob.queue`, after the plan's
    state and date checks. So a daily job exists only with its plan *solving* ([DL §16][DL-16]:
    creating both "removes a hop that could fail by itself and strand the plan").
  - Only `SolveJob` calls `ReoptimizationProposal.create`. So a proposal exists only for a job that
    succeeded, which [DL §4.4][DL-44] enforces by type for BR-15.
- **Lane capacity.** Only `SolveJob` calls `LaneCapacity.isFull` and `holdsAJobOf`, so a split
  would move `LaneCapacity` with `SolveJob` and widen neither.
- **Shared stored forms ([ADR-127] decision 3).**
  - `StoredDroppedOrder` serves `Plan`, `SolveJob` and `ReoptimizationProposal`, and
    `StoredDropReason` serves it and `StoredEdit`.
  - `StoredViolation` serves `Plan` and `SolveJob`.
  - `StoredSolvedRoute` and `StoredSolvedStop` serve `SolveJob` and `ReoptimizationProposal`.
  - `StoredRoutePlan` serves `Route` and `StoredSolvedRoute`, and `StoredStopPlan` serves
    `PlannedStop`, `StoredEdit` and `StoredSolvedStop`.
  - `SolutionShape` and `TimeOrder` are used by more than one of the three as well, and `StopKey` by
    `Plan` and `SolutionShape`.
  - All of them are package-private today.

What a split by aggregate would cost:

- 10 types and 16 members made public, both factories among them, counted on 2026-12-07. [ADR-178]
  later opens four of these types and their getters to reading; a split would still need their
  constructors and the rest.
  - **The types:** the seven shared stored forms (`StoredDroppedOrder`, `StoredDropReason`,
    `StoredViolation`, `StoredSolvedRoute`, `StoredSolvedStop`, `StoredRoutePlan`,
    `StoredStopPlan`), and `SolutionShape`, `StopKey` and `TimeOrder`.
  - **The members:**
    - `SolveJob.queue` and `ReoptimizationProposal.create`;
    - the constructor and the getter of each of `StoredDroppedOrder`, `StoredDropReason`,
      `StoredViolation`, `StoredRoutePlan` and `StoredStopPlan`;
    - `StoredSolvedRoute.flatten` and `assemble`;
    - `SolutionShape.brokenBy` and `TimeOrder.notBefore`.
- The stored forms import `drop` and `solution`, so they can't join the root, which imports no
  subpackage (ADR-118 rule 2).
- `StoredEdit` and `StoredPin` use `Edit` and `Pin`, so they would stay in `plan`; moving them makes
  a cycle.
- `solvejob` and `proposal` would hold 2 files each, under ADR-125's 4, unless the shared types sink
  into them against rule 2.
- An ArchUnit rule would stand in for the compiler, and in production code only: the architecture
  tests import no test classes, and the tests call `SolveJob.queue` at 9 sites.
- Today ArchUnit stands in for visibility only where Java can't express the rule, as
  `lockReadsOnlyFromPersistence` and `optimizerResultsOnlyFromOptimizerAdapter` do, whose callers are
  adapters in another layer.

What is free: no DL §17 family of 4.
- The publishing inputs are 3. `PublishingStep` stays in the root, because the error names it.
- A route's index, lock and check state are 3.
- `Seed` with `SolverName` is 2.
- The inputs a use case reads before its transaction have no §17 term, and "fact" already means
  something that happened on the street.

`orders.domain`, which is bound, holds 42 files and stays flat by ADR-118 and ADR-125.

Read access to these stored forms is decided apart, in [ADR-178]. It opens no constructor, writer or
factory, so it loosens none of the bindings above.

## Decision

Decided on 2026-12-07.

1. **`planning.domain.plan` stays one package** past 30 files. It holds:
   - `Plan`, `SolveJob` and `ReoptimizationProposal`, and their parts;
   - the stored forms they share;
   - the values only they use.

   ADR-118 rules 1, 4 and 8, and ADR-125 decision 1, stand as written: their 30- and 20-file
   thresholds split only what can move (ADR-118 rule 8), and nothing here can.
2. **This replaces two triggers, for this package only.**
   - ADR-118's "An aggregate package passes 30 files with no DL §17 family to move out".
   - ADR-125's "A folder this ADR leaves over 20, such as `planning.domain.plan`, passes 30 with no
     group of 4 free".

   This ADR's *Revisit when* takes their place. For every other package they stand.
3. **A free group still moves.** If a change leaves 4 files that form one DL §17 concept and use
   nothing in the package, they move under ADR-125 as written, with no new ADR.
4. **The package's `package-info` names this ADR** beside the binding it already explains.

## Consequences

- **Easy:**
  - no file moves and no import changes;
  - this ADR widens no visibility, so DL §4.4's guarantees by type stay by type. [ADR-178] opens
    some stored forms to reading only; their constructors stay package-private, so they stay closed
    to writers;
  - the paths named in open issues stay right.
- **Hard:**
  - the folder opens onto 35 files, nine of them `Stored…`, and a reader finds `SolveJob` and
    `ReoptimizationProposal` by name, not by package;
  - each new type that two of the three aggregates share adds to what a later split would widen.
- **Cost:** this ADR, two Status lines, the index row and its summary, the package's
  `package-info`, and a pointer each in `architecture.md`, `bounded-contexts.md` and the domain
  layer's visual guide.
- **Risk:** the package grows unnoticed, since no test counts the files in a package. Review watches
  the trigger.

## Alternatives considered

- **Split by aggregate, with a package for the shared stored forms.** Rejected:
  - 10 types and 16 members made public, both restricted factories among them;
  - two packages of 2 files;
  - a package split by kind, which ADR-118 rejects.
- **Split by aggregate, the shared types sunk into the lowest aggregate package.** Rejected: the same
  widening, and `proposal` would hold the route and stop forms that `plan` uses, against ADR-118
  rules 2 and 3.
- **Nest stored forms in their users until the count is 30.** Rejected: it meets the count by hiding
  files, not grouping them, and grows `Plan.java`, already 2,718 lines.
- **A `route` package of a route's index, lock, check state and staffing.** Rejected:
  - staffing is the roster's answer that publishing reads, and without it the group is 3;
  - the package wouldn't hold `Route`, which ADR-118 rule 6 forbids.
- **Let the use case queue the job, or have `Plan` pass `SolveJob` a token.** Rejected:
  - DL §16 creates the job with the plan's *solving* state so that no hop can strand the plan;
  - on the classpath, Java can grant access only to a whole package, not to one class in another
    package.
- **One copy of each shared stored form per aggregate.** Rejected: about 600 lines repeated up to
  three times, each copy mapping the same columns.
- **Decide later.** Rejected: both triggers stay fired and the decision unrecorded.

## Revisit when

- **The package passes 40 Java files,** not counting `package-info.java`: one more change the size
  of #244. Measure again what a split would widen, against this ADR's list. A split would also
  need [ADR-178] decision 7 amended, because `storedFormsOpenNoWayToBuildOrChangeThem` refuses
  the public constructors it needs.
- **DL §4.4 or §16 stops requiring that only `Plan` queues a job, or that only a succeeded job
  creates a proposal.** The factories then bind nothing, and ADR-118 splits the package with only the
  stored forms to settle.
- **A second package passes 30 files bound only by package-private access.** One example is
  `orders.domain`, once DL §9.6 drops `OrderStatus.derive(Order, …)` and only `ImportBatch`'s calls
  still bind it. Decide once, for both, whether an ArchUnit rule may stand in for package-private
  access in a split.

[ADR-118]: ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md
[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-178]: ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md
[DL-16]: ../architecture/domain_layer/domain_layer_design.md#16-why-it-looks-like-this
[DL-35]: ../architecture/domain_layer/domain_layer_design.md#35-factories
[DL-44]: ../architecture/domain_layer/domain_layer_design.md#44-planning
