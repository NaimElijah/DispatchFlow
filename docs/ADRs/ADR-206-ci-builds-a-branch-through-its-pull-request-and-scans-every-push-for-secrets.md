# ADR-206: CI builds a branch through its pull request, and scans every push for secrets

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

[ADR-015] runs CI on every push and on every pull request into `dev` or `main`, and [ADR-182]
decision 15 keeps that rule for every required check. A push to a branch with an open pull request
fires both events, so every job runs twice for the same push: once on the branch, once on its merge
with the base. The two runs fall in different concurrency groups, `ci-<ref>` and `ci-<number>`, so
neither cancels the other. On 20 and 21 December, most pushes to #425, #427 and #428 ran all nine
jobs twice, about three minutes each time. [ADR-135] counted on those two runs.

CI's jobs serve two different ends:

- **The eight build jobs** (`core`, `optimizer`, `research`, `web`, `mobile`, `contracts`, `audit`
  and `infra`) gate a merge. Their result matters on a pull request, and on `dev` and `main` after
  it merges.
- **The `secrets` job** scans each pushed branch's whole history ([ADR-182] decision 9). The
  repository is public, so a secret pushed to any branch is exposed at once, whether or not the
  branch has a pull request yet.

## Decision

Decided on 2026-12-21. This amends [ADR-015]'s triggers, [ADR-182] decision 15 and [ADR-135]'s two
runs of every check.

1. **`ci.yml` builds a branch through its pull request.** Its eight jobs run on every pull request
   into `dev` or `main`, and on a push only to `dev` or `main`. Each push to a pull request without a
   merge conflict runs them once, on the branch merged with its base. A branch with no pull request
   is built when one is opened.
2. **The secret scan runs on every push to every branch, and on no pull request.** The `secrets`
   job moves, unchanged, to a workflow of its own, `secrets.yml`. A pull request brings no commit
   its pushes did not: GitHub's merge with the base resolves no conflict by hand, and the base's own
   pushes were scanned. The job keeps its name, so the ruleset's required checks don't change
   ([ADR-135]). [ADR-182] decision 9 holds as decided.
3. **`pr-title.yml` and `toolchain.yml` keep their triggers.** CI now has four workflows.

## Consequences

- **Easy:** a push to a pull request runs each check once, nine jobs where it ran eighteen. A
  branch's only build is its pull request's run, which can restore `dev`'s caches; the push run it
  replaces could restore only `main`'s and its own.
- **Hard:**
  - A branch is not built until its pull request opens. To build it earlier, open the pull request
    as a draft.
  - GitHub runs no `pull_request` workflow while a pull request has a merge conflict, so its pushes
    are scanned but not built until the conflict is resolved.
  - Changing a pull request's base to `dev` or `main` starts no run. Its build checks stay
    "Expected" until its next push, or until it is closed and reopened.
  - A branch made before this change keeps the old triggers until it merges `dev`.
- **Cost:** a fourth workflow, whose `MISE_VERSION` moves with the other three.
- **Risk:** a pull request from a fork gets no secret scan, because the fork's pushes run in the
  fork, and its required `secrets` check never reports. The Admin bypass ([ADR-138]) could still
  merge it, or a pull request whose base was changed. So no pull request merges past a required
  check that shows "Expected" (`.github/CLAUDE.md`). The team pushes to this repository, so no fork
  is expected.

## Alternatives considered

- **Keep both triggers.** Rejected: every push to a pull request is built twice.
- **One concurrency group for both events, so the later run cancels the earlier.** Rejected: every
  pull request would carry a cancelled run, and which run survives would depend on timing.
- **Build on every push, and on no pull request.** Rejected: the build would test the branch alone,
  not merged with its base, and a new branch's run could not restore `dev`'s caches.
- **Scan for secrets only through the pull request too.** Rejected: a secret pushed to a branch
  with no pull request would wait for one before CI found it, in a public repository.
- **Keep one workflow and skip the build jobs on a branch's push with an `if:`.** Rejected: a skipped
  job counts as passed for a required check, so a skipped run could stand in for a real one.

## Revisit when

- Branches commonly go days without a pull request, and a red build found late costs more than the
  second run did.
- A pull request from a fork needs to merge.

[ADR-015]: ADR-015-ci-one-workflow-one-job-per-component.md
[ADR-135]: ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-138]: ADR-138-the-admin-bypass-returns-to-always-because-a-pull-request-bypass-refuses-the-promotion.md
[ADR-182]: ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md
