# The checks before a push

The finish skill, `/fix-pr-feedback` and the Git rules in `.claude/CLAUDE.md` follow these steps
([ADR-207]). A push runs the checks of what it changes, never the `check` recipe: CI runs every check
on the pull request, so a component the push left alone is checked there. A commit needs no check of
its own, because the git hooks format, lint and scan what it stages.

## 1. List what the push changes

- A branch already on GitHub: `git diff --name-only origin/<branch>...HEAD`.
- A branch not pushed yet: `git diff --name-only origin/dev...HEAD`.

## 2. Choose the recipes

Take each recipe whose row names one of those files. A folder names every file below it.

| Recipe | Runs when the push changes |
|---|---|
| `core-check` | `src/backend/core/`, `contracts/`, `infra/deploy/postgres/`, `infra/deploy/wiremock/`, `infra/osrm/`, `docs/requirements/requirements.md`, `docs/operations/data-inventory.md` |
| `optimizer-check` | `src/backend/optimizer/`, `contracts/optimization-api/` |
| `research-check` | `src/research/`, `src/backend/optimizer/`, `infra/osrm/`, `infra/deploy/wiremock/mappings/demo-day/`, `src/backend/core/src/test/resources/import/demo-day.csv`, `src/backend/core/src/main/resources/seeded-accounts.properties` |
| `web-check` | `src/frontend/` outside `src/frontend/mobile/`, `contracts/client-api/`, `.editorconfig` |
| `mobile-check` | `src/frontend/mobile/`, `src/frontend/.prettierrc.json`, `.editorconfig` |
| `e2e-check` | `tests/e2e/`; `src/frontend/` outside `src/frontend/mobile/`; `contracts/client-api/`; `.editorconfig` |
| `contracts-check` | `contracts/` |
| `infra-check` | `infra/`; a `Dockerfile`, `Dockerfile.dev` or `.dockerignore`; `src/backend/core/pom.xml`, the core's `application.properties`, `TestcontainersConfiguration.java` and `OsrmTravelTimesIT.java`; `src/frontend/package.json` and `src/frontend/web/vite.config.ts`; the optimizer's `pyproject.toml` and `uv.lock`; `mise.toml`; the `justfile` |
| `audit` | a `pom.xml`, `pyproject.toml`, `uv.lock`, `package.json`, `pnpm-lock.yaml`, `package-lock.json` or `osv-scanner.toml` |
| `secrets` | every push |

These rows name the files each check reads outside its own folder, with two exceptions left to CI:

- `infra-check` ends by building the core's, the optimizer's and the web app's images from their
  source and starting the stack. A change to their code alone doesn't add it.
- CI runs on Linux only, and `toolchain.yml` runs only the checks that need no Docker on Windows and
  macOS. So a `justfile` change also runs each recipe whose lines it changes, and a `mise.toml` or
  `mise.lock` change runs the checks of each component whose tool it moves.

A file that no row names, such as a doc or a file in `.github/` or `.claude/`, adds no recipe: CI
checks it.

## 3. Run them

If a lockfile changed, in step 1's list or in what a merge from `dev` just brought in, run that
component's `just <component>-setup` first (`just web-setup` for `src/frontend/pnpm-lock.yaml`, which
sits above the web app's folder); in a fresh clone or worktree, run `just setup`. `core-check`,
`infra-check` and `audit` need Docker: if `docker info` fails, ask the developer to start Docker, and
stop.

Run `just secrets` on its own first, unless the finish skill's step F has just run it on these same
commits. Then run the other recipes in one command, `just <recipe> <recipe> …`, with a long timeout
or in the background. `just` stops at the first recipe that fails, so the ones after it have not run.
Never push red.

## 4. After a fix for a red check

Commit the fix. Then run again the recipes that failed, those a failure left unrun, and those whose
rows name a file the fix changed (`git diff --name-only <the commit before the fix>..HEAD`), with
`just secrets` first for the new commits. A recipe that passed and that the fix left alone is not run
again: CI runs it on the pull request.

## 5. A red CI job the push didn't cause

A CI job that fails in code the branch didn't touch and passes when it is run again is a flaky test.
File an issue for it, as well as running it again: CI now runs each untouched suite once per push,
so a flaky test shows less often than it did.

[ADR-207]: ../../../docs/ADRs/ADR-207-a-push-runs-the-checks-of-what-it-changes-and-ci-runs-the-rest.md
