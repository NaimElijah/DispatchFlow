#!/bin/sh
# lefthook.yml's commit-msg job. Git passes the message file as $1: .git/COMMIT_EDITMSG for a
# commit, .git/MERGE_MSG for a merge, and an absolute path inside a worktree, which may hold a
# space, a $ or a backtick. A script gets it whole, where a `run` would split it, and it reaches
# commitlint as one argument, never through a recipe's command text (ADR-183). The flags are the
# justfile's commit-message-check, which checks a pull request's title the same way.
exec mise exec -- pnpm --config.verify-deps-before-run=false --dir src/frontend \
    exec commitlint --edit "$1"
