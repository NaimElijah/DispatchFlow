# ADR-208: Take Spring Boot 4.1.4 and accept the parse5 and plist advisories until 2027-01-31

- **Status:** Accepted; amended by ADR-241
- **Date:** 2026-12-22

## Context

The `audit` CI job (`just audit`, OSV-Scanner v2.7.0, [ADR-016]) passed on `dev` at `6b2384e4`
(#431) on 2026-12-21 at 18:32 UTC. It failed on PR #427 later the same day, a change that touched
no dependency: the seed stand-ins of #113. Three advisories reached the OSV database between those
runs, so `audit` is red on every branch, `dev` included. [ADR-016] names this as a known risk: a
pull request that touched nothing can fail because a new advisory appeared.

| ID | Package and CVSS | Flaw | Found in |
|---|---|---|---|
| `GHSA-hjgg-fgrg-v37h` (CVE-2026-118028) | `org.apache.tomcat.embed:tomcat-embed-core` 11.0.27; 9.1 critical | An execution-after-redirect in `RewriteValve`: a match on the `[F]`, `[G]` or `[R]` rule flag does not stop rule processing | Core: Tomcat 11.0.27, which Spring Boot 4.1.3 manages |
| `GHSA-wp8c-jm64-5g84` (CVE-2026-133245) | `parse5` 7.3.0; 8.7 (CVSS v4.0) | `Preprocessor#_processSurrogate` throws an uncaught `RangeError` on two consecutive low surrogates (U+DC00 U+DC00), crashing a parse of outside HTML (denial of service) | Phone app: dev-only |
| `GHSA-rwwr-mcmf-whxp` (CVE-2026-124078) | `plist` 3.1.1; 8.7 (CVSS v4.0) | `parseBinary` resolves shared array and dictionary references without memoizing, so a binary plist under 200 bytes exhausts memory (CWE-674) | Phone app: build-only |

The forces differ by package:

- **Tomcat: the fix comes with a Spring Boot patch release.**
  - The advisory's range is 11.0.0-M18 to 11.0.27, fixed in 11.0.29. But 11.0.29 is already
    superseded: [Tomcat 11.0.30][TOMCAT-11], released on 2026-12-08, fixes 18 more advisories, every
    one of which affects 11.0.29. Among them are three on paths the core runs over HTTP/1.1: cubic
    CPU use when normalizing a context path (CVE-2026-137599), a connection leak in
    `AsyncContext.dispatch()` (CVE-2026-137115) and request smuggling through a bare LF
    (CVE-2026-136767).
  - Spring Boot 4.1.4, published on 2026-12-17, manages Tomcat 11.0.30. Read from the core's resolved
    build on 2026-12-22, it also brings Spring Framework 7.0.12, Hibernate 7.4.18 and Spring Data JPA
    4.1.4, with Jakarta Persistence 3.2.0 as before.
  - Boot also exposes Tomcat's version as the `tomcat.version` property, and an earlier commit of
    this pull request set it to 11.0.29. That pins Tomcat below what Boot now manages, and the next
    Boot update would quietly take Tomcat back from 11.0.30 to 11.0.29.
- **parse5: the fix is a major that the phone app's test environment does not reach yet.**
  - parse5 7.3.0 is dev-only. It reaches the phone app's lockfile through `jest-environment-jsdom`
    30.5.2, which declares `jsdom` `^26.1.0`; `jsdom` 26.1.0 declares `parse5` `^7.2.1`.
    (`@types/jsdom` declares `parse5` `^7.0.0` too, for types only.)
  - `jsdom` itself has moved on: the web workspace's `jsdom` 31.3.0 already uses parse5 8.1.1, the
    first fixed version. What holds the phone app back is `jest-environment-jsdom`'s range.
  - Nothing in the shipped JavaScript parses HTML with parse5, and the tests parse their own
    fixtures, not outside input.
- **plist: no copy in the lockfile holds the flawed code.**
  - plist 3.1.1 reaches the lockfile only through `xcode` 4.0.0 and its `simple-plist` 1.3.1, the iOS
    build toolchain that edits the Xcode project at build time, never an app bundle.
  - The advisory's range starts at 0, so OSV-Scanner flags 3.1.1, but the flawed `parseBinary` is
    only in plist 5.0.0, which added it. plist 3.1.1 parses XML plists only, and `simple-plist` reads
    binary plists with `bplist-parser` 0.3.1, never with plist.
  - The only release outside the advisory's range is plist 5.0.1, which `simple-plist` does not
    accept: it declares `plist` `^3.0.5`. (`@expo/plist` 0.10.2 is a separate package and is not
    affected.)

[ADR-171] asks that Tomcat's and Spring's lines that quote a request be read again whenever either
changes version, a patch release included. Read for Tomcat 11.0.30 and Spring Framework 7.0.12,
against the 11.0.27 and 7.0.10 that ADR-171 read:

- **The held lines haven't moved.** Tomcat's cookie parser (`org.apache.tomcat.util.http.parser.Cookie`),
  `Rfc6265CookieProcessor`, `Parameters` and `Http11Processor` are where they were, and the messages
  ADR-171 holds off are unchanged. Spring's `ResourceHandlerUtils` and `PathResourceResolver` are
  still in `web.servlet.resource`, which stays at ERROR.
- **Tomcat's new messages that take a value belong to parts the core doesn't run.** Of the messages
  added to Tomcat's English catalogues since 11.0.27, those that can quote a request come from
  Tomcat's default servlet (an `Accept-Encoding` header), `RewriteValve`, `SSLValve`, HTTP/2 and TLS
  SNI. The core registers none of them: Boot's defaults leave Tomcat's default servlet out, HTTP/2
  and TLS off, and the core adds no valve. `Http11Processor`'s two new messages quote no value.
- **Spring's one new request-quoting text is an exception, not a log line.** Of the string literals
  new in `spring-web` and `spring-webmvc` 7.0.12, only `ForwardedHeaderUtils`' "Failed to parse
  "X-Forwarded-Port: …"" quotes a request value. It is the message of an `IllegalArgumentException`
  the class throws, never logs, and [ADR-170] logs an exception by its type and stack trace, never
  its message. The core registers no `ForwardedHeaderFilter` either. The rest are reactive codecs
  the servlet core doesn't load, or texts with no request value.
- `WebOverTomcatIT` and `DispatchFlowApplicationIT` pass on Boot 4.1.4. As in ADR-171, the read
  covers the lines at INFO or above; the levels it sets still hold off what lies below.

## Decision

Decided on 2026-12-22. This extends [ADR-163] and [ADR-176] in the phone app, and takes the
Tomcat fix in the core through Spring Boot.

1. **The core takes Spring Boot 4.1.4,** as the version of `spring-boot-starter-parent` in
   `src/backend/core/pom.xml`. It manages Tomcat 11.0.30, which fixes `GHSA-hjgg-fgrg-v37h` and the
   18 advisories that affect 11.0.29. No `tomcat.version` override is set, so a later Boot update
   moves Tomcat with it, and no exception is needed.
2. **The parse5 advisory is accepted until 2027-01-31.** A `[[IgnoredVulns]]` entry,
   `GHSA-wp8c-jm64-5g84`, goes into `src/frontend/mobile/osv-scanner.toml`, with
   `ignoreUntil = 2027-01-31` and a reason.
3. **The plist advisory is accepted until 2027-01-31.** A `[[IgnoredVulns]]` entry,
   `GHSA-rwwr-mcmf-whxp`, goes into the same file, with the same date and a reason.

Every entry keeps the date 2027-01-31, so all of them are reviewed together. The phone app's file
now holds eight entries: zod, two for minimatch, three for glob, and one each for parse5 and plist.

## Consequences

- **Easy:** `audit` passes again, so a red job means a new problem.
- **Easy:** the core runs on Tomcat 11.0.30 with nothing pinning it, so the next Boot update can't
  take it back to an older Tomcat.
- **Hard:** parse5 7.3.0 stays in the phone app's lockfile until `jest-environment-jsdom` moves to a
  release whose `jsdom` takes parse5 8.1.1 or later, as the web app's `jsdom` 31.3.0 does.
- **Hard:** plist 3.1.1 stays until `xcode` and `simple-plist` move to releases that take plist
  5.0.1 or later.
- **Hard:** the two phone-app entries fail the audit again from 2027-01-31, unless each is fixed,
  justified again or removed.
- **Cost:** two more entries for the team to keep current, and a Spring Boot patch release, which
  [ADR-171] asks to be read for its Tomcat and Spring lines, as above.
- **Risk:** `IgnoredVulns` filters by advisory ID for the whole lockfile. The parse5 entry would hide
  a parse5 7.x on a path that parses outside input. The plist entry hides no flawed code today; its
  only effect would be to hide a plist 5.0.0 that entered the phone app's lockfile, which would pass
  the audit unseen. Only the reviewer of that lockfile change can catch either.

## Alternatives considered

- **Override Tomcat alone with `tomcat.version` 11.0.29,** as an earlier commit of this pull request
  did. Rejected: 11.0.30 fixes 18 advisories that affect 11.0.29, Boot 4.1.4 already brings it, and
  the override would make the next Boot update take Tomcat back down.
- **Override `tomcat.version` to 11.0.30 on Boot 4.1.3.** Rejected for the same reason: the override
  outlives the Boot version it was written for, and a Boot patch release brings the rest of Boot's
  managed versions with it.
- **npm `overrides` in the phone app** (`parse5: 8.1.1`, `plist: 5.0.1`). Rejected for the reason
  [ADR-023] and [ADR-176] give: `jsdom` 26 and `simple-plist` would run on a major they don't declare,
  to remove a flaw their use never reaches, and for plist, a flaw the installed copy doesn't hold.
- **Leave `audit` red until upstream moves.** Rejected for the reason [ADR-023] gives: a job that
  is always red stops being read, and it would fail every teammate's pull request.
- **Accept the Tomcat advisory too, rather than upgrade.** Rejected: a fix exists, and [ADR-016]
  accepts only what can't be fixed yet. A 9.1 in the server is fixed, not hidden.

## Revisit when

- **A plist 5.0.0 enters the phone app's lockfile.** Take 5.0.1 or later at once: this entry would
  hide it.
- **`jest-environment-jsdom` moves to a release whose `jsdom` takes parse5 8.1.1 or later.** Refresh
  the lockfile and remove the parse5 entry.
- **`xcode` and `simple-plist` move to releases that take plist 5.0.1 or later.** Refresh the
  lockfile and remove the plist entry.
- **parse5 or plist reaches a shipped bundle, or a path that parses outside input.** Fix at once.
- **An entry reaches its `ignoreUntil` date.** Fix it, justify it again with a new date, or remove
  it.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-023]: ADR-023-accept-minimatch-and-glob-advisories.md
[ADR-163]: ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md
[ADR-170]: ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
[ADR-171]: ADR-171-tomcats-and-springs-lines-that-quote-a-request-are-held-off-by-tested-levels.md
[ADR-176]: ADR-176-accept-a-third-glob-advisory-in-the-phone-apps-tooling-and-take-minimatch-11-0-10.md
[TOMCAT-11]: https://tomcat.apache.org/security-11.html
