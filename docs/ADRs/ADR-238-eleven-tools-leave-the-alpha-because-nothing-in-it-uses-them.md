# ADR-238: Eleven tools leave the Alpha, because nothing in it uses them

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

The tech stack says when each tool is adopted, and it wins over the roadmap on that
([TS §20][TS-20], [ADR-093]). On 29 December 2026, a week before the Alpha is handed in, it still
gave the Alpha these eleven. No build file or folder holds them, and nothing the Alpha commits to
uses them:

| Tool | What it is for | Why the Alpha works without it |
|---|---|---|
| **d3-scale**, for the timeline, with the sortable table of every route and stop | [FR-25] and [FR-151], both Should | The Alpha shows routes on a map, each with its stop list. [#235][ISSUE-235] left the switch between map, timeline and table out |
| **Apache POI**, for spreadsheet exports | [FR-107], a Could | The daily summary's ticket, [#237][ISSUE-237], leaves the export out. Excel imports were already Semester B |
| **@mantine/charts** | The analytics dashboard, [FR-41], a Could | The Alpha has no dashboard, and #237 draws its bars with plain CSS |
| **@hebcal/core** | Holidays in the working calendar, [FR-80], a Could | The Alpha has no working calendar |
| **Caffeine** | Caching the counters that revoke access tokens ([ADR-045]), and the company settings | Without sign-in there are no counters to cache, and the core reads the settings without a cache |
| **JaCoCo** and **pytest-cov** | Measuring how much code the tests run | No requirement, ticket or CI check asks for a figure |
| **Tabler Icons** | A set of ready-made icons | The web app draws its few icons itself, in `DepotIcon.tsx` and `RuleCheckCard.tsx` |
| **Bruno** | Trying the client API by hand, from collections in the repository | `just seed` loads a day through the same API, and `curl` sends one request |
| **`CODEOWNERS`** | Asking the right person for a review | The rule on `dev` and `main` asks for one approval from anyone, and does not read the file |
| **import-linter in `src/research`** | Keeping research out of the optimizer's `adapters/inbound/http` | The project holds the order generator and `just seed`. The solver adapters and the study it would guard are Semester B |

Leaving the rows as they were would make the tech stack, and the design document written from it,
describe an Alpha that was not built.

## Decision

Decided on 29 December 2026. Ten of the tools wait for the work that needs them, and one is dropped.
Why the ten were chosen over their alternatives does not change.

**In the January break:**

1. **JaCoCo** and **pytest-cov** come with the other code checks.

**With sign-in,** in the Alpha if time allows, otherwise in Semester B:

2. **Caffeine** comes with the first request that checks a revocation counter.

**In Semester B:**

3. **d3-scale** comes with the timeline ([FR-25]), and the sortable table of every route and stop
   comes with it ([FR-151]). **TanStack Table stays in the Alpha:** it already draws the stop list.
4. **Apache POI** comes with the first Excel import or spreadsheet export, whichever is built first.
5. **@mantine/charts** comes with the dashboard ([FR-41]).
6. **@hebcal/core** comes with the working calendar ([FR-80]).
7. **Bruno** comes with the first collection someone on the team wants to share.
8. **`CODEOWNERS`** comes when a review by an area's owner is made a rule on `dev`.
9. **import-linter in `src/research`** comes with the first solver adapter there. This amends the
   table of [ADR-040], which gives the Alpha both Python projects. **The optimizer keeps it:** its
   contracts already run in CI.

**Dropped:**

10. **Tabler Icons.** The web app keeps drawing its icons as SVG in its own components.

Some rows still say Alpha with nothing installed, because their work is not built yet: sign-in, the
event stream, drag and drop on the planning screen, and signatures. They keep their place.

## Consequences

- **Easy:** the eleven no longer read as part of the Alpha.
- **Easy:** no new dependency has to be justified, pinned and audited before the hand-in.
- **Hard:** the design document can give the number of tests that pass, but not how much of the code
  they run.
- **Hard:** until import-linter runs in `src/research`, only review keeps it out of the optimizer's
  HTTP adapter.
- **Cost:** each new icon is drawn, or copied under a licence we check, by hand.
- **Risk:** Semester B may have no time for some of them. A later ADR then drops those.
- **Difference from the ARD:** its planning use case reviews the day on a map, a timeline and a
  table. The Alpha it commits to in §5.2 asks for the map and each route's stops, so only the full
  system still owes the other two.

## Alternatives considered

- **Adopt them before the hand-in.** Rejected: the last week would go on tools no committed screen
  uses.
- **Drop all eleven.** Rejected for now: the requirement rows behind most of them still stand.
- **Keep Tabler Icons for Semester B.** Rejected: no requirement asks for an icon set, and the phone
  app takes its icons from another package ([TS §11][TS-11]).
- **Leave the rows and explain the gap in the design document.** Rejected: the tech stack is the one
  home of when a tool is adopted, so the correction belongs there.

## Revisit when

- Semester B's plan is made. A tool whose requirement is not in it moves again, or is dropped.
- A module of `src/research` imports `dispatchflow_optimizer.adapters.inbound`. Adopt import-linter
  there at once.
- One screen of the web app needs more than about five new icons. Compare an icon package again.

[ADR-040]: ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md
[ADR-045]: ADR-045-generation-counters-revoke-tokens.md
[ADR-093]: ADR-093-the-implementation-plan-is-retired-and-a-roadmap-holds-the-dates.md
[FR-25]: ../requirements/requirements.md#dispatcher-views
[FR-41]: ../requirements/requirements.md#reporting-and-baseline
[FR-80]: ../requirements/requirements.md#fleet-depots-and-shifts
[FR-107]: ../requirements/requirements.md#reporting-and-baseline
[FR-151]: ../requirements/requirements.md#dispatcher-views
[ISSUE-235]: https://github.com/NaimElijah/DispatchFlow/issues/235
[ISSUE-237]: https://github.com/NaimElijah/DispatchFlow/issues/237
[TS-11]: ../architecture/tech_stack.md#11-phone-app
[TS-20]: ../architecture/tech_stack.md#20-adoption-order
