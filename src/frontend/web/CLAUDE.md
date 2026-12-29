# Web app

The web app for admins, dispatchers and drivers ([ADR-035]). Drivers work in it online only.
React 19, TypeScript 6.0, Vite 8, pnpm; TanStack Router and Query, Mantine 9, i18next.

## Layout

- `src/routes/` is the shell; `src/features/<context>/` holds an area's pages and its `routes.ts`;
  `src/components/` holds the UI no area owns, the forms' in `form/` and the map's in `map/`; and
  `src/lib/` holds the code no layer owns.

## Rules

- **Routes** ([ADR-143]). An area declares its routes in its own `routes.ts`, exports them as
  `<area>Routes = [...] as const`, and a new area adds its list to `src/routeTree.ts`:
  `createRoute({ getParentRoute: () => shellRoute, path: 'fleet/depots', component: DepotsPage })`.
  A route file is `.ts`, with no JSX. A page reaches its route by ID,
  `getRouteApi('/_shell/plans/$date')`, never by importing the route, which imports the page.
- A path parameter is checked in `params.parse`, which returns `false` for a bad value, so the
  address shows the not-found page, as `/plans/$date` does. A loader that finds its subject
  missing throws `notFound()`; a page that does so while rendering sets
  `notFoundComponent: NotFoundPage` on its route, or the shell is lost ([ADR-144]).
- Imports point from `src/` to `features/`, `routes/`, `components/` and `lib/`, never back; no
  feature imports another; only tests import `src/test/` (`eslint.config.js`, pinned by
  `src/test/lint/importDirection.test.ts`; `import()` is not checked). What two features need goes in
  `lib/`, `components/` or a package ([ADR-144]).
- **Sign-in** stands outside the shell: parent its route on `rootRoute` and list it beside
  `shellRoute` in `routeTree.ts`, keep the session in `lib/`, reaching routes through the router
  context, and guard every page in `shellRoute`'s `beforeLoad` ([ADR-144]).
- The app calls the core on its own origin, through `vite.config.ts`'s `/api/` proxy. Never turn on
  `changeOrigin`, rewrite `Host` or `Sec-Fetch-Site`, or turn `server.cors` back on: the stand-in
  signs in only what the browser sent (ADR-148). `just infra-check` proves all three (ADR-151, ADR-152).
- The map loads its tiles, fonts and sprites from `/map/` on the app's own origin, which the same
  proxy sends to the tiles service; `just data` builds them. Draw every map with `BaseMap` (ESLint).
- Writing HTML into the page fails ESLint, `dangerouslySetInnerHTML` and `innerHTML` included:
  translations are not HTML-escaped. Render text as text, or markup through `Trans`.
- **No `<style>` element** (`setup.ts` fails the test that adds one; ADR-069's policy refuses it):
  no `AppShell`, `Grid`, `SimpleGrid` or responsive style props; use a CSS module. A theme change
  is a CSS variable in `src/styles/theme.css`: `createTheme` reaches no CSS ([ADR-143], ADR-216).
- A page title, path or search parameter carries IDs and dates only, never personal data: the
  browser keeps them in its history, which sign-out cannot clear ([ADR-076]).
- **Text on screen** comes through `useTranslation('<namespace>')`, never as a literal, and a page
  names its browser tab with `usePageTitle`.
- **Language.** Only the top bar's switch changes it, and it is kept under `dispatchflow.language`,
  the one key the app writes to browser storage, until FR-124 keeps it on the account ([ADR-143]).
- Mixed-direction text sits in `<bdi>` (NFR-136), and fonts come through Fontsource ([TS §10]).
- Lay it out for a desktop screen, except the driver screens, which must also work in a phone's
  browser (NFR-15, NFR-219).
- While a route is in progress and the page is open and visible, report the driver's location every
  30 seconds; a hidden page reports nothing (FR-243, [TS §10]). Learn of route changes from the
  event stream (FR-347, [ADR-026]), and take proof photos from the camera stream inside the page,
  never through a file picker (NFR-222).
- A call goes through `lib/coreClient.ts`'s `coreClient`, with its path written as the contract's
  literal, and reads its answer with `answerOf` (ADR-154, ADR-161, ADR-162). ESLint refuses every
  other way to the server, `fetchFromCore` included (`src/test/lint/fetchGlobal.test.ts`). The event
  stream needs plain `fetch` and eventsource-parser, since `EventSource` cannot send an
  `Authorization` header ([TS §10]); only `lib/coreCalls.ts` may call `fetch`.
- ESLint keeps Day.js in `DatesLanguage.tsx` and takes Zod from `@dispatchflow/schemas` only.
- Server data lives only in TanStack Query's in-memory cache, never persisted; drop it on a refused
  refresh or an ended session (NFR-269). Sign-out's answer will send `Clear-Site-Data` and delete
  the refresh cookie, which is HttpOnly, so the app never reads it (NFR-233, [ADR-076]).

## Tests

- Vitest, Testing Library and MSW, in jsdom and New York's zone (`vite.config.ts`) ([TS §10]).
- Open the whole app with `renderApp({ path, now })`, or one component in its providers with
  `renderComponent(ui, { language })`, both in `src/test/`, and query with `findBy…`: the router
  renders asynchronously. `setup.ts` resets storage and notifications, and stubs what jsdom lacks.
- A request no handler answers, asset-like paths included, fails with a network error, and the
  test that sent it fails, one sent on unmount included (`endTest` in `server.ts`, called by
  `setup.ts`). Happy paths go in `handlers.ts`; a test overrides an answer with `server.use()`,
  and nothing else calls `setupServer`. Import `http` and `HttpResponse` from `msw/http`.
- jsdom runs no CSS transition, so an opening select's list or calendar stays out of the
  accessibility tree in tests: query its options and days by their text or label.
- A lint test at a path no file has lints through `src/test/lint/lintAs.ts`: typed ESLint can't read it.
- Tests see `react-map-gl/maplibre` as `src/test/mapLibreStub.tsx`, and its hook as `useMapStub.ts`:
  add a stand-in there for each export you import. Never call `setRTLTextPlugin` (ADR-189).
- What only a real browser shows, such as the map drawn under the policy, is tested in `/tests/e2e`.
  A changed policy changes there too: `just e2e-check` compares the two (ADR-232).
- Vitest globals are off: import every Vitest API you use from `vitest`, as `App.test.tsx` does.

## Commands

Run `just` recipes from the repository root, and `pnpm` from this folder through `mise exec --`,
so the pinned Node and pnpm run.

| Command                                              | What it does                                                                       |
| ---------------------------------------------------- | ---------------------------------------------------------------------------------- |
| `just web-check`                                     | The client's types, then ESLint, Prettier check, Vitest, `tsc -b` and `vite build` |
| `just web-format`                                    | Prettier                                                                           |
| `just web-run`                                       | Vite dev server, which sends no Content Security Policy                            |
| `pnpm run build && pnpm run preview`                 | The production build under ADR-069's policy as ADR-232 amends it, on `:4173`       |
| `mise exec -- pnpm exec vitest run src/App.test.tsx` | One test file                                                                      |

`web-check` and `web-format` run each script in this app and in every shared package that has it.

[ADR-026]: ../../../docs/ADRs/ADR-026-server-sent-events-and-push-for-live-updates.md
[ADR-035]: ../../../docs/ADRs/ADR-035-both-apps-serve-every-role.md
[ADR-076]: ../../../docs/ADRs/ADR-076-admin-and-dispatcher-data-stays-in-memory-on-devices.md
[ADR-143]: ../../../docs/ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md
[ADR-144]: ../../../docs/ADRs/ADR-144-the-web-apps-features-stay-apart-and-its-lower-folders-never-import-upward.md
[TS §10]: ../../../docs/architecture/tech_stack.md#10-web-app
