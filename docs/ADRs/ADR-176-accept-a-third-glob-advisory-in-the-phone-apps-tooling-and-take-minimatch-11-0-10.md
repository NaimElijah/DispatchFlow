# ADR-176: Accept a third glob advisory in the phone app's tooling until 2027-01-31, and take minimatch 11.0.10

- **Status:** Accepted; extended by ADR-208; amended by ADR-210
- **Date:** 2026-12-06

## Context

The `audit` CI job (`just audit`, OSV-Scanner v2.7.0, [ADR-016]) passed on `dev` at `1c0e7b89`
(#350) on 2026-12-05 at 11:46 UTC. It failed on both runs of #351 on 2026-12-06, a change to
Markdown and one Java comment. Two advisories, published on 2026-12-04 at 21:47 and 21:52 UTC,
reached the OSV database between those runs. So `audit` is red on every branch.

- **`GHSA-3924-r96c-gp9w`, minimatch, low.**
  - A `__proto__` key in the options passed to `minimatch()` poisons its shared matcher cache.
  - It affects minimatch 11.0.6 to 11.0.9. The web workspace's lockfile holds 11.0.9, through
    eslint 10.15.0, `@eslint/config-array` 0.23.6 and `@typescript-eslint/typescript-estree` 8.74.0.
  - They declare `^11.0.5`, `^11.0.5` and `^11.0.1`, so 11.0.10, published on 2026-11-30, is in
    range and past the workspace's one-day `minimumReleaseAge`.
- **`GHSA-c6wh-w8c3-cv3g`, glob, medium.**
  - glob composes an absolute `ignore` pattern by pasting the root or cwd path into a pattern. A
    path that holds a brace is brace-expanded, so the pattern stops matching and the file it should
    exclude is returned.
  - The advisory's range starts at 0, so OSV-Scanner flags every glob up to 14.0.5, but it says
    versions before 14.0.4 were not checked. The code it describes, `slashRoot` in
    `dist/commonjs/ignore.js`, is in the published 14.0.0 and 14.0.5 and not in 13.0.7, and the
    installed 10.5.0 and 7.2.3 don't have it either: they match an ignore pattern without pasting
    the root into it.
  - The phone app's lockfile holds 7.2.3, 10.5.0 and 13.0.7, all dev-only:
    - 13.0.7 through Jest 30.5.2 (`@jest/reporters`, `jest-config` and `jest-runtime` declare
      `^13.0.6`);
    - 10.5.0 through the test-exclude 7.0.2 copies under Jest 30 (`^10.4.1`);
    - 7.2.3 through test-exclude 6.0.0 (`^7.1.4`), under babel-plugin-istanbul 6.1.1 and
      babel-jest 29.7.0, which `@react-native/jest-preset` 0.88.1 declares under jest-expo.
  - None of these copies holds the flawed code, and none is called with an outside path. Every
    test-exclude copy is used only by babel-plugin-istanbul, which calls `shouldInstrument`, never
    test-exclude's glob methods (`babel-plugin-istanbul/lib/index.js:108`). Jest's own three glob
    calls pass no `ignore` option, as [ADR-163] found.
  - The only release outside the advisory's range is glob 14.0.6, which none of their parents
    accepts.

## Decision

Decided on 2026-12-06. This extends [ADR-163].

1. **The lockfile takes minimatch 11.0.10,** in the web workspace's `pnpm-lock.yaml`, through
   `pnpm update minimatch --recursive --depth Infinity --lockfile-only`. No `package.json` changes,
   and no exception is needed.
2. **The `glob` advisory is accepted until 2027-01-31.** A new `[[IgnoredVulns]]` entry,
   `GHSA-c6wh-w8c3-cv3g`, goes into `src/frontend/mobile/osv-scanner.toml`, with
   `ignoreUntil = 2027-01-31` and a reason.

Every entry keeps the date 2027-01-31, so all of them are reviewed together. The phone app's file
now holds six entries: zod, two for minimatch and three for glob.

## Consequences

- **Easy:** `audit` passes again, so a red job means a new problem.
- **Easy:** no tooling runs on a major outside its declared range.
- **Hard:** glob 7.2.3, 10.5.0 and 13.0.7 stay in the phone app's lockfile until Jest,
  babel-plugin-istanbul (which pins test-exclude to `^7.0.1`) and `@react-native/jest-preset` move
  to releases that take glob 14.0.6 or later.
- **Hard:** the audit fails again from 2027-01-31, unless each entry is fixed, justified again or
  removed.
- **Cost:** one more entry for the team to keep current.
- **Risk:** `IgnoredVulns` filters by advisory ID for the whole lockfile. Today the entry hides no
  flawed code; its only effect would be to hide a glob 14.0.0 to 14.0.5 that entered the phone
  app's lockfile, which would pass the audit unseen. Only the reviewer of that lockfile change can
  catch it.

## Alternatives considered

- **npm `overrides` in the phone app** (`glob: 14.0.6`). Rejected for the reasons [ADR-023] and
  [ADR-163] give: Jest and test-exclude would run on a major they don't declare, to remove code
  that isn't in the copies they use.
- **Leave `audit` red until upstream moves.** Rejected for the reason [ADR-023] gives: a job that
  is always red stops being read, and it would fail every teammate's pull request.
- **Accept the minimatch advisory too.** Rejected: an in-range fix exists, and [ADR-016] accepts
  only what can't be fixed yet.

## Revisit when

- **glob 14.0.0 to 14.0.5 enters the phone app's lockfile.** Take 14.0.6 or later at once: this
  entry would hide it.
- **Jest, babel-plugin-istanbul and `@react-native/jest-preset` move to releases that take glob
  14.0.6 or later.** Refresh the lockfile and remove the entry.
- **glob reaches a shipped bundle.** Fix at once.
- **The entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove
  it.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-163]: ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md
