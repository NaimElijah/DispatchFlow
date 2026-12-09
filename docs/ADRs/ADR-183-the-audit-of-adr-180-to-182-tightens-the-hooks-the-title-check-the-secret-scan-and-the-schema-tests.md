# ADR-183: The audit of ADR-180 to ADR-182 tightens the hooks, the title check, the secret scan and the schema tests

- **Status:** Accepted
- **Date:** 2026-12-09

## Context

[ADR-180], [ADR-181] and [ADR-182] merged into `dev` on 9 December 2026 (#246, #251, #147). An
audit read each issue against the code on `dev`, through three independent reviews, and re-ran
what they claimed. Every issue's requirements were met and CI was green. The audit found these
gaps, each checked on this laptop before it is listed, and the review panel of the change that
closes them found more of the same kinds:

- **`mise exec` typed by hand still ran the system's tools.** ADR-182 decision 3 exported
  `MISE_ACTIVATE_AGGRESSIVE=1` from the justfile and the hooks only. The team agents and the
  component `CLAUDE.md` files tell a reader to run one test with `mise exec --`, and a program that
  tool starts then found Windows' system `Path` first: `mise exec -- powershell -Command "node
  --version"` printed v24.16.0 and Python 3.11.0, and v26.14.0 and 3.14.10 with the setting. ADR-182
  rejected the setting in `mise.toml` because the variables "reach every place mise runs"; they
  don't. ADR-182 also said the component `CLAUDE.md` files give that prefix; only the core's did.
- **The title check let `dev`'s commits run long.** GitHub adds ` (#<number>)` to a squash commit's
  title, so a 68-character title became PR #362's 75-character commit. Six of `dev`'s last twelve
  subjects were over 71 characters, against the Git rule's "under 72".
- **The hook formatted the whole core.** ADR-182 decision 7 ran Spotless over every Java file, so it
  rewrote a file no one staged, and a half-written file that doesn't parse yet refused every commit:
  `spotless:apply` exited 1 beside one, where the same run limited to the staged file exited 0.
  ADR-182 rejected `-DspotlessFiles` because Windows and the other systems write absolute paths
  differently, but one pattern can match both.
- **The commit-msg hook split a path at a space.** lefthook pastes `{1}` into the command's text,
  quoted or not, and the shell splits it: in a worktree, where git names the message file by its
  absolute path, a folder such as `C:\Users\First Last` would refuse every commit. Measured: both
  `{1}` and `"{1}"` reached `printf` as two arguments. Through the justfile's recipe, a `$` or a
  backtick in that path would also be read as shell.
- **The secret scan skipped what a merge adds.** `git log -p` shows no diff for a merge commit. A
  token typed while resolving a merge's conflict passed `just secrets` (exit 0 in a throwaway
  repository) and was found with `--diff-merges=remerge` (exit 1). git can't remerge a merge of
  three or more branches, so `remerge` skips one, and a token it adds passed too.
- **The Windows and macOS job ran no pre-commit check.** `toolchain.yml`'s test commits were empty,
  so every pre-commit job reported "no matching staged files", and its path filter left out the
  files that set what the hooks do.
- **Only the `*_known` CHECKs were held to their enums.** Outside them the schema names 180 enum
  values: 154 in 106 other CHECKs, as `plan_drop_pin_has_one_target` names `'PIN_NOT_HONOURED'`; 25
  in the conditions of 19 partial indexes, among them the unique index that holds BR-38 to one
  re-optimization a plan; and `'COMPUTED'`, the default of `reporting.baseline.outcome`, a column no
  entity maps whose foreign key ties it to `reporting.baseline_outcome.outcome`. All match today,
  but a renamed constant would leave the old name behind: [ADR-180]'s test passes, and the first
  save of the new name is refused with 23514, or a unique index silently stops guarding it.
- **Two rules were stated but not checked.** [ADR-180] decision 4 names each `*_known` CHECK for
  its table, which no test held. `MappedColumns` doesn't list a discriminator, a soft-delete flag, a
  temporal table's row times, an audit's columns or a collection's own identifier, and said nothing
  on meeting one. None is mapped today.
- **The inventory's parser skipped what it should refuse.** A table indented inside a list item,
  quoted, or under a padded or lower-case header was skipped whole, and an indented row, or one cut
  off from its table by a blank line, went unread.

## Decision

Decided on 2026-12-09. It amends [ADR-182] decisions 3, 7, 8, 9 and 13, and extends [ADR-180]
decisions 2 to 4 and [ADR-181] decision 4.

1. **`mise.toml` holds one setting, `activate_aggressive = true`,** so every command mise runs in
   the repository puts the pinned tools ahead of the whole `PATH`: `just`, the hooks, and a
   `mise exec --` typed by hand or by an agent. The justfile and the hooks drop their copy of the
   variable. The setting makes `mise.toml` a file mise must trust; `mise install` and `mise exec`
   trust the folder by its path the first time they run in it, and mise's action trusts the
   workspace in CI. Every component `CLAUDE.md` gives its one-test command with `mise exec --`.
2. **`MISE_LOCKED=1` stays an environment variable** of the recipes and hooks, not a setting. A
   plain `mise install` already checks each download against `mise.lock`'s checksum, and refused a
   wrong one in a trial; the setting would add only "refuse a version the lock lacks", and would
   fail `mise install` in this folder for a teammate whose global mise configuration names a tool
   not yet installed.
3. **The title check reads the title as `dev`'s commit will:** `pr-title.yml` checks
   `<title> (#<number>)`, so a title has about 64 characters. A pull request into `main` is checked
   the same way, though its merge commit takes GitHub's "Merge pull request" title.
4. **The core's format hook formats the staged Java files alone.** Each staged path becomes a
   `-DspotlessFiles` pattern: lefthook's leading `./` goes, each character a Java file's path can
   hold that a pattern reads specially is put in brackets, each separator becomes `.`, and `.*.`
   comes first, so the pattern matches both `C:\…\src\main\…` and `/…/src/main/…` and needs no
   backslash. lefthook splits a file list too long for one command line into several runs.
5. **The commit-msg job runs a script,** `.lefthook/commit-msg/commitlint.sh`, which lefthook hands
   git's arguments as arguments. It passes `"$1"` straight to commitlint, with the flags of the
   justfile's `commit-message-check`, which CI still runs on titles: `COMMIT_EDITMSG` for a commit,
   `MERGE_MSG` for a merge, and the absolute path in a worktree, whole.
6. **`just secrets` reads what each merge adds.** A merge of two branches is read for what its
   author changed beyond git's automatic merge (`--diff-merges=remerge`, git 2.36 or later; the
   runner has 2.56.1), and a merge of three or more for all it changed against its first parent.
   Gitleaks names a file `b/<path>` when it reads a resolved conflict, so `.gitleaks.toml`'s path
   allowlist accepts that prefix.
7. **`toolchain.yml` checks on Windows and macOS what CI's Linux jobs never run:**
   - with a fake Node ahead of mise's shims, a program `mise exec` starts finds the pinned one;
   - it commits a badly formatted file of the core, the optimizer, the research code, the web app
     and the phone app through the hooks, and checks each was committed formatted, while a staged
     random token and a message that isn't a Conventional Commit are refused, each by its own job;
   - a Java file left unstaged is left as it was, and one that doesn't parse blocks nothing;
   - a message file whose path holds spaces is read whole, and so is a merge's;
   - `just secrets` finds a token typed while resolving a conflict, and one an octopus merge adds.

   It also runs when a hook's tool or settings change: the core's `pom.xml` and Maven wrapper, both
   Python projects' manifests and locks, `src/frontend`'s manifest, lock, Prettier and commitlint
   files, both apps' ESLint configurations and the shared one, the phone app's lock, and
   `.gitleaks.toml`.
8. **`lefthook.yml` names `min_version: 2.3.1`**, so an older lefthook first on `PATH` refuses the
   file, and its jobs take the justfile's two uv settings, so uv runs on mise's Python there too.
9. **`EnumChecksIT` holds every value the schema names in an enum column to the enum.** A fifth test
   reads each CHECK that isn't a `*_known` one, each partial index's condition and each default,
   through `CheckedValues`, which reads PostgreSQL's own print: `=`, `<>` and `IS DISTINCT FROM` with
   a value, `= ANY` and `<> ALL` with a list (PostgreSQL's print of `IN` and `NOT IN`), `IS NULL`,
   `IS NOT NULL`, and the arguments of `num_nulls` and `num_nonnulls`. It refuses any other use of
   the column, such as a `CASE` on it, so no value goes unread. A column a foreign key ties to an
   enum column holds that enum too. The test-only migration `V0_3` names the fixture's status in a
   CHECK, a partial index and a copy's default, so the test proves it reads each place.
10. **`EnumChecksIT` checks [ADR-180] decision 4's names** against the longest table name a CHECK's
    name starts with, so one named for a longer table is caught. `MappedColumns` throws on a
    discriminator, a soft delete, a temporal table, an audit or a collection identifier rather than
    leaving its column out, on an entity or a collection, and `MappedColumnsTest` proves each throw
    on a metamodel of fixture entities, built with no database. An embeddable's discriminator is refused the same way, but no
    test builds one: Hibernate 7.4 built no embeddable subtype from annotated classes alone.
11. **The schema tests and their helpers, ten files, live in `architecture/schema/`,** so the new
    ones keep `architecture/` under [ADR-125]'s 20 files. `MappedColumns` stays package-private to the tests
    that share it.
12. **`DataInventory` refuses a table under an indented, quoted, padded or lower-case header, an
    indented row, and a column's row outside a table.**

## Consequences

- **Easy:**
  - A command a reader types gets the pinned tools on every system, as `just` does.
  - A commit never rewrites a file that isn't in it, and an unfinished file doesn't block one.
  - A Conventional Commit's subject stays under 72 characters on `dev` too.
  - A renamed or removed enum constant fails `just check`, naming each CHECK, index or default that
    still names it.
  - Each hook and scan fix is tested on Windows and macOS before it reaches a laptop.
- **Hard:**
  - Titles are about 7 characters shorter. An open pull request whose title is longer needs a
    shorter one before its check passes.
  - A CHECK, index or default that uses an enum column in a new shape fails until `CheckedValues`
    is taught it.
- **Cost:** `toolchain.yml` runs more often, on a Dependabot bump of a hook's tool too, and its
  trial adds about 70 seconds on this laptop, through Maven's start.
- **Risk:**
  - If lefthook changed how it names a job's files, the patterns could match no file and Spotless
    would format nothing. `toolchain.yml`'s formatted-Java check fails first, and CI's
    `spotless:check` still refuses the push.
  - An accepted finding in a resolved conflict carries the `b/` path, so a `.gitleaksignore`
    fingerprint for one names that path.
  - A personal plain `String` left unmarked still passes `PersonalColumnsIT` ([ADR-181]'s risk); the
    audit's own read of every migration found none.
  - An activated shell that enters a branch's checkout, or a worktree of a trusted one, runs its
    `mise.toml`; the README says to review an untrusted branch in a separate clone where mise has
    never run.

## Alternatives considered

- **Both settings in `mise.toml`.** Rejected: `locked = true` failed `mise install` for a simulated
  teammate with an uninstalled global tool, and `locked_scopes = ["project"]` didn't help.
- **The variable written into every documented command.** Rejected: bash and PowerShell spell it
  differently, and every new command would need it.
- **The 72 characters counted before GitHub's suffix.** Rejected: the Git rule is about `dev`'s
  commits, and the suffix is part of each.
- **Spotless over the whole core, with the broken-file case written down.** Rejected: it refuses an
  unrelated commit, and rewrites files the commit doesn't hold.
- **Spotless's `ratchetFrom`.** Rejected: it formats every file changed since `HEAD`, staged or not,
  so it rewrites unstaged edits and still fails on a broken one.
- **commitlint's own `--edit`, with no path.** Rejected: it reads `COMMIT_EDITMSG`, but `git merge`
  hands the hook `MERGE_MSG`, so a merge's check would read the last commit's message.
- **Joining `{1}`'s pieces back in the recipe.** Rejected: it turns two spaces into one; a script gets
  the path whole.
- **`--diff-merges=first-parent` for every merge.** Rejected: it shows each merge everything it
  brings in, which the scan has already read in the commits that made it; only a merge git can't
  remerge is read that way.
- **The renamed-constant risk written into ADR-180, with no test.** Rejected: a test costs about 100
  lines and fails before a write does.

## Revisit when

- lefthook passes a hook's arguments to `run` intact: return the commit-msg job to a `run`.
- mise makes `activate_aggressive` the default, or drops it.
- GitHub stops adding ` (#<number>)`, or the squash title setting changes.
- A CHECK, index or default needs a shape `CheckedValues` refuses: teach it the shape and its test.
- Hibernate builds an embeddable subtype from annotated classes: give `MappedColumnsTest` its case.
- Spotless or lefthook gains a way to format only the staged files without the patterns.
- Gitleaks names a resolved conflict's file by its own path: drop the `b/` prefix from the
  allowlist.

[ADR-125]: ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md
[ADR-180]: ADR-180-a-test-holds-each-enum-check-to-its-enum-and-the-shared-lists-stay-copies.md
[ADR-181]: ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[ADR-182]: ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md
