# ADR-182: mise installs every toolchain, git hooks check each commit, and CI scans for secrets

- **Status:** Accepted; amended by ADR-183 and ADR-206
- **Date:** 2026-12-09

## Context

[ADR-038] decided that one root `mise.toml` pins every toolchain, replacing `.java-version`,
`.python-version` and `.nvmrc`. It left three things open: the Node.js major, the exact versions,
and how CI installs from the file. [TS §5][TS-5] adds lefthook git hooks and commitlint, and
[ADR-072] adds Gitleaks over the full history from the Alpha ([NFR-103], [NFR-105]). None of it was
built (#147):

- Each laptop installed its JDK, Node.js, uv, pnpm and just by hand, from the README. CI installed
  them through four setup actions and `uvx --from rust-just`, so a laptop and CI could differ.
- On Windows, a JDK, Node.js or Python installed for every user sits on the system `Path`, which
  Windows puts before the user's. On this laptop a plain shell found Amazon Corretto 21, Node.js 24
  and Python 3.11, and the core needs Java 25. A CI runner sets `JAVA_HOME` to its own JDK.
- Nothing checked a commit before it was pushed, and CI checked neither commit messages nor pull
  request titles. A squash merge makes the title `dev`'s commit.
- No secret scan ran. [ADR-122] skipped an agent review in the finish skill and kept its own reading
  of the commits for secrets until a scanner runs before the push.
- [TS §22][TS-22] still listed ADR-038's Node.js major and [ADR-039]'s ESLint pins as deferred.
  `eslint-plugin-jsx-a11y`, which [TS §10][TS-10] names, accepts ESLint 9 at most (6.10.2 declares
  `^3 || … || ^9`), and the web app runs ESLint 10. ADR-039's deferred Renovate pins, TypeScript's
  major and Expo's fixed versions, are [ADR-046]'s skipped versions.
- The phone app kept a copy of `src/frontend/.prettierrc.json` until this issue deleted it
  ([ADR-141]).
- [ADR-152]'s stack check compared `Dockerfile.dev`'s Node.js major with `.nvmrc`, and its revisit
  trigger moves the check to `mise.toml` when mise replaces `.nvmrc`.
- The tools this adopts are MIT-licensed and active, read on 9 December 2026: mise and
  `jdx/mise-action`, led by jdx (six mise releases from 1 to 7 December); lefthook, from Evil
  Martians (four releases from 26 November to 7 December); commitlint (four npm maintainers; it
  publishes without provenance); `eslint-plugin-jsx-a11y-x` (eslint-community, five 0.x releases,
  one npm maintainer, published with provenance); Gitleaks (feature-complete, security fixes only).
  [TS §21][TS-21] lists their versions.

## Decision

Decided on 2026-12-09.

1. **`mise.toml` pins every toolchain, exactly, and `mise.lock` records each download's checksum**
   for linux-x64, macos-arm64, macos-x64 and windows-x64:
   - Temurin `25.0.5.1+2.0.LTS`, Node.js 26.14.0, Python 3.14.10, uv 0.12.7, just 1.59.0, pnpm
     12.23.0, lefthook 2.3.1 and Gitleaks 8.30.1.
   - Terraform joins once `infra/terraform/` holds a file.
   - The file holds `min_version` and `[tools]` only, so mise 2026.12.0 asked no one to trust it.
     That is no security boundary: `mise install` and `mise exec` trust the file they run.
   - `mise.local.toml` and `lefthook-local.*`, a developer's own overrides, are ignored.
   - Each hand-picked pin was the newest release at least three days old ([ADR-046]'s release age).
2. **Node.js 26**, the current LTS line (`lts: "Lithium"` in nodejs.org's release index). This
   settles ADR-038's open major, and its revisit trigger, Expo's support of Node.js 26, has fired:
   expo 58.0.26 declares `engines` `^22.13.0 || ^24.3.0 || ^26.0.0 || >=27.0.0`, and vite 8.3.8
   `^20.19.0 || >=22.12.0`. `Dockerfile.dev` moves to `node:26-slim` and `@types/node` to 26.6.11.
3. **Every `just` recipe runs through `mise exec`.** The justfile's `shell` and `windows-shell` put
   mise.toml's tools on `PATH` and set `JAVA_HOME` to its Java.
   - **`MISE_ACTIVATE_AGGRESSIVE=1`**, which the justfile exports. Without it, `mise exec` keeps
     every `PATH` entry that comes before mise's shims folder ahead of its tools. On this laptop a
     recipe then ran Node.js 24, Python 3.11 and Corretto 21 from the system `Path`; with it,
     Node.js 26.14.0, Python 3.14.10 and Temurin 25.
   - **`MISE_LOCKED=1`**, also exported: a version that `mise.lock` lacks fails, rather than being
     downloaded with no checksum.
   - uv runs on mise's Python only (`UV_PYTHON_PREFERENCE=only-system`,
     `UV_PYTHON_DOWNLOADS=never`).
   - Windows takes `%LOCALAPPDATA%\mise\shims` on the user `Path`. PowerShell 7 can also take
     activation. Windows PowerShell 5.1 can't follow a `cd` with it, so it keeps to the shims.
   - macOS takes activation in the shell profile.
   - A command run outside `just`, such as one test through `mvnw`, takes `mise exec --` too; the
     component `CLAUDE.md` files and the team agents say so.
4. **CI installs from the same files through `jdx/mise-action`**, pinned to v5.5.0's commit, with
   mise 2026.12.3:
   - The action checks the mise it downloads against the release's signed checksums. With
     `mise.lock` present, it installs with `--locked`.
   - Each job names in `install_args` every tool its recipe calls. With
     `MISE_EXEC_AUTO_INSTALL=false` a tool left out isn't installed, and the runner's own copy, if
     it has one, runs silently in its place.
   - `actions/cache` (v6.1.0, pinned by commit) keeps Maven's, pnpm's, npm's and uv's downloads.
     These replace `setup-java`, `setup-node`, `setup-uv`, `pnpm/action-setup` and `UV_VERSION`.
   - The `secrets` job's mise skips the action's cache, so its Gitleaks is downloaded and checked
     against `mise.lock` on every run, never restored from what an earlier run wrote.
5. **Dependabot can't read `mise.toml`, so a pin there moves by hand.** It moves with its copies:
   - Node.js's major with `Dockerfile.dev` and `@types/node`;
   - pnpm with `packageManager` in `src/frontend/package.json`;
   - uv with the optimizer's `uv` image and the `uv-build` ignore.

   `just infra-check` fails when the first copy of each differs (`check_dev_stack.py`). That
   extends ADR-152's Node.js check, so it lives in the same checker, the one recipe that compares
   pins across files. `@types/node`'s major and the workspace root's Prettier and ESLint (decision
   7) aren't checked: Dependabot ignores `@types/node`'s majors ([ADR-021]) and bumps the root's
   pair with its packages' in one grouped pull request.
6. **Renovate's rules for these files** are written here for [ADR-046], not adopted before its
   milestone ([TS §1][TS-1], rule 3):
   - its mise manager updates `mise.toml`, and `mise.lock` is regenerated in the same pull request;
   - each pin is grouped with its copies from decision 5;
   - the 3-day minimum release age covers mise's tools as well.
7. **lefthook runs the git hooks**, installed by `just setup` (`just hooks-setup`).
   - **Before a commit:**
     - Gitleaks scans the staged changes (`--pre-commit --staged`).
     - Each formatter fixes the staged files, and the fix is staged again (`stage_fixed`):
       Spotless for the core, `ruff format` for each Python project, and Prettier for both apps
       and the packages.
     - Each linter only checks the staged files, since a lint fix can change behaviour:
       `ruff check`, and ESLint.
   - The pnpm workspace's root holds the Prettier and ESLint its packages pin, at the same exact
     versions, so the hook runs them once over the staged files. Prettier reads the one
     `.prettierrc.json` ([ADR-141]), and ESLint 10 reads the `eslint.config.js` of each file's own
     package. The phone app runs its own, through `npx`.
   - lefthook sets aside the unstaged changes of a file that is also partly staged, so each tool
     reads what is committed. Spotless formats the whole core, and a Java file with no staged
     change may be reformatted in place, but only the staged files are staged again.
   - **On the commit message:** commitlint, through `just commit-message-check`.
   - Each job's environment holds decision 3's two mise settings, and every tool runs through
     `mise exec`.
   - `assert_lefthook_installed` makes a hook that can't find lefthook fail rather than skip.
8. **commitlint 21.3.0 and `@commitlint/config-conventional` 21.3.0** are exact development
   dependencies of `src/frontend`'s workspace root, beside its Prettier and ESLint.
   - `commitlint.config.mjs` holds the first line under 72 characters, at most 71, as both
     `CLAUDE.md` files state it. It sets no limit on body or footer lines, where the why needs room.
   - **`just commit-message-check <file>`** runs it on a message in a file. It skips pnpm's check
     that the workspace's packages are current (`verifyDepsBeforeRun`), so the message of a merge
     that changes them is still checked rather than refused.
   - **`pr-title.yml`** runs that recipe on each pull request's title. It is a workflow of its own,
     so editing a title reruns only that check. The title reaches the shell through `env`, and the
     recipe reads it from a file.
   - It covers pull requests into `main` too. Those merge with a merge commit, and their titles
     already take the form (`chore(release): merge dev into main`).
   - Dependabot's pull requests are skipped, since their titles run past the limit, and are
     reworded when merged.
   - The repository takes a squash commit's message from the title. The check is required.
   - `just check` can't run it, as it has no title to check: this amends [ADR-009]'s "`just check`
     runs everything CI runs" by that one check. The `commit-msg` hook is its local counterpart.
9. **Gitleaks 8.30.1, as [ADR-072] decided.**
   - **Each pushed branch's whole history in CI.** A `secrets` job runs `just secrets` over a
     checkout with `fetch-depth: 0`. The recipe scans `--full-history HEAD`, not every ref, so one
     branch's finding fails only its own checks. Every branch is scanned on its own pushes.
   - **`just check` runs `just secrets` too**, so a push by hand meets the scan before CI does.
   - **The staged changes in the hook** (decision 7).
   - **An inline `gitleaks:allow` counts for nothing** (`--ignore-gitleaks-allow`), so an accepted
     finding always has its reason in `.gitleaks.toml`.
   - **`.gitleaks.toml`** extends the default rules. A finding accepted as no secret gets an
     allowlist as narrow as its rule, files and line shape, and a reason.
     - The first run over 179 commits found 16 matches, all of one form: the core's tests name
       their UUIDs by a 64-bit hex prefix in a constant named `KEY_PREFIX`, which the generic API
       key rule took for a key. That line's shape, in the core's tests only, is the one allowlist.
       No real secret was found, so nothing was rotated.
   - **A real secret is rotated first** ([NFR-105]). History is never rewritten, so its finding's
     fingerprint then goes into a committed `.gitleaksignore`, with the date it was rotated and its
     issue, and the required check passes again.
   - CI prints each finding redacted. Redaction hides only the finding's own match, so
     `.gitleaks.toml` takes no composite rule, whose parts would print in full.
   - Gitleaks is feature-complete and gets security fixes only. Betterleaks, its author's
     successor, is weighed again once its version 2 is stable.
10. **The finish skill runs `just secrets` before the push**, and a finding stops it. This fires
    [ADR-122]'s revisit trigger, "a `just` recipe this skill calls", and extends ADR-122: the skill
    keeps its own reading of each commit too, because Gitleaks finds only what its rules match.
11. **jsx-a11y comes from its eslint-community fork, `eslint-plugin-jsx-a11y-x` 0.2.1**, whose
    `configs.recommended` (33 rules, named `jsx-a11y-x/…`) joins `@dispatchflow/eslint-config`'s
    `reactVite`. It accepts ESLint 9 and 10.
    - The web app's code passed it unchanged.
    - Both ESLint majors stay: 10 in the workspace, and 9, the version Expo SDK 58 installs, in the
      phone app ([ADR-039]). `@dispatchflow/eslint-config` serves ESLint 10 only, and the phone app
      keeps its own configuration until it joins the workspace.
12. **One Prettier file.** The phone app's copy of `.prettierrc.json` is deleted, and
    `src/frontend/.prettierrc.json` covers both apps ([ADR-141]).
13. **`toolchain.yml` runs a laptop's setup on Windows and macOS**:
    - on `windows-2025` and `macos-15`, when `mise.toml`, `mise.lock`, `lefthook.yml`, the
      justfile or the workflow changes;
    - it runs `lefthook validate`, `just setup` (which includes the core's Maven setup through
      `mvnw.cmd` on Windows), and every check that needs no Docker: the optimizer's, research's,
      both apps' and the contracts';
    - it commits with a Conventional Commit, which must pass, then with another message, which the
      installed `commit-msg` hook must refuse.

    It is not a required check: a runner image's own change can fail it.
14. **[ADR-034]'s list grows.** The team skills ask before merging a `dev` change to the files that
    decide what runs on a developer's machine at every commit, whatever their name or folder:
    - mise's (`mise.toml`, `mise.*.toml`, `.mise.toml`, `mise.lock`, `mise/` and `.mise/` folders,
      `.tool-versions`);
    - lefthook's (any file whose name holds `lefthook`, and `.lefthook/`);
    - commitlint's (`src/frontend/*commitlint*`, `src/frontend/.commitlintrc*`);
    - Gitleaks' (`.gitleaks.toml`, `.gitleaksignore`).
15. **The required checks grow from eight to ten**, with `secrets` and `pr-title`, in the branch
    ruleset ([ADR-135]). [ADR-015]'s one CI workflow becomes three: `ci.yml`, `pr-title.yml` and
    `toolchain.yml`. ADR-015's rules, no path filter and a run on every push and pull request,
    hold for every required check; `toolchain.yml`, which is not required, filters by path.

## Consequences

- **Easy:**
  - One file says which version of every tool each laptop and every CI job runs, and a download
    that doesn't match its checksum fails.
  - A badly formatted file is fixed before it is committed.
  - A lint error, a secret or a message that isn't a Conventional Commit stops the commit, and
    doesn't wait for CI.
  - A secret pushed on any branch fails that branch's required check.
- **Hard:**
  - A tool bump in `mise.toml` is a hand edit, plus `mise lock`, until Renovate arrives. Its copies
    follow, and `just infra-check` names the ones it holds.
  - A Windows laptop needs mise's shims on its `Path`. An IDE needs `mise where java` and
    `mise where node` as its JDK and Node.js.
  - The `commit-msg` hook needs `src/frontend`'s packages installed: in a new clone or worktree,
    `just setup` (or `just web-setup`) comes before the first commit, a backend-only one included.
  - A rotated secret's fingerprint must be added to `.gitleaksignore` before the branch's checks
    pass again.
- **Cost:**
  - A commit with Java runs Spotless over the whole core. A commit with TypeScript took about 4
    seconds of hooks on this laptop.
  - CI's jobs download their tools from mise's sources on a cold cache, and the `secrets` job on
    every run.
  - `toolchain.yml` uses Windows and macOS runner minutes, which are free on a public repository.
- **Risk:**
  - `git commit --no-verify` skips the hooks. CI still checks formatting, lint and secrets, and
    `pr-title` checks the title, which is the only message that reaches `dev`.
  - Gitleaks misses a secret in a form no rule matches ([ADR-072]).
  - On a branch, a commit's message isn't checked in CI: only its pull request's title is.
  - The hooks run the checked-out branch's own settings, so a commit on a fork's branch runs that
    fork's code; the README says to commit there with `LEFTHOOK=0`.

## Alternatives considered

- **Keep the three version files and the four setup actions.** Rejected: [ADR-038] replaced them.
  They pin no checksum, and they leave just, pnpm, lefthook and Gitleaks to each laptop.
- **Install mise in CI with its install script, and run `mise install`.** Rejected: mise-action
  verifies the mise binary against its signed checksums and caches the tools. A piped script
  verifies nothing.
- **Rely on activation alone, without `mise exec` in the justfile.** Rejected:
  - Windows' system `Path` still wins in a plain shell.
  - Windows PowerShell 5.1 can't follow a `cd` with activation.
  - A runner's `JAVA_HOME` still points at its own JDK.
- **Set `activate_aggressive` and `locked` in `mise.toml`'s `[settings]`.** Rejected: settings
  would make `mise.toml` more than a list of versions, and the two environment variables reach
  every place mise runs for this repository's commands, `just`, the hooks and CI.
- **Let the hook only check formatting, and refuse the commit.** Rejected: fixing and re-staging
  saves a round trip, and CI still holds the result. Linters only check, since their fixes can
  change behaviour.
- **Spotless on the staged files alone, through `-DspotlessFiles`.** Rejected: the pattern
  matches absolute paths, which differ in form between Windows and the other systems. Only the
  staged files are staged again, so the whole-core run commits nothing else.
- **Each changed pnpm package's own `format` and `lint` scripts (`pnpm --filter "[HEAD]"`).**
  Rejected after a trial: the filter also selected the workspace's root, which has no `format`
  script, and packages with unstaged changes only. It linted their whole folders, 22 seconds for
  one changed file, and could fail on a change not being committed.
- **commitlint through a pinned `npx`, as the justfile runs Redocly.** Rejected: `npx` downloads it
  on a cold cache at every first commit, and the workspace's lockfile, Dependabot and `just audit`
  already cover a development dependency there.
- **Check every commit's message in CI, not only the title.** Rejected: a squash merge keeps only
  the title, so a branch's own messages never reach `dev`, and the hook checks them locally.
- **Gitleaks through its GitHub Action.** Rejected: the action runs only in CI. The binary through
  mise is the same tool, at the same version, on laptops, in the hook and in CI.
- **Scan every ref (`--all`, Gitleaks' default).** Rejected: one branch's finding would fail every
  other pull request's required check until that branch was deleted. Each branch is scanned on its
  own pushes.
- **A marketplace action for the title, such as `action-semantic-pull-request`.** Rejected: one
  more third-party action with a token, and other rules than the commits' own commitlint.
- **Betterleaks or TruffleHog instead of Gitleaks.** Rejected for now: ADR-072 chose Gitleaks,
  Betterleaks has no stable version 2, and TruffleHog's checks of found keys call outside services
  ([NFR-209]).
- **Stay on Node.js 24.** Rejected: ADR-038 decided the current LTS, Node.js 26 is it, and Expo
  SDK 58 supports it.
- **Keep the original `eslint-plugin-jsx-a11y`.** Rejected: it doesn't accept ESLint 10.
- **Adopt Renovate now, for `mise.toml`.** Rejected: [ADR-046] schedules it for January, and
  [TS §1][TS-1] rule 3 adopts nothing before its milestone.

## Revisit when

- Renovate is adopted ([ADR-046]): apply decision 6, and drop the hand-bump rule.
- Betterleaks publishes a stable version 2, or Gitleaks stops receiving security fixes.
- `eslint-plugin-jsx-a11y` accepts ESLint 10, or the fork stops releasing.
- The phone app joins the pnpm workspace (M10): decide how `@dispatchflow/eslint-config` loads
  under ESLint 9, or move the phone app to ESLint 10, and merge its hook jobs into the web app's.
- A typical commit's hooks take more than 15 seconds, or `--no-verify` becomes routine: move the
  slow checks to a pre-push hook.
- `toolchain.yml` fails twice in a row for a reason outside the repository's files.
- mise drops `MISE_ACTIVATE_AGGRESSIVE`, or makes its behaviour the default for `mise exec`.

[ADR-009]: ADR-009-just-as-the-single-entry-point.md
[ADR-015]: ADR-015-ci-one-workflow-one-job-per-component.md
[ADR-021]: ADR-021-dependabot-targets-dev-and-skips-pinned-majors.md
[ADR-034]: ADR-034-ask-before-merging-changes-to-the-assistant-setup.md
[ADR-038]: ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md
[ADR-039]: ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md
[ADR-046]: ADR-046-renovate-replaces-dependabot-and-targets-dev.md
[ADR-072]: ADR-072-images-scanned-by-pinned-trivy-and-secrets-by-gitleaks.md
[ADR-122]: ADR-122-the-finish-skill-runs-no-agent-review.md
[ADR-135]: ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-141]: ADR-141-prettiers-settings-live-in-one-file-in-src-frontend.md
[ADR-152]: ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md
[TS-1]: ../architecture/tech_stack.md#1-what-decides-close-calls
[TS-5]: ../architecture/tech_stack.md#5-development-environment-and-workflow
[TS-10]: ../architecture/tech_stack.md#10-web-app
[TS-21]: ../architecture/tech_stack.md#21-version-baseline
[TS-22]: ../architecture/tech_stack.md#22-open-decisions
[NFR-103]: ../requirements/requirements.md#nfr-103
[NFR-105]: ../requirements/requirements.md#nfr-105
[NFR-209]: ../requirements/requirements.md#nfr-209
