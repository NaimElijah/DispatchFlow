# ADR-163: Accept a second glob and a second minimatch advisory in the phone app's tooling until 2027-01-31, and drop the withdrawn deepmerge entry

- **Status:** Accepted; extended by ADR-176, ADR-208 and ADR-241
- **Date:** 2026-12-01

## Context

The `audit` CI job (`just audit`, OSV-Scanner v2.7.0, [ADR-016]) failed on `dev` at `4891d168`
(#321) on 2026-12-01 at 01:46 UTC. It failed again at `a83122e7` (#287) and `fa228f32` (#108).
Every other CI job passed. The pull-request run of #321, at 01:43 UTC, was the last green audit.
Those commits did not cause the failures: five advisories were published that day. The 01:46
failure was glob's alone. cross-spawn's advisory followed at 02:58 UTC, minimatch's at 18:06, ws's
at 18:12 and terser's at 18:35.

| ID | Package and CVSS | Flaw | Found in |
|---|---|---|---|
| `GHSA-qxr8-q827-836c` | `glob` >= 13.0.5 and < 14.0.6; 6.3 (medium) | `ignore` patterns skip the `braceExpandMax` limit that patterns get, so one crafted ignore pattern burns seconds of CPU | Phone app: 13.0.6, marked dev |
| `GHSA-c859-jr93-m5j4` (CVE-2026-140006) | `minimatch` >= 7.4.0 and < 11.0.8; 5.4 (medium) | A pattern that embeds literal text can match more or less than that text: through `escape()`, a leading `!` or `#` stays live; through `escape()` or by hand, an escaped backslash before a brace group collapses and frees the next wildcard | Phone app: 10.2.6, and 9.0.9 marked dev |
| `GHSA-ghv9-86vm-4v8m` | `cross-spawn` >= 7.0.0 and < 7.1.0, and < 6.0.7; 9.2 (critical) | On Windows, a crafted argument to a batch file breaks out of its quotes and runs commands | Web app: 7.0.6, through ESLint 10. Phone app: 7.0.6 |
| `GHSA-37g9-w4hg-h9qr` | `ws` < 7.5.14 and 8.x < 8.23.0, among older lines; 7.5 (high) | Unbounded automatic pong responses exhaust memory | Phone app: 7.5.13, and 8.22.0 marked dev |
| `GHSA-6jpm-p5cq-9q44` | `terser` 5.x < 5.51.3, and < 4.8.2; 5.3 (medium) | An input source map's `sourcesContent` leaks into the output | Phone app: 5.51.2 |

Three of them need no exception. Each has a fix inside the ranges our dependencies declare, so
the lockfiles take it without a change to any `package.json`, all of it released at least two days
before:

- **cross-spawn 7.1.2,** in both lockfiles. ESLint 10.15.0 in the web app, and ESLint 9.39.5,
  execa, `@expo/spawn-async`, `@react-native/debugger-shell` and `foreground-child` in the phone
  app, ask for `^7.0.3` or `^7.0.6`. No other copy, and no 6.x, is in either lockfile.
- **ws 7.5.14 and 8.23.1,** in the phone app. metro, `react-native`,
  `@react-native/dev-middleware` and `react-devtools-core` ask for `^7.5.10` or `^7`; jsdom asks
  for `^8.18.0`. `@expo/cli`'s own copy, already fixed at 8.23.0, takes the same patch.
- **terser 5.51.4,** in the phone app, for `metro-minify-terser`'s `^5.15.0`.

The phone app's top-level glob also moves from 13.0.6 to 13.0.7, which Jest's `^13.0.6` accepts.
13.0.7 fixes `GHSA-3g3m-2fjr-6pw4` for that copy, though not `GHSA-qxr8-q827-836c`.

The `glob` advisory:

- **The fixed version is a major that Jest does not accept.** glob 13.0.7 is required only by
  `@jest/reporters`, `jest-config` and `jest-runtime` 30.5.2, each declaring `^13.0.6`. 13.0.7,
  the last 13.x, is still in the advisory's range: its `dist/commonjs/ignore.js` builds its
  minimatch options without `braceExpandMax`. The first fix is 14.0.6.
- **The flawed code never runs in our tree.** glob builds the flawed matcher only for an `ignore`
  option, or when `includeChildMatches` is `false` (`dist/commonjs/walker.js`, lines 38 to 40).
  Each of the three Jest packages calls `glob.sync(pattern, { windowsPathsNoEscape: true })`, with
  neither:
  - `@jest/reporters`, `build/index.js` line 442, on a coverage threshold's glob;
  - `jest-config`, `build/index.js` line 1879, on a `projects` entry;
  - `jest-runtime`, `build/index.js` line 71, on the paths it suggests for a missing module.

  The only other importer is test-exclude. Its 7.0.2 copies under Jest resolve glob 10.5.0, and
  the top-level 6.0.0 resolves 7.2.3. Both are outside the advisory's range, which starts at
  13.0.5. ajv 6.15.0's own build script, `scripts/compile-dots.js`, also requires the top-level
  glob, with only `cwd`; nothing installed runs it. `@expo/cli` 58.1.21 no longer depends on
  `glob`. These results come from reading the installed packages on 2026-12-01, not from a full
  taint trace.
- **The patterns are ours.** Those calls take paths from the repository's Jest configuration, or
  from the module that is missing. Even with an ignore option, no pattern would come from a network
  request.

The `minimatch` advisory:

- **The fixed version is a major that no consumer accepts.** The top-level 10.2.6 is required by
  `@expo/fingerprint` 0.21.10 (`^10.2.6`), glob 13.0.7, test-exclude 7.0.2 and
  `@typescript-eslint/typescript-estree` (`^10.2.2`). It is not marked dev, because `expo` depends
  on `@expo/fingerprint`. The dev copies of 9.0.9 sit under glob 10.5.0 (`^9.0.4`). The last
  releases on those lines are 10.2.6 (2026-07-27) and 9.0.9 (2026-02-26); the first fix is
  11.0.8. The 3.1.5 copies, under ESLint, two of its plugins and test-exclude 6.0.0, are outside
  the range. The web app has 11.0.9 and 5.1.9, both outside it.
- **No pattern embeds outside text.** No `.js`, `.cjs` or `.mjs` file under the phone app's
  `node_modules` that requires or imports `minimatch` or `glob`, outside those two packages, calls
  `escape()`. The word appears in three of them, only in comments and in ESLint's `escapeRegExp`,
  which comes from `escape-string-regexp`. glob's own `dist/commonjs` never calls it either. The
  patterns come from repository configuration: typescript-estree's settings, `@expo/fingerprint`'s
  ignore paths (`build/utils/Path.js`, line 98, at build time), test-exclude's include and exclude
  lists, and Jest's configuration.
- **Neither package ships.** The phone app's web export, which `just mobile-check` built on
  2026-12-01, contains no file that mentions `minimatch`. [ADR-023] measured the native exports.

`GHSA-3g3m-2fjr-6pw4`, the glob entry [ADR-023] accepted, rests on a caller that is gone. Its
reason names the TypeScript check in `@expo/cli` as the one caller that aborts a walk, and
ADR-023 asks for the caller to be read again when an Expo update changes that check. `@expo/cli`
58.1.21 no longer uses glob, and the top-level glob is now fixed. The copies left are glob 10.5.0,
under test-exclude 7.0.2, which passes `cwd`, `nodir`, `dot`, `posix` and `ignore` but never a
`signal`. Their first fix is 13.0.7, and test-exclude declares `^10.4.1`.

OSV-Scanner also warns that `src/frontend/mobile/osv-scanner.toml` has an unused ignore,
`GHSA-gcqx-w48m-w2h4`. [ADR-095] accepted that deepmerge advisory. GitHub withdrew it on 2026-11-16
because "it does not describe a security vulnerability", so no lockfile matches it any more.

[ADR-023] already weighed overrides for the same tooling, and rejected them.

## Decision

Decided on 1 December 2026. This amends [ADR-023] and [ADR-095].

1. **The `glob` advisory is accepted until 2027-01-31.** A new `[[IgnoredVulns]]` entry,
   `GHSA-qxr8-q827-836c`, goes into `src/frontend/mobile/osv-scanner.toml`, with
   `ignoreUntil = 2027-01-31` and a reason.
2. **The `minimatch` advisory is accepted until 2027-01-31,** as a second new entry,
   `GHSA-c859-jr93-m5j4`, with its own reason.
3. **The reason for `GHSA-3g3m-2fjr-6pw4` is rewritten** to cover only the glob 10.5.0 copies and
   the caller that remains. The acceptance and its date stand. Its trigger is no longer the
   TypeScript check in `@expo/cli`, but a caller that passes glob a `signal`.
4. **The deepmerge entry, `GHSA-gcqx-w48m-w2h4`, is removed.** A withdrawn advisory needs no
   exception, and a stale entry would mislead the next review. [ADR-095]'s zod entry stands.
5. **The lockfiles take every fix their declared ranges allow:** cross-spawn 7.1.2 in both, and
   ws 7.5.14 and 8.23.1, terser 5.51.4 and glob 13.0.7 in the phone app. These need no exception
   and no `package.json` change.

Every entry keeps the date 2027-01-31, so all of them are reviewed together. The phone app's file
now holds five entries: zod, two for minimatch and two for glob.

## Consequences

- **Easy:** `audit` passes again, so a red job means a new problem.
- **Easy:** no tooling runs on a major outside its declared range.
- **Hard:** glob 13.0.7 and 10.5.0, and minimatch 10.2.6 and 9.0.9, stay in the phone app's
  lockfile until Jest, test-exclude, typescript-eslint and Expo accept their next majors.
- **Hard:** the audit fails again from 2027-01-31, on the date itself, unless each entry is fixed,
  justified again or removed.
- **Cost:** two more entries for the team to keep current.
- **Risk:** `IgnoredVulns` filters by advisory ID for the whole lockfile. A new dependency that
  builds a minimatch or glob pattern from outside text, or passes glob 13 an outside `ignore`
  pattern, would pass the audit unseen. Only the reviewer of that change can catch it.
- **Risk:** the call sites above describe Jest 30.5.2, test-exclude 7.0.2 and `@expo/fingerprint`
  0.21.10. A patch could add a call.
- **Risk:** cross-spawn 7.1.x rejects an argument that holds a line break when it runs a batch
  file, and quotes batch-file arguments differently. A tool that passes such an argument on Windows
  would now fail loudly.
- **Risk:** the web app's `tinyexec` 1.3.1, through Vitest, and the copy Vite 8.3.8 bundles carry
  the escaping cross-spawn had before 7.1.0; for example, they special-case `node_modules/.bin`
  and run `cmd.exe` without `/v:off`. No advisory covers them, so the audit cannot flag them.

## Alternatives considered

- **npm `overrides` in the phone app** (`glob@^13: 14.0.7`, `minimatch@>=7.4: 11.0.10`). Rejected
  for two of the reasons [ADR-023] gives against overrides: Jest, test-exclude, typescript-eslint
  and `@expo/fingerprint` would run on majors they do not declare, and the flaws they would remove
  give an attacker nothing here.
- **Pin glob 13.0.4, below the glob advisory's range.** Rejected: `jest-config` declares `^13.0.6`,
  so npm cannot resolve it without an override, and 13.0.4 is still in [ADR-023]'s range for
  `GHSA-3g3m-2fjr-6pw4`.
- **Keep the deepmerge entry until 2027-01-31.** Rejected: it suppresses nothing, OSV-Scanner flags
  it on every run, and its reason no longer holds.
- **Leave `audit` red until upstream moves.** Rejected for the reason [ADR-023] gives: a job that
  is always red stops being read.

## Revisit when

- **Jest accepts glob 14.0.6 or later, test-exclude accepts glob 13.0.7 or later, or every
  consumer accepts minimatch 11.0.8 or later.** Refresh the lockfile and remove the entry it
  clears.
- **Any package in the phone app passes glob 13 an `ignore` option or `includeChildMatches: false`,
  builds a minimatch or glob pattern from outside text, or passes glob a `signal`.** Read the
  caller again; fix at once if its input comes from outside the repository.
- **minimatch or glob reaches a shipped bundle.** Fix at once.
- **An entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove
  it.
- **The phone app's lockfile joins the pnpm workspace** ([ADR-039]), or these entries move to
  another `osv-scanner.toml`. They would then hide the advisories in every lockfile that file
  covers.
- **An advisory is published against tinyexec, or a tinyexec call takes input from outside the
  repository.** Update or replace it at once.
- **GitHub reinstates the deepmerge advisory.** The audit will flag it; review it as a new advisory.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-039]: ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md
[ADR-095]: ADR-095-accept-the-zod-and-deepmerge-advisories-until-2027-01-31.md
