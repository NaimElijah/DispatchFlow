# ADR-176: Accept a third glob advisory in the phone app's tooling until 2027-01-31, and take minimatch 11.0.10

- **Status:** Accepted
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
  - It affects every glob up to 14.0.5. The phone app's lockfile holds 7.2.3, 10.5.0 and 13.0.7,
    all dev-only. They come through Jest 30.5.2 (`@jest/reporters`, `jest-config` and
    `jest-runtime`, which declare `^13.0.6`) and the test-exclude copies under Jest: 6.0.0, which
    declares `^7.1.4`, and 7.0.2, which declares `^10.4.1`.
  - The only fix is glob 14.0.6, which none of them accepts.
- **Where the glob flaw could be reached.**
  - Jest's own three glob calls pass no `ignore` option, as [ADR-163] found.
  - test-exclude passes its exclude list as `ignore`. That list is the repository's own relative
    patterns (`**/node_modules/**` and the like), and CI checks out to a path with no brace.
  - So the flaw needs an absolute exclude pattern and a brace in the checkout path, and at worst it
    leaves a file in a coverage listing. Nothing reaches an app bundle.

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
- **Hard:** glob 7.2.3, 10.5.0 and 13.0.7 stay in the phone app's lockfile until Jest and
  test-exclude accept glob 14.
- **Hard:** the audit fails again from 2027-01-31, unless each entry is fixed, justified again or
  removed.
- **Cost:** one more entry for the team to keep current.
- **Risk:** `IgnoredVulns` filters by advisory ID for the whole lockfile. A new dependency that
  passes glob an absolute `ignore` pattern built from a path it doesn't control would pass the audit
  unseen. Only the reviewer of that change can catch it.

## Alternatives considered

- **npm `overrides` in the phone app** (`glob: 14.0.6`). Rejected for the reasons [ADR-023] and
  [ADR-163] give: Jest and test-exclude would run on a major they don't declare, and the flaw gives
  an attacker nothing here.
- **Leave `audit` red until upstream moves.** Rejected for the reason [ADR-023] gives: a job that
  is always red stops being read, and it would fail every teammate's pull request.
- **Accept the minimatch advisory too.** Rejected: an in-range fix exists, and [ADR-016] accepts
  only what can't be fixed yet.

## Revisit when

- **Jest and test-exclude accept glob 14.0.6 or later.** Refresh the lockfile and remove the
  entry.
- **Any package in the phone app passes glob an absolute `ignore` pattern, or one built from
  outside the repository.** Read the caller again, and fix at once if its input comes from outside.
- **glob reaches a shipped bundle.** Fix at once.
- **The entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove
  it.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-163]: ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md
