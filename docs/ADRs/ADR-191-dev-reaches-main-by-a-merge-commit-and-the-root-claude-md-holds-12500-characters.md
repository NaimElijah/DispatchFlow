# ADR-191: `dev` reaches `main` by a merge commit, so every author's commits count, and the root CLAUDE.md holds up to 12,500 characters

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

The root `.claude/CLAUDE.md` says that `dev` reaches `main` "through a merge commit, never a
squash". [ADR-138] gives the command, `gh pr merge --merge --admin`: the ruleset allows only squash
merges and linear history, and only the Admin bypass lets the merge commit through, so a squash is
the method the ruleset itself offers. No ADR says why the promotion is a merge commit, and the rule
does not name a rebase.

GitHub's contribution graph, from its documentation ([GH-CONTRIBUTIONS]), checked on 2026-12-16:

- "Commits are only counted if they are made in the default branch or the `gh-pages` branch".
  `main` is the default branch, and the repository has no `gh-pages`.
- A commit counts only under an email address linked to its author's account, or the author's
  GitHub `noreply` address.

The three merge methods, from GitHub's documentation ([GH-MERGES]):

- A squash "combines all commits in the pull request into a single commit", and "intermediate
  commits from the pull request are not preserved as separate commits on the base branch".
- A rebase "always updates the committer information and creates new commit SHAs".
- A merge commit "preserves every commit from the pull request branch".

What the repository and one teammate's contribution calendar showed on 2026-12-16:

- `main` held no commit by three of the four teammates. `dev` held 9 of theirs, each under its
  author's `noreply` address, waiting for the next promotion.
- A commit counts on the date it carries, not on the day it reaches `main`. The promotion of
  2026-11-15 brought 9 commits dated 2026-11-14. The calendar counts 14 on 2026-11-14 (13 commits
  and a merge) and 13 on 2026-11-15, where counting by arrival would show 5 and 22. A commit dated
  2026-11-22 that arrived on 2026-11-23 counts on 2026-11-22.
- Every promotion, from the first on 2026-11-02, was a merge commit.

The root `CLAUDE.md` held 11,987 of the 12,000 characters that [ADR-124] allows it. The rule with
its reason and its command needs about 180 more. ADR-124: "A rule that passes them is never cut to
meet a budget: the file is split, or a new ADR changes the budget." A shorter rule, without the
command, was still 16 characters over after three other rules were reworded.

## Decision

Decided on 2026-12-16. This extends [ADR-138] and amends [ADR-124]'s budget for the root file; the
rest of both stands.

1. **`dev` reaches `main` by a merge commit, never a squash or a rebase,** merged with
   `gh pr merge <N> --merge --admin` ([ADR-138]). Only a merge commit brings every author's own
   commits onto `main`, the one branch GitHub's contribution graphs count, and each counts on the
   date it carries. If the merge commit is refused, the promotion stops there: it never falls back
   to the squash the ruleset allows.
2. **The root `CLAUDE.md` holds up to 12,500 characters,** in place of [ADR-124]'s 12,000. Its
   200-line limit and every other file's budget stand.

## Consequences

- **Easy:** every teammate's commits on `dev` count on their GitHub profile once a promotion
  reaches `main`, on the dates they carry.
- **Easy:** a session that promotes `dev` has the command, and the reason not to fall back to a
  squash.
- **Hard:** a teammate's commits count only after a promotion. Until then, only the pull requests
  they open count.
- **Hard:** `main`'s history holds every commit from `dev`, and one merge commit per promotion.
- **Cost:** every session loads 310 more characters of the root file, 12,297 in all.
- **Risk:** the root grows to the new limit, as it did to the old one. The first trigger below
  covers it.

## Alternatives considered

- **Squash `dev` into `main`.** Rejected: every author's commits since the last promotion become
  one commit, so their own commits never reach the branch GitHub counts.
- **Rebase and merge.** Rejected: `main` gets copies under new SHAs, so `dev`'s own commits never
  join `main`'s history, and the next promotion's pull request lists them again.
- **Reword other rules to keep the root under 12,000 characters.** Rejected: a shorter rule without
  the command was still 16 characters over after three unrelated rules were reworded, and the next
  rule would meet the same limit with nothing left to reword.
- **Split the root file.** Rejected: a `.claude/rules/` file without `paths:` loads at launch too
  ([ADR-124]), so a split saves no context, and a rule that binds the whole repository has no
  narrower folder.
- **Give the reason in the README only.** Rejected: a session reads the root `CLAUDE.md`, and the
  squash the ruleset allows is what it would fall back to.

## Revisit when

- **The root `CLAUDE.md` reaches 12,500 characters.** Check every line against ADR-124's four tests
  before the budget is raised again.
- **GitHub counts commits on branches other than the default one, or `dev` becomes the default
  branch.** The reason for decision 1 no longer holds.
- **A ruleset of `main`'s own allows merge commits,** as ADR-138's split would. The command drops
  `--admin`.

[ADR-124]: ADR-124-a-claude-md-holds-only-what-a-session-would-otherwise-get-wrong.md
[ADR-138]: ADR-138-the-admin-bypass-returns-to-always-because-a-pull-request-bypass-refuses-the-promotion.md
[GH-CONTRIBUTIONS]: https://docs.github.com/en/account-and-profile/setting-up-and-managing-your-github-profile/managing-contribution-settings-on-your-profile/why-are-my-contributions-not-showing-up-on-my-profile
[GH-MERGES]: https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/incorporating-changes-from-a-pull-request/about-pull-request-merges
