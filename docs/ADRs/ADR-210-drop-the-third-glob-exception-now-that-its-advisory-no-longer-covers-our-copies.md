# ADR-210: Drop the third glob exception, now that its advisory no longer covers our copies

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

[ADR-176] accepted `GHSA-c6wh-w8c3-cv3g` (CVE-2026-144291, moderate) in the phone app until
2027-01-31. The advisory's range then started at 0, so OSV-Scanner flagged the lockfile's glob 7.2.3,
10.5.0 and 13.0.7, though none holds the flawed code.

On 2026-12-21 GitHub narrowed the range to 14.0.0 up to, but not including, 14.0.6. No glob in our
lockfiles is in it, and `just audit` ([ADR-016]) now reports the entry as an unused ignore.

An unused entry isn't harmless. An ignore works by advisory ID, so the only thing this one can still
do is hide a glob that really has the flaw.

## Decision

Decided on 2026-12-22. This amends [ADR-176], whose minimatch update stands.

**The `GHSA-c6wh-w8c3-cv3g` entry is removed** from `src/frontend/mobile/osv-scanner.toml`. No
lockfile changes. Seven entries remain, all until 2027-01-31: zod, two for minimatch, two for glob,
and one each for parse5 and plist.

## Consequences

- **Easy:** `audit` fails if a glob 14.0.0 to 14.0.5 enters a lockfile, instead of hiding it.
- **Easy:** one entry fewer to review by 2027-01-31.
- **Risk:** if GitHub widens the range again, `audit` turns red until the entry returns or glob moves.

## Alternatives considered

- **Leave the entry until the review of 2027-01-31.** Rejected: until then it could only hide a flawed
  glob, which its own reason said must be fixed at once.

## Revisit when

- **`audit` reports `GHSA-c6wh-w8c3-cv3g` again.** Take glob 14.0.6 or later if a flawed copy entered.
  If the range widened, weigh [ADR-176]'s reasons again.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-176]: ADR-176-accept-a-third-glob-advisory-in-the-phone-apps-tooling-and-take-minimatch-11-0-10.md
