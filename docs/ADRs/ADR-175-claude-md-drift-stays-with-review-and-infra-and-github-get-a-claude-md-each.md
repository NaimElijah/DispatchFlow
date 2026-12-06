# ADR-175: A CLAUDE.md's drift stays with review, and `infra/` and `.github/` get a CLAUDE.md each

- **Status:** Accepted
- **Date:** 2026-12-06

## Context

[ADR-124] keeps a line in a `CLAUDE.md` only when a session would otherwise get something wrong,
and leaves drift to review. Two of its *Revisit when* triggers have fired.

- **"A folder without a `CLAUDE.md` (`.github/`, `tests/`, `infra/`) gains rules."**
  - ADR-124 held that `tests/` and `infra/` held no code. `infra/deploy/` now holds the development
    stack's checker, `check_dev_stack.py` (1,793 lines), and its tests (1,987 lines) ([ADR-151],
    [ADR-152], [ADR-167], [ADR-169]).
  - Its rules sit in the header of `compose.dev.yaml`, the checker's docstring and comments in the
    justfile. Each loads only when a session reads that file, and a gotcha such as running Compose
    by hand without `-p dispatchflow` is written in none of them but ADR-169.
  - In `.github/`, a CI job's name is a required check, so renaming, adding or removing a job
    without changing the ruleset blocks every merge ([ADR-135]). Only that ADR says so.
  - `tests/` still holds only `.gitkeep`.
- **"A `CLAUDE.md` drifts again."** An audit on 2026-12-06 read the 14 files against the code,
  after about 35 commits and nine ADRs (ADR-166 to ADR-174) since 28 November. It found:
  - more than 30 false or stale facts. Examples: a test configuration named for the one that
    imports the class that does the work; a rule `ApplicationRules` gained; adapter naming that
    [ADR-173] changed; a web rule that sends a session to `fetch`, which ESLint refuses there;
    and a heading whose `@` Claude Code reads as an import;
  - lines that describe unbuilt code as built (sign-in, location reporting and the camera in the
    web app; the outbox, the camera and location in the phone app), and status lines ("Once the
    DispatchFlow solver exists", "Loki, from the Pilot", the issue numbers that were to add the
    role check and the token filter);
  - rules from ADR-166 to ADR-173 that no `CLAUDE.md` stated, and rules in a folder that never
    loads for the files they govern;
  - no file over its budget, no link to a missing file or anchor, and no `just` recipe that does
    not exist.
- **What a script would have caught.**
  - The check ADR-124 names, a `just check` step for the budgets, the status phrases and the
    recipes, would have caught none of the stale facts, the missing rules or the misplaced ones.
  - A phrase list would catch some status lines, but the same words stand in rules that are
    directives: "until M10", "once it is" installed, "From the Pilot".

## Decision

Decided on 2026-12-06.

1. **Review stays the check for a `CLAUDE.md`'s drift; no script joins `just check`.**
   - Whoever reviews a `CLAUDE.md` change checks it against the root's "Where rules live", as
     [ADR-124] has it.
   - A rewrite of several files also gets the independent check of its old lines against its new
     ones that ADR-124's Risk names.
   - This replaces ADR-124's last *Revisit when*, "A `CLAUDE.md` drifts again … Add the check to
     `just check`", with this ADR's first.
2. **`infra/CLAUDE.md` and `.github/CLAUDE.md` hold their folders' rules,** within the 100-line
   budget that [ADR-124] gives every other file.
   - `infra/`'s points to the compose header for the rules on each service. It holds the commands,
     and the gotchas that no file a session reads first states.
   - `.github/`'s holds the job-name rule and the workflow conventions of `ci.yml`'s header, so they
     load with a new workflow too.
3. **`df-code-reviewer` ([ADR-020]) reads every `CLAUDE.md` in or above a changed file's folder,** in
   place of a fixed list, so it never skips a nested file. `df-tester` also reads the `CLAUDE.md` of
   the folders it writes tests in, such as core's `src/test/`.
4. **Two splits follow ADR-124's own rules and change no policy:**
   - core's test rules move to `src/backend/core/src/test/CLAUDE.md`, since they govern only files
     there and core's file had reached its budget;
   - the web app's form-screen rules move from `src/components/CLAUDE.md`, which a feature's page
     never loads, to `src/features/CLAUDE.md`.

## Consequences

- **Easy:** a session that edits the stack, its checker, a workflow or `dependabot.yml` loads
  their rules.
- **Easy:** there is no script to maintain, and no false alarm on a directive that names a
  milestone.
- **Hard:**
  - drift is caught only when someone reviews a `CLAUDE.md` change, or when an audit like this one
    runs;
  - a fact goes stale without a sign when a pull request changes the code it names and leaves the
    `CLAUDE.md` alone. The root's "a change that alters behaviour updates the documents it affects"
    asks for it, and review must notice.
- **Cost:** four more files to keep current, about 90 lines in all.
- **Risk:** the next audit finds as much drift again. The second trigger below covers it.

## Alternatives considered

- **A `just check` step for the budgets, the links, the recipes and status phrases.** Rejected
  for now: on this audit it would have caught none of the stale facts, the missing rules or the
  misplaced ones, and a phrase list cannot tell a status line from a directive.
- **Path-scoped `.claude/rules/` files for `infra/` and `.github/`.** Rejected: ADR-124 keeps no
  rules files for now. A folder's own `CLAUDE.md` loads for the same files without a glob to keep
  in step with the tree.
- **Leave the rules where they are,** in the compose header, `ci.yml`'s header and ADR-135.
  Rejected: they load only with those files, so a new workflow or a Compose command typed by hand
  loads none.

## Revisit when

- **A drift a script can catch reaches a merged `CLAUDE.md`:** a file over its budget, a link to a
  missing file or anchor, a `just` recipe that does not exist, or an `@` outside a code span. Add
  that check to `just check`.
- **An audit finds more than ten false facts again within a month of this one.** Make the audit a
  step of each milestone's close.
- **`tests/` gains its first test tool, or another folder without a `CLAUDE.md` gains rules.** Give
  it one.

[ADR-020]: ADR-020-team-subagents-in-the-repository.md
[ADR-124]: ADR-124-a-claude-md-holds-only-what-a-session-would-otherwise-get-wrong.md
[ADR-135]: ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-151]: ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md
[ADR-152]: ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md
[ADR-167]: ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md
[ADR-169]: ADR-169-the-stack-check-closes-adr-167s-gaps-and-postgres-runs-as-its-own-user-from-the-start.md
[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
