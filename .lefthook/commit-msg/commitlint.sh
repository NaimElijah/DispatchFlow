#!/bin/sh
# lefthook.yml's commit-msg job. Git passes the message file as $1: .git/COMMIT_EDITMSG for a
# commit, .git/MERGE_MSG for a merge, and an absolute path inside a worktree, which may hold a space.
exec mise exec -- just commit-message-check "$1"
