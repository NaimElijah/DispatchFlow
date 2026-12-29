# Browser tests

Playwright, in Chromium: what only a real browser can show. A package of its own, on npm, outside the
frontend's pnpm workspace.

## Rules

- Each suite is a folder and a Playwright project in `playwright.config.ts`, and a recipe runs its
  project by name. `just e2e-check` runs `map`, which needs no stack. One that needs a running stack,
  such as #259's demo, never goes into `e2e-check`, which `just check` runs.
- The `map` suite uses no network and no core: `openMap` answers every call and refuses other
  origins, and the preview server's proxies point at a dead port. Give a page's calls their answers in
  its `answers`.
- The policy is written out in `map-under-csp.spec.ts` and in the web app's `vite.config.ts`, and a
  test compares them. Changing it takes an ADR that amends ADR-069 ([ADR-232]).
- `await` every `expect` on a page or a locator: no linter here catches a forgotten one, and the test
  then passes without checking.
- Wait with web-first assertions or `expect.poll`, never a fixed time.
- Test the production build, never the dev server, which injects styles and scripts the policy refuses.
- `map/fixtures/README.md` says how the map tile is made: change the file and its hash together.

## Commands

Run `just` recipes from the repository root, and `npx` from this folder through `mise exec --`.

| Command                                                                | What it does                                                         |
| ---------------------------------------------------------------------- | -------------------------------------------------------------------- |
| `just e2e-setup`                                                       | Playwright, and the headless Chromium its version names              |
| `just e2e-check`                                                       | Prettier and `tsc`, then the web app's build, then the `map` project |
| `mise exec -- npx playwright test --project=map -g <name>`             | One test, on the last build                                          |
| `mise exec -- npx playwright show-trace test-results/<test>/trace.zip` | What a failed test saw                                               |

[ADR-232]: ../../docs/ADRs/ADR-232-the-map-worker-loads-from-our-own-origin.md
