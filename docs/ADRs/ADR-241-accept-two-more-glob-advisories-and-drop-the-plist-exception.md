# ADR-241: Accept two more glob advisories in the phone app's tooling until 2027-01-31, and drop the plist exception

- **Status:** Accepted
- **Date:** 2027-01-01

## Context

The `audit` CI job (`just audit`, OSV-Scanner v2.7.0, [ADR-016]) has failed on `dev` since
2026-12-30 (#557), and no commit since then changed a dependency. On 2027-01-01 it reports 22
findings: 13 advisories, against 10 package versions in the phone app's and the web workspace's
lockfiles.

Eighteen of the findings have a fix inside the ranges our dependencies declare:

| Lockfile | Package | From | To |
|---|---|---|---|
| Phone app | `ws` | 7.5.14 and 8.23.1 | 7.5.16 and 8.23.4 |
| Phone app | `js-yaml` | 3.15.2 and 4.3.2 | 3.15.3 and 4.3.3 |
| Phone app | `ua-parser-js` | 1.0.41 | 1.0.42 |
| Web workspace | `minimatch` | 11.0.10 | 11.0.31 |
| Web workspace | `@isaacs/nonrecursive-glob-match` | 1.1.0 | 1.1.14 |
| Web workspace | `js-yaml`, which `@redocly/openapi-core` pins | 4.3.2 | 4.3.3, with `@redocly/openapi-core` 1.34.25 |

`brace-expansion`, which minimatch 11 uses, moves with it from 5.1.0 to 5.1.6 in the web workspace.

The other four are two `glob` advisories, each against the phone app's 10.5.0 and 13.0.7:

- **`GHSA-ph72-6qx5-m2gq`** (CVE-2026-162270, medium), glob 10.4.0 up to, but not including, 15.0.5.
  With `includeChildMatches: false`, a folder name that holds glob characters is used as a pattern,
  so some files are hidden and others returned.
- **`GHSA-w4g8-mp59-hhc3`** (CVE-2026-162268, low), glob 9.2.0 up to, but not including, 15.0.14. A
  custom `ignore` object's `childrenIgnored` is not asked about a literal folder in the pattern, so a
  file in an excluded folder is returned. With text `ignore` patterns, glob only reads folders it
  could have skipped.

Both versions are dev-only, and their parents accept no fixed version:

- **13.0.7** comes through `@jest/reporters`, `jest-config` and `jest-runtime` 30.5.2, which declare
  `^13.0.6`. Each calls `glob.sync` once, with `windowsPathsNoEscape` and nothing else.
- **10.5.0** comes through the test-exclude 7.0.2 copies under Jest, which declare `^10.4.1`. Their
  own glob methods pass text `ignore` patterns, but `babel-plugin-istanbul`, the only package that
  uses test-exclude, calls only `shouldInstrument`.

Outside glob's own packages, no `.js`, `.cjs` or `.mjs` file in the phone app's `node_modules` names
`includeChildMatches` or `childrenIgnored`. That was searched on 2027-01-01.

The `plist` exception, `GHSA-rwwr-mcmf-whxp`, which [ADR-208] accepted, now matches nothing. The
advisory's range started at 0 then; it now covers only plist 5.0.0, and the lockfile holds 3.1.1.

## Decision

Decided on 2027-01-01. This extends [ADR-163] and amends [ADR-208], whose other decisions stand.

1. **The lockfiles take the fixed versions in the table.** No `package.json` changes.
2. **The two `glob` advisories are accepted until 2027-01-31,** each with its own entry and reason in
   `src/frontend/mobile/osv-scanner.toml`.
3. **The `plist` entry is removed.** An ignore works by advisory ID, so all it could still do is hide
   a plist 5.0.0, which has the flaw.

Seven entries remain, all until 2027-01-31: four for glob, two for minimatch and one for parse5.

## Consequences

- **Easy:** `audit` passes again, so a red job means a new problem.
- **Easy:** no tool runs on a major version outside the range it declares.
- **Hard:** glob 10.5.0 and 13.0.7 stay until Jest and test-exclude accept glob 15.0.21 or later.
- **Cost:** one more entry than before to review by 2027-01-31 (#416).
- **Risk:** an entry hides its advisory for the whole lockfile. A new dependency that uses either
  option would pass the audit unseen, so the reviewer of that change must look for it.
- **Risk:** `audit` will turn red again soon. By 2027-01-01 the authors had published three more
  advisories that OSV did not list yet:
  - `GHSA-c239-qjhw-c3qg` and `GHSA-wrmj-w8jm-xw4g`, glob, low, fixed in 15.0.20 and 15.0.21. Both
    need `includeChildMatches: false`, so the reason above covers them too.
  - `GHSA-58cg-cf7x-xrp8`, minimatch 11.0.0 to 11.0.31, medium, fixed in 11.0.33. That release was
    less than a day old, so the workspace's `minimumReleaseAge` refused it. Take it with the next
    lockfile update.

## Alternatives considered

- **npm `overrides` to glob 15.** Rejected for the reasons [ADR-023] and [ADR-163] give: Jest and
  test-exclude would run on a major they don't declare, to remove code they never reach.
- **Leave `audit` red until Jest moves.** Rejected for the reason [ADR-023] gives: a job that is
  always red stops being read, and it is a required check on every pull request.
- **Keep the plist entry until the review of 2027-01-31.** Rejected, as [ADR-210] did for glob's: an
  unused entry can only hide a flawed version.

## Revisit when

- **Jest and test-exclude accept glob 15.0.21 or later.** Refresh the lockfile and remove the
  entries.
- **`audit` reports one of the three advisories above.** Add an entry for glob's two, which the same
  reason covers, and move minimatch to 11.0.33 or later.
- **A package in the phone app passes glob `includeChildMatches: false` or a custom `ignore`
  object,** or glob reaches a shipped bundle. Fix at once.
- **An entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove it.
- **`audit` reports `GHSA-rwwr-mcmf-whxp` again.** Take plist 5.0.1 or later if a flawed copy entered.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-163]: ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md
[ADR-208]: ADR-208-take-spring-boot-4-1-4-and-accept-the-parse5-and-plist-advisories-until-2027-01-31.md
[ADR-210]: ADR-210-drop-the-third-glob-exception-now-that-its-advisory-no-longer-covers-our-copies.md
