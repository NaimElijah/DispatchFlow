# ADR-207: A push runs the checks of what it changes, and CI runs the rest

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The team reported that their sessions run the same checks again and again. For one piece of work,
the repository's rules asked for:

- **a full `just check` before every commit**, from `.claude/CLAUDE.md`'s "Never commit a broken
  build", outside the two skills that push;
- **another before each push**, in the finish skill and in `/fix-pr-feedback` ([ADR-025]). After a
  red result, each re-ran the whole of it, up to twice more;
- **the checks of each component a fix touched** in `/sync-with-dev` ([ADR-033]), which the finish
  skill's `just check` repeated before the push.

A full `just check` takes several minutes on a laptop and needs Docker. CI runs every one of its
recipes on each push to a pull request, once since [ADR-206], and a red required check blocks the
merge ([ADR-135]). The git hooks already format, lint and scan each commit's staged files for
secrets ([ADR-182]).

## Decision

Decided on 2026-12-21. This amends [ADR-025]'s `just check` before a push, [ADR-033]'s checks after
the fixes and [ADR-122]'s `just check` after the checkpoint. [ADR-009] stands: `just check` still
runs everything CI runs.

1. **A commit runs no check of its own** beyond the git hooks. The root `CLAUDE.md`'s rule is about
   the push.
2. **Before every push, the checks of what the push changes run, and CI runs the rest.**
   `.claude/skills/finished-work-on-branch-and-making-pr-to-dev/checks-before-a-push.md` lists the
   files changed since the branch's last push, or since `dev` for a new branch, and a table maps
   them to recipes. A row names the component's folder and every file its check reads from
   elsewhere, such as the contracts the core and the web app generate from, or the requirements
   that `CapabilityMatrixTest` reads. `just secrets` runs first on every push. Two exceptions are
   left to CI: `infra-check`'s start of the whole stack, which builds three components' images, is
   not added by a change to their code alone; and a change to the `justfile` or `mise.toml` adds
   `infra-check`, which reads both, and the recipes whose lines or tools it moves, not every recipe.
   A file that no row names, such as a doc or a file in `.github/` or `.claude/`, adds no recipe. No
   push runs the `check` recipe, the finish skill's included; CI runs everything on the pull
   request.
3. **After a fix for a red check, only the recipes that failed or never ran run again,** with those
   that name a file the fix changed, and `just secrets` for the new commits.
4. **`/sync-with-dev` runs no check.** The checks before the next push cover its merge and its
   fixes.
5. **The finish skill, `/fix-pr-feedback` and the root `CLAUDE.md` point to the one table.** A check
   that starts reading a file outside its folder adds that file to its row.

## Consequences

- **Easy:** a commit costs the hooks' seconds, and a push costs only its own components' checks. A
  push of docs alone runs a 12-second secret scan.
- **Hard:**
  - A break in a component the push didn't change shows up in CI, minutes after the push, not on
    the laptop. So does one that only the stack's start would show.
  - The table must follow the checks: a file a check reads that its row doesn't name goes unchecked
    on the laptop, though CI still checks it.
  - A change to a recipe the push didn't touch is no longer run under Windows' PowerShell before it
    merges, unless the pusher is on Windows and the table picks it.
- **Risk:**
  - A model follows the table, and nothing enforces it; CI's required checks are the enforcement.
  - A flaky test shows less often: an untouched suite runs once per push, in CI. A CI job that fails
    in code the branch didn't touch and passes when run again gets an issue, not only a re-run.
  - A person's own instructions outside the repository may still ask for a full check before each
    commit, which these rules can't change.
- **Cost:** none in money: CI minutes are free on a public repository's standard runners
  ([ADR-135]).

## Alternatives considered

- **Keep `just check` before every push.** Rejected: CI runs the same recipes on the same code a few
  minutes later.
- **Push with no local check, and leave it all to CI.** Rejected: the changed component's check is
  the one most likely to fail, and a red push costs the reviewer a notice and CI a run.
- **A `pre-push` hook in `lefthook.yml` that picks the checks by file pattern.** Rejected for now:
  every push, by hand or through a skill, would wait minutes on a gate no one asked for.
- **A `just` recipe that reads the changed files and picks the recipes.** Rejected for now: a
  script, with tests, that runs in both of the justfile's shells, for a table a model follows from
  text.
- **Keep the component checks in `/sync-with-dev`.** Rejected: the checks before the push run them
  on the same code.

## Revisit when

- CI turns red more than once a week on a check that the push skipped on the laptop. Then the table
  is missing a file, or a hook or a recipe should pick the checks.
- A re-run turns a red required check green more than once a week.
- The team pushes by hand more often than through the skills.

[ADR-009]: ADR-009-just-as-the-single-entry-point.md
[ADR-025]: ADR-025-team-skills-in-the-repository.md
[ADR-033]: ADR-033-sync-with-dev-reviews-the-merge-on-sonnet.md
[ADR-122]: ADR-122-the-finish-skill-runs-no-agent-review.md
[ADR-135]: ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-182]: ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md
[ADR-206]: ADR-206-ci-builds-a-branch-through-its-pull-request-and-scans-every-push-for-secrets.md
