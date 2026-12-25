# ADR-211: The phone app's lint tooling takes zod 4.6.7, and the zod exception goes

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

[ADR-095] accepted `GHSA-mrhx-c7xc-m3w5` (zod before 4.6.6, high) in the phone app until 2027-01-31,
because `@expo/cli` 58.1.17 declared zod `^3.25.76`. Its trigger, a new `@expo/cli` in the lockfile,
has fired:

- **`@expo/cli` 58.1.21 no longer installs zod.** It lists it only among its own development
  dependencies.
- **What still asks for zod accepts the fix.** `eslint-plugin-react-hooks` 7.1.1 and
  `zod-validation-error` 4.0.2, both lint tooling, declare `^3.25.0 || ^4.0.0`.

The fix is therefore inside the declared ranges, and [ADR-016] accepts only what can't be fixed yet.

## Decision

Decided on 2026-12-22. This amends [ADR-095], whose rule stands: any zod our apps use is declared,
and 4.6.6 or later.

1. **The phone app's lockfile takes zod 4.6.7,** the version the web app already uses, through
   `npm update zod --package-lock-only`. No `package.json` and no other version changes.
2. **The zod entry is removed** from `src/frontend/mobile/osv-scanner.toml`. Six entries remain, all
   until 2027-01-31: two for minimatch, two for glob, and one each for parse5 and plist.

## Consequences

- **Easy:** `audit` now fails if a zod older than 4.6.6 enters the phone app, for its forms or
  through a package. The entry would have hidden it.
- **Easy:** one entry fewer to review by 2027-01-31.
- **Risk:** a later package could declare zod 3 again, and `audit` turns red until it is weighed.
- **Risk:** `babel-plugin-react-compiler` 1.0.0 carries zod 4.1.11 inside its own file, an affected
  version that no lockfile scan sees. This was so before. Expo loads it only when
  `experiments.reactCompiler` is on, which it isn't, and it would check only our own compiler
  settings.

## Alternatives considered

- **Keep the entry until the review of 2027-01-31.** Rejected: the fix is in range, and until then the
  entry could hide a flawed zod in the app's forms.
- **Declare zod in the phone app's `package.json`.** Rejected for now: the app doesn't use it, and its
  forms, in Semester B, will declare it ([TS §11][TS-11]).

## Revisit when

- **`audit` reports `GHSA-mrhx-c7xc-m3w5` again.** Find what brought the old zod in, and fix that
  first.
- **`experiments.reactCompiler` is turned on.** Check which zod `babel-plugin-react-compiler` then
  carries.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-095]: ADR-095-accept-the-zod-and-deepmerge-advisories-until-2027-01-31.md
[TS-11]: ../architecture/tech_stack.md#11-phone-app
