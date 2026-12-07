# Frontend

DispatchFlow's two clients, each serving Admins, Dispatchers and Drivers ([ADR-035]). Both talk
only to `src/backend/core`, through `contracts/client-api/v1`.

## Rules

- The phone app stays outside the pnpm workspace until M10 (`mobile/CLAUDE.md`), so the rules on
  `@dispatchflow/*` packages bind the web app and the packages until then.
- `@dispatchflow/api-client` alone talks to the server ([TS §10], ADR-161). `just web-gen`, which
  `just web-setup` and `just web-check` run, writes its `src/generated/` from
  `contracts/client-api/v1`: run it after a contract change, and never commit or edit that folder.
- The client never decides feasibility. Violations come from the server's validator ([TS §10]).
- An error is translated from its stable `code` through `@dispatchflow/i18n`. No stack trace and no
  bare code reaches a screen ([ADR-043]).
- Build driver screens in the web app; the phone app's are built from Semester B ([TS §11],
  [roadmap §4.1]).
- The server decides what each role may do. The UI hides what a role cannot use, but never
  stands in for the server's check.
- Nothing secret goes into either app: whatever ships to a browser or a phone is public. Neither
  app calls a geocoder; only the core holds the Esri key (ADR-173).
- The driver screens of both apps need no action while the vehicle is moving (NFR-45), and no
  prompt on them hides the route (NFR-139).
- A driver's location reporting stops at a hand-over, when the driver is marked unavailable, and
  1 hour after shift end on a route nobody finished (NFR-30, FR-328); each app's file says what
  else starts and stops it.
- Proof photos are taken inside the app, never from or into the device's gallery (NFR-204).
- Every screen is in Hebrew, right to left, and in English, with strings from i18next (NFR-27,
  [ADR-089]).
- The strings are `@dispatchflow/i18n`'s, one namespace per area: `src/he/<area>.ts` is typed
  against `src/en/<area>.ts` (`tsc`), and `resources.test.ts` fails a gap between them.
- Dates, times and quantities are shown through `@dispatchflow/formatters` ([ADR-088], [TS §10]).
- The client sets `X-App` and `X-App-Version`; a driver's calls add `X-Device-Time` ([ADR-082]).
- Both apps meet WCAG 2.2 AA (NFR-46, [ADR-070]).
- Maps use MapLibre with the Protomaps tiles that Caddy serves, and show the attribution
  OpenStreetMap's licence requires ([ADR-084], [TS §9]).
- Wherever a geocoded location shows, "Powered by Esri" shows too, as text or an image from our
  own host, never loaded from Esri (NFR-289, ADR-173).
- Each app's feature folders, `src/features/<context>`, mirror the bounded contexts ([TS §10],
  [ADR-130]).
- Add a shared package once hand-written code, not generated code, would otherwise be copied
  between the two apps ([ADR-008], restated by [ADR-123]). The pnpm workspace is rooted here
  ([ADR-039]): `pnpm-workspace.yaml` lists `web` and `packages/*`, with one `pnpm-lock.yaml`, and
  each package is `@dispatchflow/*`. A `packages/` folder is a placeholder until the ticket that
  fills it adds its `package.json` ([ADR-130]).
- A TypeScript package ships its source, as `i18n` does: `exports` points at `src/index.ts`, its
  imports carry `.ts`, its `build` is `tsc -b`, and its `eslint.config.js` adds
  `typeChecked(import.meta.dirname, [.ts files outside every tsconfig])` (ADR-161).
- pnpm fails an import a package doesn't declare: declare each in that package's `package.json`.
- Depend on a `@dispatchflow/*` package only as `workspace:*`, added with `pnpm add --workspace`:
  a plain `pnpm add` resolves the name from the public registry. `web/src/test/workspace.test.ts`
  fails when `pnpm-lock.yaml` resolves one from a registry.
- `permissions` in `pnpm-workspace.yaml` holds what each dependency may do; never add
  `allowBuilds`, which it overrides. A dependency with an install script fails the install until
  it has `build: true` or `build: false`. One that asks to install agent skills waits for
  `pnpm approve`: refuse it with `skills: false` ([ADR-143]).
- A relative path in a shared tsconfig resolves against the shared file, so `include` and
  `tsBuildInfoFile` stay in each project's own tsconfig. So does `types`: TypeScript 6 no longer
  loads every installed `@types` package by default, so each project names the ones it uses.
- TypeScript stays at 6.0: typescript-eslint accepts only below 6.1 ([ADR-039], [TS §10]).
- Zod is 4.6.6 or later ([ADR-095]), at the same exact version in every `package.json` that
  declares it.

## Tests

- Unit tests sit next to the code they test, as `*.test.ts` or `*.test.tsx`.
- Query the screen by role, label or text, and assert on what the user sees.
- Browser end-to-end tests for both apps go in `/tests/e2e`, run on the web app and on the phone
  app's web build (NFR-83).

## Format and lint

ESLint and Prettier in both apps. The web app uses ESLint 10 and the phone app ESLint 9, the
version Expo SDK 58 installs ([ADR-039]).

- `@dispatchflow/eslint-config` is for ESLint 10 only: the phone app keeps its own configuration
  until it joins.
- Every package has `format` and `format:check` scripts: `requiredScripts` in
  `pnpm-workspace.yaml` fails `just web-format` and `just web-check` without them ([ADR-141]).
- Prettier's one file is `.prettierrc.json` here, for the web app and every package ([ADR-141]).
  The phone app's copy overrides it there, so keep the two identical until #147 deletes the copy.

[ADR-035]: ../../docs/ADRs/ADR-035-both-apps-serve-every-role.md
[ADR-008]: ../../docs/ADRs/ADR-008-monorepo-layout-under-src.md
[ADR-123]: ../../docs/ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md
[ADR-039]: ../../docs/ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md
[ADR-070]: ../../docs/ADRs/ADR-070-security-and-accessibility-standards.md
[ADR-082]: ../../docs/ADRs/ADR-082-supported-phone-app-versions.md
[ADR-084]: ../../docs/ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md
[ADR-088]: ../../docs/ADRs/ADR-088-israel-local-time-for-every-date-and-schedule.md
[ADR-089]: ../../docs/ADRs/ADR-089-interface-languages.md
[ADR-095]: ../../docs/ADRs/ADR-095-accept-the-zod-and-deepmerge-advisories-until-2027-01-31.md
[ADR-130]: ../../docs/ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-141]: ../../docs/ADRs/ADR-141-prettiers-settings-live-in-one-file-in-src-frontend.md
[ADR-143]: ../../docs/ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md
[roadmap §4.1]: ../../docs/roadmap.md#41-whats-in-what-waits
[ADR-043]: ../../docs/ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[TS §9]: ../../docs/architecture/tech_stack.md#9-routing-and-geodata
[TS §10]: ../../docs/architecture/tech_stack.md#10-web-app
[TS §11]: ../../docs/architecture/tech_stack.md#11-phone-app
