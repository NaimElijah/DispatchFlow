# ADR-208: Take Tomcat 11.0.29 and accept the parse5 and plist advisories until 2027-01-31

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The `audit` CI job (`just audit`, OSV-Scanner v2.7.0, [ADR-016]) passed on `dev` at `6b2384e4`
(#431) on 2026-12-21 at 18:32 UTC. It failed on PR #427 later the same day, a change that touches
no dependency: the seed stand-ins of #113. Three advisories reached the OSV database between those
runs, so `audit` is red on every branch, `dev` included. [ADR-016] names this as a known risk: a
pull request that touched nothing can fail because a new advisory appeared.

The three advisories:

| ID | Package and CVSS | Flaw | Found in |
|---|---|---|---|
| `GHSA-hjgg-fgrg-v37h` (CVE-2026-118028) | `org.apache.tomcat.embed:tomcat-embed-core` 11.0.27; 9.1 critical | An execution-after-redirect in `RewriteValve`: a match on the `[F]`, `[G]` or `[R]` rule flag does not stop rule processing | Core: `src/backend/core/pom.xml` |
| `GHSA-wp8c-jm64-5g84` (CVE-2026-133245) | `parse5` 7.3.0; 8.7 (CVSS v4.0) | `Preprocessor#_processSurrogate` throws an uncaught `RangeError` on two consecutive low surrogates (U+DC00 U+DC00), crashing a parse of outside HTML (denial of service) | Phone app: dev-only |
| `GHSA-rwwr-mcmf-whxp` (CVE-2026-124078) | `plist` 3.1.1; 8.7 (CVSS v4.0) | `parseBinary` resolves shared array and dictionary references without memoizing, so a binary plist under 200 bytes exhausts memory (CWE-674) | Phone app: build-only |

The forces differ by package:

- **Tomcat has an in-range fix.** Spring Boot 4.1.3 manages `tomcat-embed-core` 11.0.27; the
  advisory's range is 11.0.0-M18 to 11.0.27, fixed in 11.0.29. Boot exposes the embedded Tomcat's
  version as the `tomcat.version` property, so one property moves `tomcat-embed-core` and every
  sibling together, with no change to a dependency's coordinates. The core does not use
  `RewriteValve`, but the audit flags the dependency, not its use, and [ADR-016] accepts only what
  can't be fixed yet.
- **parse5's fix is a major its parent does not accept.** parse5 7.3.0 is dev-only, through
  `jsdom` and `@types/jsdom` (the test DOM), never an app bundle. The first fixed version is 8.1.1;
  `jsdom` declares `parse5` `^7.2.1`, so 8.x is out of its range. Nothing in the shipped JavaScript
  parses HTML with parse5, and the tests parse their own fixtures, not outside input.
- **plist's fix is a major its parent does not accept.** plist 3.1.1 reaches the lockfile only
  through `xcode` 4.0.0 and its `simple-plist` 1.3.1, the iOS build toolchain that rewrites the
  `.xcodeproj` and `Info.plist` at build time. The first fixed version is 5.0.1; `simple-plist`
  declares `plist` `^3.0.5`, so 5.x is out of its range. The build parses the repository's own
  plists, not outside input, and plist reaches no app bundle. (`@expo/plist` 0.10.2 is a separate
  package and is not affected.)

## Decision

Decided on 2026-12-21. This extends [ADR-163] and [ADR-176] in the phone app, and takes the
in-range Tomcat fix in the core.

1. **The core takes Tomcat 11.0.29,** by setting `<tomcat.version>11.0.29</tomcat.version>` in
   `src/backend/core/pom.xml`, Spring Boot's own property. No dependency's coordinates change, and
   no exception is needed. The override is dropped once Boot's BOM reaches 11.0.29 or later.
2. **The parse5 advisory is accepted until 2027-01-31.** A `[[IgnoredVulns]]` entry,
   `GHSA-wp8c-jm64-5g84`, goes into `src/frontend/mobile/osv-scanner.toml`, with
   `ignoreUntil = 2027-01-31` and a reason.
3. **The plist advisory is accepted until 2027-01-31.** A `[[IgnoredVulns]]` entry,
   `GHSA-rwwr-mcmf-whxp`, goes into the same file, with the same date and a reason.

Every entry keeps the date 2027-01-31, so all of them are reviewed together. The phone app's file
now holds eight entries: zod, two for minimatch, three for glob, and one each for parse5 and plist.

## Consequences

- **Easy:** `audit` passes again, so a red job means a new problem.
- **Easy:** the core's embedded Tomcat is on the fixed patch, with no code change.
- **Hard:** parse5 7.3.0 stays in the phone app's lockfile until `jsdom` takes parse5 8.1.1 or
  later, and plist 3.1.1 until `xcode` and `simple-plist` take plist 5.0.1 or later.
- **Hard:** the two phone-app entries fail the audit again from 2027-01-31, unless each is fixed,
  justified again or removed.
- **Cost:** two more entries for the team to keep current, and one Tomcat override to drop when
  Boot's BOM catches up.
- **Risk:** `IgnoredVulns` filters by advisory ID for the whole lockfile. Each entry hides no
  flawed code the app ships today; its only effect would be to hide a vulnerable parse5 or plist
  that entered a shipped path, which only the reviewer of that lockfile change can catch. Each
  reason says the app must declare and fix any such copy.

## Alternatives considered

- **npm `overrides` in the phone app** (`parse5: 8.1.1`, `plist: 5.0.1`). Rejected for the reason
  [ADR-023] and [ADR-176] give: jsdom and simple-plist would run on a major they do not declare, to
  remove a flaw their use never reaches.
- **Leave `audit` red until upstream moves.** Rejected for the reason [ADR-023] gives: a job that
  is always red stops being read, and it would fail every teammate's pull request.
- **Accept the Tomcat advisory too, rather than upgrade.** Rejected: an in-range fix exists, and
  [ADR-016] accepts only what can't be fixed yet. A 9.1 in the server is fixed, not hidden.

## Revisit when

- **`jsdom` takes parse5 8.1.1 or later, or `xcode` and `simple-plist` take plist 5.0.1 or later.**
  Refresh the lockfile and remove the entry.
- **parse5 or plist reaches a shipped bundle.** Fix at once: the entry would hide it.
- **Spring Boot's BOM reaches Tomcat 11.0.29 or later.** Drop the `tomcat.version` override.
- **An entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove
  it.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-163]: ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md
[ADR-176]: ADR-176-accept-a-third-glob-advisory-in-the-phone-apps-tooling-and-take-minimatch-11-0-10.md
